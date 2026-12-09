package io.nekohasekai.sagernet.bg

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ICoreService
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay

/** Raised when binding to [CoreService] fails across all binding strategies and retries. */
class CoreServiceBindException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/**
 * Pure, testable multi-strategy binding coordinator for [CoreService].
 *
 * Some Android OEM ROMs (Huawei EMUI/HarmonyOS PowerGenie, Xiaomi MIUI/HyperOS, ColorOS, OriginOS)
 * refuse `Application.bindService(..., BIND_AUTO_CREATE)` to a cold `:bg` process before the user
 * grants VPN permission or starts a foreground service, returning `false` synchronously.
 *
 * This policy tries:
 * 1. Application context with `BIND_AUTO_CREATE | BIND_IMPORTANT` (elevates `:bg` importance, leak-free).
 * 2. Live foreground Activity context with `BIND_AUTO_CREATE | BIND_IMPORTANT` (supplies a real `activityToken`).
 * 3. Application context with plain `BIND_AUTO_CREATE` (fallback if a ROM rejects `BIND_IMPORTANT`).
 * 4. Explicit `startService` wake-up from the foreground context followed by bounded backoff retries.
 */
internal object CoreServiceBindPolicy {

    enum class Strategy {
        APP_IMPORTANT,
        ACTIVITY_IMPORTANT,
        APP_AUTO_CREATE,
        WAKE_AND_RETRY,
    }

    data class BindOutcome<C>(
        val boundContext: C?,
        val strategy: Strategy?,
        val attempts: List<String>,
    )

    val RETRY_DELAYS_MS = longArrayOf(150L, 350L)

    suspend fun <C> acquireBinding(
        appContext: C,
        foregroundActivity: () -> C?,
        tryBind: (context: C, important: Boolean) -> Boolean,
        tryWake: (context: C) -> Boolean,
        sleepMs: suspend (Long) -> Unit = { delay(it) },
    ): BindOutcome<C> {
        val attempts = ArrayList<String>(8)

        fun tryRound(roundTag: String): Pair<C, Strategy>? {
            if (tryBind(appContext, true)) {
                attempts.add("$roundTag:app+important=ok")
                return appContext to Strategy.APP_IMPORTANT
            }
            attempts.add("$roundTag:app+important=false")

            val act = foregroundActivity()
            if (act != null) {
                if (tryBind(act, true)) {
                    attempts.add("$roundTag:activity+important=ok")
                    return act to Strategy.ACTIVITY_IMPORTANT
                }
                attempts.add("$roundTag:activity+important=false")
            }

            if (tryBind(appContext, false)) {
                attempts.add("$roundTag:app+auto=ok")
                return appContext to Strategy.APP_AUTO_CREATE
            }
            attempts.add("$roundTag:app+auto=false")
            return null
        }

        tryRound("r0")?.let { (ctx, strat) ->
            return BindOutcome(ctx, strat, attempts)
        }

        for ((index, waitMs) in RETRY_DELAYS_MS.withIndex()) {
            val wakeCtx = foregroundActivity() ?: appContext
            val woke = tryWake(wakeCtx)
            attempts.add("wake${index + 1}=$woke")
            sleepMs(waitMs)
            tryRound("r${index + 1}")?.let { (ctx, _) ->
                return BindOutcome(ctx, Strategy.WAKE_AND_RETRY, attempts)
            }
        }

        return BindOutcome(null, null, attempts)
    }
}

// Main-process client of the :bg CoreService; each call binds for its own duration.
object CoreServiceClient {

    private const val CONNECT_TIMEOUT_MS = 15_000L
    private const val MAX_CONNECT_ATTEMPTS = 2

    private class Connection : ServiceConnection {
        val service = CompletableDeferred<ICoreService>()

        override fun onServiceConnected(name: ComponentName?, binder: IBinder) {
            service.complete(ICoreService.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName?) = died("core service disconnected")

        override fun onBindingDied(name: ComponentName?) = died("core service binding died")

        override fun onNullBinding(name: ComponentName?) = died("core service returned null binding")

        private fun died(reason: String) {
            service.completeExceptionally(IllegalStateException(reason))
        }
    }

    private fun coreIntent(context: Context): Intent =
        Intent(context, CoreService::class.java).apply {
            component = ComponentName(app.packageName, CoreService::class.java.name)
        }

