package personal.cartalk.core;

/**
 * Decides what to do about Claude's "Paused while another app is using audio" banner. No Android code, so every
 * rule here is covered by tests.
 */
public final class ResumePolicy {
    public enum Action {
        NONE,
        /** Music is holding the audio: pause it first. */
        PAUSE_MUSIC,
        /** Press the banner. */
        TAP,
        /** The driver put music on mid-conversation, so they're done with Claude. */
        LET_MUSIC_WIN,
        /** Something keeps taking the audio back. Stop pressing and say so. */
        GIVE_UP
    }

    /** Wait this long before each press in a row, so a spoken direction can finish and we never hammer the button. */
    static final long[] WAIT = {500, 1000, 2000, 3500, 5000, 5000};
    /** Claude ran at least this long without the banner: the last press worked. */
    static final long STABLE = 8000;
    /** Claude had been listening at least this long, so music starting now is the driver's choice. */
    static final long SETTLED = 2000;
    static final long MUSIC_RETRY = 1500;
    static final int MUSIC_TRIES = 3;

    private long bannerSince = -1;
    private long clearSince = -1;
    private long lastTap = -100000;
    private long lastMusicPause = -100000;
    private int musicPauses;
    private int taps;
    private boolean wasStable;
    private boolean wasSettled;
    private boolean done;

    public void reset(long now) {
        bannerSince = -1;
        clearSince = now;
        lastTap = lastMusicPause = now - 100000;
        musicPauses = taps = 0;
        wasStable = wasSettled = done = false;
    }

    /**
     * @param banner  the banner is on screen
     * @param music   a music or podcast app is playing
     * @param justStarted a music app started playing in the last moments, even if it has been stopped again since
     * @param prompt  a spoken direction is playing
     * @param inCall  a real phone call is ringing or running
     */
    public Action next(long now, boolean banner, boolean music, boolean justStarted, boolean prompt,
            boolean inCall) {
        if (!banner) {
            if (bannerSince >= 0 || clearSince < 0) {
                bannerSince = -1;
                clearSince = now;
            }
            if (now - clearSince >= STABLE) {
                wasStable = true;
                done = false;
                taps = musicPauses = 0;
            }
            return Action.NONE;
        }
        if (bannerSince < 0) {
            bannerSince = now;
            wasSettled = clearSince >= 0 && now - clearSince >= SETTLED;
        }
        if (done) return Action.NONE;
        if (inCall || prompt) {
            bannerSince = now; // start the wait again once it's quiet
            return Action.NONE;
        }
        if ((wasStable && music) || ((wasStable || wasSettled) && justStarted)) {
            done = true;
            return Action.LET_MUSIC_WIN;
        }
        if (music) {
            if (now - lastMusicPause < MUSIC_RETRY) return Action.NONE;
            if (musicPauses >= MUSIC_TRIES) {
                done = true;
                return Action.GIVE_UP;
            }
            musicPauses++;
            lastMusicPause = now;
            return Action.PAUSE_MUSIC;
        }
        long wait = WAIT[Math.min(taps, WAIT.length - 1)];
        if (now - bannerSince < WAIT[0] || now - lastTap < wait) return Action.NONE;
        if (taps >= WAIT.length) {
            done = true;
            return Action.GIVE_UP;
        }
        taps++;
        lastTap = now;
        return Action.TAP;
    }
}
