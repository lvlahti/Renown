package io.nekohasekai.sagernet.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Retained for old pending restart intents. Never launch the share chooser automatically.
 * Users can explicitly export diagnostics from Tools > Logs.
 */
class BlankActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_SEND_LOG = "sendLog"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