    private fun safeBind(context: Context, connection: ServiceConnection, important: Boolean): Boolean {
        val flags = if (important) {
            Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
        } else {
            Context.BIND_AUTO_CREATE
        }
        return try {
            val bound = context.bindService(coreIntent(context), connection, flags)
            if (!bound) {
                runCatching { context.unbindService(connection) }
            }
            bound
        } catch (e: Exception) {
            Logs.w("CoreServiceClient: bindService threw (${e.javaClass.simpleName}: ${e.message})")
            runCatching { context.unbindService(connection) }
            false
        }
    }

    private fun safeWake(context: Context): Boolean {
        return try {
            context.startService(coreIntent(context)) != null
        } catch (e: Exception) {
            Logs.w("CoreServiceClient: wake startService skipped (${e.javaClass.simpleName}: ${e.message})")
            false
        }
    }

    private suspend fun <T> withService(block: suspend (ICoreService) -> T): T {
        // Fast path if invoked from inside :bg where CoreService is already hosted.
        if (app.isBgProcess) {
            CoreService.localBinder?.let { return block(it) }
        }

        var lastConnectError: Throwable? = null
        for (attempt in 1..MAX_CONNECT_ATTEMPTS) {
            val connection = Connection()
            val outcome = CoreServiceBindPolicy.acquireBinding<Context>(
                appContext = app,
                foregroundActivity = { SagerNet.foregroundActivity() },
                tryBind = { ctx, important -> safeBind(ctx, connection, important) },
                tryWake = { ctx -> safeWake(ctx) },
            )
            val boundContext = outcome.boundContext
            if (boundContext == null) {
                val resolved = runCatching {
                    app.packageManager.resolveService(coreIntent(app), 0)?.serviceInfo?.let {
                        "${it.packageName}/${it.name} proc=${it.processName} enabled=${it.enabled}"
                    }
                }.getOrNull()
                val diag = "cannot bind core service (pkg=${app.packageName}, sdk=${Build.VERSION.SDK_INT}, " +
                    "device=${Build.MANUFACTURER} ${Build.MODEL}, resolved=$resolved, " +
                    "hasActivity=${SagerNet.foregroundActivity() != null}, attempts=${outcome.attempts.joinToString(",")})"
                Logs.e(diag)
                throw CoreServiceBindException(diag)
            }
            try {
                val binder = try {
                    withTimeoutOrNull(CONNECT_TIMEOUT_MS) { connection.service.await() }
                        ?: throw IllegalStateException("core service did not connect within ${CONNECT_TIMEOUT_MS}ms")
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    lastConnectError = e
                    val transient = e is IllegalStateException
                    if (transient && attempt < MAX_CONNECT_ATTEMPTS) {
                        Logs.w("CoreServiceClient: connect attempt $attempt failed (${e.message}), retrying")
                        delay(200L)
                        continue
                    }
                    throw CoreServiceBindException("cannot bind core service: ${e.message}", e)
                }
                return block(binder)
            } finally {
                runCatching { boundContext.unbindService(connection) }
            }
        }
        throw CoreServiceBindException("cannot bind core service: ${lastConnectError?.message}", lastConnectError)
    }

    /** Binds for the duration of [block]; for one-shot calls such as `groupAction` or `warpRegister`. */
    suspend fun <T> call(block: (ICoreService) -> T): T = withService { service -> block(service) }

    /**
     * Keeps a binding until the returned function is called; [onConnected] runs on every (re)connection,
     * [onDisconnected] when the :bg process dies. For long-lived listeners such as test sessions and subscription callbacks.
     */
    fun bindPersistent(onConnected: (ICoreService) -> Unit, onDisconnected: () -> Unit = {}): () -> Unit {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder) =
                onConnected(ICoreService.Stub.asInterface(binder))

            override fun onServiceDisconnected(name: ComponentName?) = onDisconnected()

            override fun onBindingDied(name: ComponentName?) = onDisconnected()

            override fun onNullBinding(name: ComponentName?) = onDisconnected()
        }
        var bound = safeBind(app, connection, important = true)
        if (!bound) {
            bound = safeBind(app, connection, important = false)
        }
        if (!bound) {
            safeWake(SagerNet.foregroundActivity() ?: app)
            bound = safeBind(app, connection, important = true) || safeBind(app, connection, important = false)
        }
        if (!bound) {
            Logs.w("CoreServiceClient.bindPersistent: unable to bind CoreService (sdk=${Build.VERSION.SDK_INT}, device=${Build.MANUFACTURER} ${Build.MODEL})")
        }
        return { if (bound) runCatching { app.unbindService(connection) } }
    }
}
