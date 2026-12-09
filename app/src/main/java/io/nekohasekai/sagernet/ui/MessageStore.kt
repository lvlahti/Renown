package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.view.View
import androidx.annotation.StringRes
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.ktx.Logs
import java.lang.ref.WeakReference

object MessageStore {
    private var currentActivity: WeakReference<Activity>? = null
    private var snackbar: WeakReference<Snackbar>? = null

    fun setCurrentActivity(activity: Activity) {
        currentActivity = WeakReference(activity)
    }

    /** The recorded foreground activity (it may be destroyed already; callers check). */
    fun getCurrentActivity(): Activity? = currentActivity?.get()

    fun showMessage(message: String) {
        val activity = currentActivity?.get()?.takeIf { !it.isFinishing && !it.isDestroyed } ?: return
        try {
            val rootView = activity.window.decorView.findViewById<View>(android.R.id.content)
            snackbar?.get()?.dismiss()
            val bar = Snackbar.make(rootView, message, Snackbar.LENGTH_LONG)
            bar.addCallback(object : Snackbar.Callback() {
                override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                    if (snackbar?.get() === transientBottomBar) snackbar = null
                }
            })
            snackbar = WeakReference(bar)
            bar.show()
        } catch (e: Exception) {
            Logs.w("Failed to show snackbar", e)
        }
    }

    fun showMessage(activity: Activity, @StringRes resId: Int) {
        showMessage(activity.getString(resId))
    }

    fun showMessage(activity: Activity, message: String) {
        showMessage(message)
    }

    fun showMessage(activity: Activity, @StringRes resId: Int, vararg formatArgs: Any) {
        showMessage(activity.getString(resId, *formatArgs))
    }
} 
