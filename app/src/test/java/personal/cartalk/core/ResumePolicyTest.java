package personal.cartalk.core;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;
import personal.cartalk.core.ResumePolicy.Action;

public class ResumePolicyTest {
    private static final long TICK = 100;

    private final ResumePolicy policy = new ResumePolicy();
    private long now = 1_000_000;

    private boolean music;
    private boolean musicJustStarted;
    private boolean prompt;
    private boolean inCall;

    @Before public void start() { policy.reset(now); }

    @Test public void waitsHalfASecondBeforePressingTheBanner() {
        assertEquals(Action.NONE, banner());
        now += ResumePolicy.WAIT[0] - 1;
        assertEquals(Action.NONE, banner());
        now += 1;
        assertEquals(Action.TAP, banner());
    }

    @Test public void waitsForASpokenDirectionToFinish() {
        prompt = true;
        assertEquals(0, tapsDuring(10_000));
        prompt = false;
        assertEquals(1, tapsDuring(1_000));
    }

    @Test public void neverPressesDuringAPhoneCall() {
        inCall = true;
        assertEquals(0, tapsDuring(60_000));
    }

    @Test public void givesUpAfterSixPressesAndStaysQuiet() {
        int taps = 0;
        Action a;
        do {
            a = banner();
            if (a == Action.TAP) taps++;
            now += TICK;
        } while (a != Action.GIVE_UP && now < 1_120_000);

        assertEquals(Action.GIVE_UP, a);
        assertEquals(ResumePolicy.WAIT.length, taps);
        assertEquals(0, tapsDuring(60_000));
    }

    @Test public void pausesMusicThatWasAlreadyPlaying() {
        music = true;
        assertEquals(Action.PAUSE_MUSIC, banner());
        assertEquals(Action.NONE, banner());
        now += ResumePolicy.MUSIC_RETRY;
        assertEquals(Action.PAUSE_MUSIC, banner());
    }

    @Test public void musicStartedMidConversationWins() {
        clearFor(ResumePolicy.STABLE);
        music = musicJustStarted = true;
        assertEquals(Action.LET_MUSIC_WIN, banner());
        assertEquals(0, tapsDuring(60_000));
    }

    @Test public void musicThatWasCutOffAgainStillWinsOnceClaudeHasSettled() {
        clearFor(ResumePolicy.SETTLED);
        musicJustStarted = true;
        assertEquals(Action.LET_MUSIC_WIN, banner());
    }

    private Action banner() { return policy.next(now, true, music, musicJustStarted, prompt, inCall); }

    private void clearFor(long ms) {
        for (long end = now + ms; now < end; now += TICK) policy.next(now, false, false, false, false, false);
        policy.next(now, false, false, false, false, false);
    }

    private int tapsDuring(long ms) {
        int taps = 0;
        for (long end = now + ms; now < end; now += TICK) if (banner() == Action.TAP) taps++;
        return taps;
    }
}
