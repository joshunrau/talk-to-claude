package personal.cartalk.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import personal.cartalk.core.Talk.Phase

/** Android's copy of Claude's screen can be seconds old. */
@RunWith(Parameterized::class)
class StaleScreenTest(private val age: Long) {
    @Test fun `the resume gesture is only sent once per visible banner`() = drive {
        phone.staleFor = age
        phone.bannerIsButton = false
        startTalking()
        pass(10000)
        assertTrue(talking)
        assertEquals(1, phone.touches)
        phone.say(5000)
        pass(15000)
        assertTrue(talking)
        assertEquals(2, phone.touches)
    }

    @Test fun `stop is quick and the music comes back`() = drive {
        phone.staleFor = age
        phone.music = true
        startTalking()
        pass(14000)
        assertTrue(talking)
        val before = phone.deadPresses
        talk.stop()
        pass(1500)
        assertFalse(phone.alive)
        assertEquals(Phase.IDLE, phase)
        pass(6000)
        assertTrue(phone.music)
        assertEquals("pressed things that were gone", before, phone.deadPresses)
    }

    @Test fun `one click on Spotify is enough`() = drive {
        phone.staleFor = age
        phone.claudeTakesBack = true
        startTalking()
        pass(14000)
        phone.startMusic()
        pass(15000)
        assertFalse(phone.alive)
        assertTrue(phone.music)
        assertEquals(Phase.IDLE, phase)
    }

    @Test fun `voice is started once`() = drive {
        phone.staleFor = age
        startTalking()
        pass(14000)
        assertTrue(talking)
        assertEquals(1, phone.voicePresses)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} ms old")
        fun ages() = listOf(700L, 2500L, 4000L)
    }
}
