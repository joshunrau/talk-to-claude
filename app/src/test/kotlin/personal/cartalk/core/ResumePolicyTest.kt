package personal.cartalk.core

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import personal.cartalk.core.ResumePolicy.Action

class ResumePolicyTest {
    private val policy = ResumePolicy()
    private var now = 1_000_000L
    private var music = false
    private var justStarted = false
    private var prompt = false
    private var inCall = false

    @Before fun start() = policy.reset(now)

    @Test fun `waits half a second before pressing the banner`() {
        assertEquals(Action.NONE, banner())
        now += ResumePolicy.WAIT[0] - 1
        assertEquals(Action.NONE, banner())
        now += 1
        assertEquals(Action.TAP, banner())
    }

    @Test fun `waits for a spoken direction to finish`() {
        prompt = true
        assertEquals(0, tapsDuring(10_000))
        prompt = false
        assertEquals(1, tapsDuring(1_000))
    }

    @Test fun `never presses during a phone call`() {
        inCall = true
        assertEquals(0, tapsDuring(60_000))
    }

    @Test fun `gives up after six presses and stays quiet`() {
        val actions = generateSequence { banner().also { now += TICK } }.take(1200).takeWhile { it != Action.GIVE_UP }

        assertEquals(ResumePolicy.WAIT.size, actions.count { it == Action.TAP })
        assertEquals(0, tapsDuring(60_000))
    }

    @Test fun `music that was already playing does not stop the press`() {
        music = true
        assertEquals(1, tapsDuring(1_000))
    }

    @Test fun `music started mid-conversation wins`() {
        clearFor(ResumePolicy.STABLE)
        music = true
        justStarted = true
        assertEquals(Action.LET_MUSIC_WIN, banner())
        assertEquals(0, tapsDuring(60_000))
    }

    @Test fun `music that was cut off again still wins once Claude has settled`() {
        clearFor(ResumePolicy.SETTLED)
        justStarted = true
        assertEquals(Action.LET_MUSIC_WIN, banner())
    }

    private fun banner() = policy.next(now, true, music, justStarted, prompt, inCall)

    private fun clearFor(ms: Long) {
        val end = now + ms
        while (now < end) {
            policy.next(now, banner = false)
            now += TICK
        }
        policy.next(now, banner = false)
    }

    private fun tapsDuring(ms: Long): Int {
        val end = now + ms
        var taps = 0
        while (now < end) {
            if (banner() == Action.TAP) taps++
            now += TICK
        }
        return taps
    }

    private companion object {
        const val TICK = 100L
    }
}
