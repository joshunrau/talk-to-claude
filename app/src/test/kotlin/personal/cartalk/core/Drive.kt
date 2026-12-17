@file:OptIn(ExperimentalCoroutinesApi::class)

package personal.cartalk.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Runs the real [Talk] against a [SimulatedPhone], on a clock that only [pass] moves. */
fun drive(scenario: Drive.() -> Unit) = runTest { Drive(this).scenario() }

class Drive(private val test: TestScope) {
    private val now: () -> Long = { 1_000_000 + test.currentTime }
    val phone = SimulatedPhone(test.backgroundScope, now)
    private var appScope = newScope()
    var talk = newTalk()
        private set

    val phase get() = talk.state.value.phase
    val detail get() = talk.state.value.detail
    val talking get() = phase == Talk.Phase.TALKING && phone.alive && phone.screen != SimulatedPhone.Screen.PAUSED

    fun pass(ms: Long) {
        test.advanceTimeBy(ms)
        test.runCurrent()
    }

    /** Asks for a new chat and gives it time to get going. */
    fun startTalking() {
        talk.start(fresh = true)
        pass(8000)
    }

    /** Android stopped our app and started it again. Claude carries on. */
    fun restartApp() {
        appScope.cancel()
        appScope = newScope()
        talk = newTalk()
    }

    private fun newScope() =
        CoroutineScope(test.backgroundScope.coroutineContext + Job(test.backgroundScope.coroutineContext.job))

    private fun newTalk() =
        Talk(phone, phone, phone, phone, appScope, now, log = {}).also { phone.talk = it }
}
