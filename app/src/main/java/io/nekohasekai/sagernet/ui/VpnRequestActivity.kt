package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.broadcastReceiver

class VpnRequestActivity : AppCompatActivity() {
    private var receiver: BroadcastReceiver? = null

    private val connectionRequest = VpnConnectionRequest(this) { message ->
        message?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectionRequest.restoreState()
    }

    override fun onPostResume() {
        super.onPostResume()
        if (connectionRequest.isPending || isFinishing || receiver != null) return
        if (getSystemService<KeyguardManager>()?.isKeyguardLocked == true) {
            val unlockReceiver = broadcastReceiver { _, _ ->
                if (getSystemService<KeyguardManager>()?.isKeyguardLocked != true) {
                    unregisterUnlockReceiver()
                    connectionRequest.start()
                }
            }
            receiver = unlockReceiver
            ContextCompat.registerReceiver(
                this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED,
            )
        } else {
            connectionRequest.start()
        }
    }

    private fun unregisterUnlockReceiver() {
        receiver?.let(::unregisterReceiver)
        receiver = null
    }

    override fun onDestroy() {
        unregisterUnlockReceiver()
        super.onDestroy()
    }
}

/** Android owns the consent screen. Start the foreground service only after it confirms consent. */
internal class VpnConnectionRequest(
    private val activity: AppCompatActivity,
    private val onComplete: (Int?) -> Unit,
) {
    private var pending = false
    val isPending get() = pending

    private val consent = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pending = false
        when {
            result.resultCode != Activity.RESULT_OK -> onComplete(R.string.vpn_permission_denied)
            DataStore.serviceMode != Key.MODE_VPN -> onComplete(null)
            else -> startIfPrepared()
        }
    }

    init {
        activity.savedStateRegistry.registerSavedStateProvider(STATE_KEY) {
            Bundle().apply { putBoolean(STATE_KEY, pending) }
        }
    }

    fun restoreState() {
        pending = activity.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY)
            ?.getBoolean(STATE_KEY) == true
    }

    fun start() {
        if (pending) return
        if (DataStore.serviceMode != Key.MODE_VPN) {
            startService()
            return
        }
        val intent = try {
            VpnService.prepare(activity)
        } catch (error: SecurityException) {
            Logs.w(error)
            onComplete(R.string.vpn_consent_blocked)
            return
        }
        if (intent == null) {
            startService()
            return
        }
        pending = true
        try {
            consent.launch(intent)
        } catch (error: ActivityNotFoundException) {
            pending = false
            Logs.w(error)
            onComplete(R.string.vpn_consent_missing)
        } catch (error: SecurityException) {
            pending = false
            Logs.w(error)
            onComplete(R.string.vpn_consent_blocked)
        }
    }

    private fun startIfPrepared() {
        val prepared = try {
            VpnService.prepare(activity) == null
        } catch (error: SecurityException) {
            Logs.w(error)
            onComplete(R.string.vpn_consent_blocked)
            return
        }
        if (prepared) startService() else onComplete(R.string.vpn_permission_denied)
    }

    private fun startService() {
        val started = try {
            SagerNet.startService() != null
        } catch (error: SecurityException) {
            Logs.w(error)
            false
        } catch (error: IllegalStateException) {
            Logs.w(error)
            false
        }
        onComplete(if (started) null else R.string.connection_start_failed)
    }

    private companion object {
        const val STATE_KEY = "renown.vpnConsentPending"
    }
}
