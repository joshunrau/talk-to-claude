package personal.cartalk;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SoundTest {
    @Test public void claudesOwnSoundIsNotMusicWithoutHandsFree() {
        assertFalse(Sound.isMusicOn(1, false, true));
        assertTrue(Sound.isMusicOn(2, false, true));
    }

    @Test public void overHandsFreeAnyMediaSoundIsMusic() {
        assertFalse(Sound.isMusicOn(0, true, true));
        assertTrue(Sound.isMusicOn(1, true, true));
    }

    @Test public void withoutClaudeAnyMediaSoundIsMusic() {
        assertFalse(Sound.isMusicOn(0, false, false));
        assertTrue(Sound.isMusicOn(1, false, false));
    }
}
