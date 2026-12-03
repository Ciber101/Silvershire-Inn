package com.silvershireinn.app.ui.contacts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Shows a profile sheet from the floating chat (a window over other apps can't host one).
 * The floating chat steps aside while it is open and comes back when it closes, unless a
 * button in the sheet goes on into the app (Message, call, Edit my profile...).
 */
class ProfileSheetActivity : AppCompatActivity() {
    companion object {
        private const val EXTRA_USER = "user"
        fun start(context: Context, user: String) {
            context.startActivity(Intent(context, ProfileSheetActivity::class.java)
                .putExtra(EXTRA_USER, user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }

    /** Set by the sheet when one of its buttons opens another screen. */
    var leaving = false
    private var told = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val user = intent.getStringExtra(EXTRA_USER)
        if (user.isNullOrBlank()) { finish(); return }
        if (savedInstanceState == null)
            ContactProfileBottomSheet.newInstance(user).show(supportFragmentManager, "profile_sheet")
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        if (told) return
        told = true
        val ctx = applicationContext
        if (leaving) com.silvershireinn.app.ui.chathead.ChatHeadService.leaveForApp(ctx)
        else com.silvershireinn.app.ui.chathead.ChatHeadService.restoreAfterViewer(ctx)
    }
}
