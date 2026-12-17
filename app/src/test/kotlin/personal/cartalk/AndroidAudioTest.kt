package personal.cartalk

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import personal.cartalk.AndroidAudio.Companion.isMusicOn

class AndroidAudioTest {
    @Test fun `without hands-free, Claude's own sound is not music`() {
        assertFalse(isMusicOn(mediaSounds = 1, callSound = false, claudeOn = true))
        assertTrue(isMusicOn(mediaSounds = 2, callSound = false, claudeOn = true))
    }

    @Test fun `over hands-free, any media sound is music`() {
        assertFalse(isMusicOn(mediaSounds = 0, callSound = true, claudeOn = true))
        assertTrue(isMusicOn(mediaSounds = 1, callSound = true, claudeOn = true))
    }

    @Test fun `without Claude, any media sound is music`() {
        assertFalse(isMusicOn(mediaSounds = 0, callSound = false, claudeOn = false))
        assertTrue(isMusicOn(mediaSounds = 1, callSound = false, claudeOn = false))
    }
}
