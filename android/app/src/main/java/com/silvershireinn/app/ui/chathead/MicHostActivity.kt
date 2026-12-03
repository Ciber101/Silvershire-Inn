package com.silvershireinn.app.ui.chathead

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * Invisible screen held open while the floating chat records a voice message.
 *
 * Android only lets an app hear the microphone while one of its screens is in front (or a call
 * is running). A window floating over other apps doesn't count, so voice messages recorded in
 * the floating chat came out silent. While this empty, see-through screen is open the app counts
 * as in front and the recording has sound. It takes no taps and no keyboard, and closes as soon
 * as the recording stops.
 */
class MicHostActivity : Activity() {
    companion object {
        @Volatile private var current: WeakReference<MicHostActivity>? = null
        @Volatile private var wanted = false

        fun start(context: Context) {
            wanted = true
            if (current?.get()?.isFinishing == false) return
            try {
                context.startActivity(Intent(context, MicHostActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
            } catch (_: Throwable) {}
        }

        fun stop() {
            wanted = false
            current?.get()?.let { a -> a.runOnUiThread { if (!a.isFinishing) a.finish() } }
            current = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Taps and typing go to the floating chat and the app underneath, not here
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        if (!wanted) { finish(); return }
        current = WeakReference(this)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
