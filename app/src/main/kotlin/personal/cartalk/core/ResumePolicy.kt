package personal.cartalk.core

/** Decides what to do about Claude's "Paused while another app is using audio" banner. Times are in milliseconds. */
class ResumePolicy {
    enum class Action {
        NONE,

        /** Press the banner. Claude then takes the audio, and Android pauses whatever else is playing. */
        TAP,

        /** The driver put music on mid-conversation, so they're done with Claude. */
        LET_MUSIC_WIN,

        /** Something keeps taking the audio back. Stop pressing and say so. */
        GIVE_UP,
    }

    private var bannerSince: Long? = null
    private var clearSince: Long? = null
    private var lastTap: Long? = null
    private var taps = 0
    private var wasStable = false
    private var wasSettled = false
    /** No more attempts for this banner. The passive watcher can wait for a new screen event. */
    var done = false
        private set

    fun reset(now: Long) {
        bannerSince = null
        clearSince = now
        lastTap = null
        taps = 0
        wasStable = false
        wasSettled = false
        done = false
    }

    /**
     * @param banner the banner is on screen
     * @param music a music or podcast app is playing
     * @param justStarted a music app started playing in the last moments, even if it has been stopped again since
     * @param prompt a spoken direction is playing
     * @param inCall a real phone call is ringing or running
     */
    fun next(
        now: Long,
        banner: Boolean,
        music: Boolean = false,
        justStarted: Boolean = false,
        prompt: Boolean = false,
        inCall: Boolean = false,
    ): Action {
        if (!banner) {
            clear(now)
            return Action.NONE
        }
        val since = bannerSince ?: now.also {
            bannerSince = now
            wasSettled = clearSince?.let { clear -> now - clear >= SETTLED } ?: false
        }
        if (done) return Action.NONE
        if (inCall || prompt) {
            bannerSince = now // start the wait again once it's quiet
            return Action.NONE
        }
        if ((wasStable && music) || ((wasStable || wasSettled) && justStarted)) {
            done = true
            return Action.LET_MUSIC_WIN
        }
        val wait = WAIT[minOf(taps, WAIT.lastIndex)]
        if (now - since < WAIT[0] || lastTap?.let { now - it < wait } == true) return Action.NONE
        if (taps >= WAIT.size) {
            done = true
            return Action.GIVE_UP
        }
        taps++
        lastTap = now
        return Action.TAP
    }

    private fun clear(now: Long) {
        if (bannerSince != null || clearSince == null) {
            bannerSince = null
            clearSince = now
        }
        if (now - (clearSince ?: now) >= STABLE) {
            wasStable = true
            done = false
            taps = 0
        }
    }

    companion object {
        /** Wait this long before each press in a row, so a spoken direction can finish and we never hammer the button. */
        val WAIT = longArrayOf(500, 1000, 2000, 3500, 5000, 5000)

        /** Claude ran at least this long without the banner: the last press worked. */
        const val STABLE = 8000L

        /** Claude had been listening at least this long, so music starting now is the driver's choice. */
        const val SETTLED = 2000L
    }
}
