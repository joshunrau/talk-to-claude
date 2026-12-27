package personal.cartalk

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import personal.cartalk.AndroidPhone.Companion.CLAUDE
import personal.cartalk.core.Opening

/** Invisible. Wakes the phone's screen, opens Claude and closes itself. Never asks for or bypasses a PIN. */
class HandOffActivity : Activity() {
    private val scope = MainScope()
    private val how get() = Opening.entries.find { it.name == intent.action } ?: Opening.NEW_CHAT
    private var opening: Job? = null
    private var done = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        scope.launch {
            delay(5000)
            finishWith(false, LOCKED)
        }
    }

    override fun onResume() {
        super.onResume()
        scope.launch { unlockThenOpen() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun unlockThenOpen() {
        if (done) return
        val keyguard = getSystemService(KeyguardManager::class.java)
        when {
            !keyguard.isKeyguardLocked -> open()
            keyguard.isDeviceLocked -> finishWith(false, LOCKED)
            // Extend Unlock is keeping the phone unlocked, so the lock screen just needs to slide away.
            else -> keyguard.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = open()
                    override fun onDismissError() = finishWith(false, LOCKED)
                    override fun onDismissCancelled() = finishWith(false, LOCKED)
                },
            )
        }
    }

    private fun open() {
        if (done || opening?.isActive == true) return
        opening = scope.launch {
            try {
                if (how == Opening.ASSISTANT) openAssistant() else openClaude()
            } catch (e: CancellationException) {
                throw e // this screen is closing
            } catch (e: RuntimeException) {
                Report.add("Hand-off failed: $e")
                finishWith(false, "Android wouldn't open Claude")
            }
        }
    }

    private fun openClaude() {
        val current = if (how == Opening.CURRENT_CHAT) packageManager.getLaunchIntentForPackage(CLAUDE) else null
        val link = intent.getStringExtra(LINK) ?: "https://claude.ai/new"
        val launch = current ?: Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(CLAUDE)
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finishWith(true, "opened Claude")
    }

    private suspend fun openAssistant() {
        repeat(6) {
            if (!app.talk.mayInvokeAssistant()) return finishWith(false, "Assistant launch cancelled")
            val args = Bundle()
            args.putInt("invocation_type", 6) // the value Android sends for a held power button
            args.putLong("android.intent.extra.TIME", SystemClock.uptimeMillis())
            if (showAssist(args)) return finishWith(true, "asked Android for the assistant")
            delay(250)
        }
        finishWith(false, "Claude opened, but voice mode didn't start")
    }

    private fun finishWith(ok: Boolean, why: String) {
        if (done) return
        done = true
        app.talk.handedOff(ok, why)
        if (how != Opening.ASSISTANT) return finish()
        // The assistant belongs to this screen for a moment, so don't vanish from under it.
        scope.launch {
            delay(600)
            finish()
        }
    }

    companion object {
        /** The page to open in Claude instead of a new chat. */
        const val LINK = "link"
        private const val LOCKED = "When parked, unlock your phone, then try again"
    }
}
