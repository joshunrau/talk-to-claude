package personal.cartalk.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Runs one conversation: opens Claude, starts voice mode, presses "Tap to resume", and stops.
 *
 * It never pauses or plays music. Android pauses the music when Claude takes the audio and hands the audio back when
 * Claude closes, and the music app then carries on by itself, but only if nobody else pressed pause.
 *
 * Call it from one thread only, the one [scope] runs on. [now] is in milliseconds and never goes back.
 */
class Talk(
    private val phone: Phone,
    private val audio: Audio,
    private val car: Car,
    private val options: Options,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val log: (String) -> Unit,
) {
    enum class Phase { IDLE, STARTING, TALKING, STOPPING, PROBLEM }

    data class State(val phase: Phase, val detail: String = "") {
        val busy get() = phase == Phase.STARTING || phase == Phase.TALKING
    }

    private val _state = MutableStateFlow(State(Phase.IDLE))
    val state: StateFlow<State> = _state.asStateFlow()
    val busy get() = state.value.busy
    private val phase get() = state.value.phase

    private val policy = ResumePolicy()
    private var touchedBanner = false
    private var chat: Chat? = null

    /** The running conversation, or the closing of it. A new one always replaces it. */
    private var job: Job? = null

    /** Looks after a Claude that was opened without this app. */
    private var watch: Job? = null

    /** The driver ended it. Don't bring Claude back until voice mode is opened again. */
    private var stopped = false
    private var microphoneClosedSinceStop = false
    private var noPlainPlayUntil = Long.MIN_VALUE

    /** When the latest conversation was asked for. */
    val startedAt: Long get() = chat?.startedAt ?: 0

    /** The car may send "play" by itself just after audio changes hands. That must not bring Claude straight back. */
    val plainPlayAllowed get() = !busy && phase != Phase.STOPPING && now() >= noPlainPlayUntil

    init {
        audio.onMusicStarted = ::musicStarted
    }

    /** What is known about one conversation. */
    private inner class Chat(val fresh: Boolean) {
        val startedAt = now()

        /** When Claude was opened, or null while that is still going on. */
        var openedAt: Long? = null
        var voicePressedAt: Long? = null
        var voicePresses = 0
        var triedAssistant = false
        var restarted = false
        var talkingSince = startedAt

        /** Claude has been heard, so from then on silence means it's gone. */
        var heard = false

        /** The car was connected at some point, so the conversation ends with the drive. */
        var inCar = car.connectedNow()
        private var callBefore = audio.callSound
        private var microphoneBefore = audio.microphoneOpen

        /** Voice mode is running, going by sound and microphone rather than by what Claude's screen shows. */
        fun alive(): Boolean {
            val call = audio.callSound
            val microphone = audio.microphoneOpen
            // Something else had these open when we started. Once it lets go, they tell us about Claude.
            callBefore = callBefore && call
            microphoneBefore = microphoneBefore && microphone
            return (call && !callBefore) || (microphone && !microphoneBefore)
        }

        fun sinceVoicePress() = voicePressedAt?.let { now() - it } ?: Long.MAX_VALUE
    }

    // ---- what the car, the phone's screen and the helper ask for ----

    /** Starts a conversation in a new chat, or in the one that was open last. */
    fun start(fresh: Boolean) {
        if (busy) return
        log("Start, " + if (fresh) "new chat" else "current chat")
        val trouble = when {
            !phone.claudeInstalled -> "The Claude app isn't installed"
            !phone.helperOn -> "When parked, turn on the helper in Talk to Claude"
            phone.locked -> "When parked, unlock your phone, then try again"
            else -> null
        }
        if (trouble != null) return problem(trouble)

        val chat = Chat(fresh).also { this.chat = it }
        stopped = false
        touchedBanner = false
        policy.reset(now())
        set(Phase.STARTING, "Opening Claude")
        phone.keepAwake(true)
        if (!phone.open(if (fresh) Opening.NEW_CHAT else Opening.CURRENT_CHAT)) return problem(CANT_OPEN)
        replaceJob { converse(chat) }
    }

    /** Ends the conversation. */
    fun stop() {
        if (!busy) return
        log("Stop")
        close("Stopping Claude")
    }

    /** Play was pressed on the tile during a conversation: get a paused Claude going again. */
    fun resumeNow() {
        if (phase != Phase.TALKING) return
        policy.reset(now())
        if (phone.claudeScreen().isEmpty) phone.open(Opening.CURRENT_CHAT)
    }

    /** Whether [Phone.open] got as far as opening Claude. */
    fun handedOff(ok: Boolean, why: String) {
        log("Hand-off: $why")
        if (phase != Phase.STARTING) return
        if (ok) chat?.openedAt = now() else problem(why)
    }

    fun helperChanged() {
        if (!phone.helperOn && busy) problem("The helper was turned off")
    }

    /** Claude's screen changed. Outside a conversation this matters only in the car. */
    fun claudeChanged() {
        if (busy || phase == Phase.STOPPING || watch?.isActive == true) return
        if (!options.autoResume || !car.connected()) return
        watch = scope.launch {
            delay(250)
            watchClaude()
        }
    }

    /** Music came on. During a conversation that means you're done with Claude, wherever Claude is on the phone. */
    private fun musicStarted() {
        if (phase != Phase.TALKING || audio.inPhoneCall) return
        if (now() - (chat?.talkingSince ?: return) <= 1500) return
        log("You started music, closing Claude's voice mode")
        close("Back to your music")
    }

    // ---- a conversation ----

    private suspend fun converse(chat: Chat) {
        while (startVoice(chat)) {
            policy.reset(now())
            chat.talkingSince = now()
            set(Phase.TALKING)
            if (!follow(chat)) return
            set(Phase.STARTING, "Opening Claude")
        }
    }

    /** Gets voice mode going. False if it didn't start. */
    private suspend fun startVoice(chat: Chat): Boolean {
        while (true) {
            delay(TICK)
            val screen = phone.claudeScreen()
            val alive = chat.alive()
            val openFor = chat.openedAt?.let { now() - it }
            // For a new chat, voice mode left over from the previous one doesn't count.
            val ours = chat.voicePresses > 0 || chat.triedAssistant || !chat.fresh
            if (openFor != null && ours && (alive || screen.voiceOpen)) {
                log("Voice mode is open, " + if (screen.banner != null) "paused" else "microphone ${microphone()}")
                chat.heard = alive
                return true
            }

            val mayPress = openFor != null && openFor > LET_CHAT_LOAD && !screen.voiceOpen &&
                chat.voicePresses < 3 && chat.sinceVoicePress() > 3500
            val button = if (mayPress) screen.voiceButton else null
            val age = now() - chat.startedAt
            when {
                // If it's refused, the button is already gone. Look again on the next round, never tap blindly.
                button != null -> if (phone.press(button)) {
                    chat.voicePresses++
                    chat.voicePressedAt = now()
                    log("Pressed Claude's voice button")
                }
                !chat.triedAssistant && chat.voicePresses == 0 && age > TRY_ASSISTANT_AFTER &&
                    phone.claudeIsAssistant -> {
                    chat.triedAssistant = true
                    log("No voice button found, trying the assistant. Buttons:\n" + screen.describeButtons())
                    if (!phone.open(Opening.ASSISTANT)) {
                        problem(CANT_OPEN)
                        return false
                    }
                }
                age > GIVE_UP_AFTER -> {
                    log("Gave up starting. Buttons:\n" + screen.describeButtons())
                    // Claude pressed but no microphone seen: it may well be talking. Follow it instead of failing.
                    if (chat.voicePresses > 0) return true
                    problem("Claude opened, but voice mode didn't start")
                    return false
                }
            }
        }
    }

    /** Keeps the conversation going until it's over. True if voice mode has to be started once more. */
    private suspend fun follow(chat: Chat): Boolean {
        var lastActive = now()
        var goneSince: Long? = null
        var onScreen = true
        var described = false
        while (true) {
            delay(TICK)
            val screen = phone.claudeScreen()
            handleBanner(screen.banner)
            if (phase != Phase.TALKING) return false

            if (car.connected()) {
                chat.inCar = true
            } else if (chat.inCar) {
                carLeft()
                return false
            }
            if (onScreen == screen.isEmpty) {
                onScreen = !onScreen
                log(
                    if (onScreen) "Claude is on the phone's screen"
                    else "Claude left the phone's screen (screen ${if (phone.screenOn) "on" else "off"})",
                )
            }

            val alive = chat.alive()
            chat.heard = chat.heard || alive
            val open = alive || screen.voiceOpen
            if (open) lastActive = now()
            // Never heard it at all: fall back to what the screen says.
            val gone = !open && (chat.heard || (chat.voicePresses > 0 && screen.voiceButton != null))
            val since = if (gone) goneSince ?: now() else null
            goneSince = since
            val goneFor = since?.let { now() - it } ?: 0
            if (goneFor > 1200 && chat.fresh && !chat.restarted && chat.sinceVoicePress() < EARLY) {
                // Once only. Closing it again means you closed it.
                log("Voice mode closed right after starting, starting it again")
                chat.restarted = true
                chat.heard = false
                return true
            }
            if (goneFor > 2500 || now() - lastActive > QUIET_END) {
                ended()
                return false
            }
            if (!described && screen.banner == null && !screen.isEmpty && now() - chat.startedAt > 6000) {
                described = true
                log("Voice mode buttons:\n" + screen.describeButtons())
            }
            if (now() - chat.startedAt > MAX_LENGTH) {
                stop()
                return false
            }
        }
    }

    private fun handleBanner(banner: UiNode?) {
        if (banner == null) touchedBanner = false
        if (!options.autoResume) return
        val action = policy.next(
            now(), banner != null, audio.musicPlaying, audio.musicJustStarted, audio.promptPlaying, audio.inPhoneCall,
        )
        when (action) {
            ResumePolicy.Action.TAP -> if (banner != null) resume(banner)
            ResumePolicy.Action.LET_MUSIC_WIN -> if (phase == Phase.TALKING) close("Back to your music")
            ResumePolicy.Action.GIVE_UP -> {
                log("Claude keeps getting paused, giving up")
                if (phase == Phase.TALKING) ended("Something else keeps taking the audio")
            }
            ResumePolicy.Action.NONE -> {}
        }
    }

    private fun resume(banner: UiNode) {
        val talking = phase == Phase.TALKING
        // Without the car, only a conversation that never was in the car is resumed.
        if ((!talking || chat?.inCar == true) && !car.connectedNow()) {
            if (talking) carLeft()
            return
        }
        val button = ClaudeScreen.bannerButton(banner)
        // A gesture can land on a different control while Android is still showing us the old banner.
        // Wait until it has disappeared before allowing another coordinate tap.
        if (button == null && touchedBanner) return
        val ok = if (button != null) phone.press(button) else phone.touch(banner).also { touchedBanner = it }
        log("Pressed \"Tap to resume\" (${if (button != null) "button" else "touch"}): $ok")
    }

    /**
     * Android Auto pauses Claude when the car goes off. Pressing "Tap to resume" then would leave the phone listening
     * after the driver has walked away.
     */
    private fun carLeft() {
        log("The car disconnected, closing Claude's voice mode")
        close("Stopping Claude")
    }

    // ---- the end of it ----

    private fun close(why: String) {
        val chat = chat ?: return
        markStopped()
        set(Phase.STOPPING, why)
        replaceJob { closeVoice(chat) }
    }

    /**
     * Leaves Claude's voice mode, which hands the audio back to the music. A voice mode that is only paused, or that
     * sits behind another app, keeps hold of the audio and cuts the music off again. This goes by whether Claude is
     * still heard, because what the screen shows can lag behind.
     */
    private suspend fun closeVoice(chat: Chat) {
        val since = now()
        var askedAt = since
        var stopPresses = 0
        var quiet = 0
        var broughtForward = false
        var openedNewChat = false
        while (true) {
            val screen = phone.claudeScreen()
            var wait = 300L
            if (!chat.alive() && (chat.heard || !screen.voiceOpen)) {
                if (++quiet >= 2) return closed(true)
            } else {
                quiet = 0
                when {
                    !phone.helperOn || now() - since > 11000 -> {
                        log("Couldn't close voice mode" + if (screen.isEmpty) "" else ". Buttons:\n" + screen.describeButtons())
                        log("Taking the audio instead: " + audio.interrupt())
                        return closed(false)
                    }
                    screen.voiceOpen && stopPresses < 4 -> {
                        pressStop(screen)
                        stopPresses++
                        wait = 600
                    }
                    screen.isEmpty && !broughtForward -> {
                        log("Claude isn't on the phone's screen, bringing it up to close it")
                        broughtForward = true
                        askedAt = now()
                        phone.open(Opening.CURRENT_CHAT)
                    }
                    !screen.voiceOpen && !openedNewChat && now() - askedAt > 4000 -> {
                        log("Claude's controls don't show up, opening a new chat to end the old one")
                        openedNewChat = true
                        phone.open(Opening.NEW_CHAT)
                        wait = 1000
                    }
                }
            }
            delay(wait)
        }
    }

    private fun pressStop(screen: ClaudeScreen) {
        val button = screen.endButton
        if (button != null) {
            log("Pressed Claude's stop button" + if (phone.press(button)) "" else ", but it was already gone")
        } else {
            log("No stop button recognised, going back. Buttons:\n" + screen.describeButtons())
            phone.goBack()
        }
    }

    private fun closed(ok: Boolean) {
        log(if (ok) "Voice mode is closed" else "Voice mode may still be open")
        noPlainPlayUntil = now() + 2500
        phone.keepAwake(false)
        set(Phase.IDLE, if (ok) "" else "Claude may still be listening")
    }

    /** It ended without us closing it. */
    private fun ended(why: String = "") {
        log("Conversation over")
        markStopped()
        phone.keepAwake(false)
        set(Phase.IDLE, why)
    }

    private fun problem(what: String) {
        log("Problem: $what")
        job?.cancel()
        phone.keepAwake(false)
        set(Phase.PROBLEM, what)
    }

    private fun markStopped() {
        stopped = true
        microphoneClosedSinceStop = false
    }

    // ---- Claude opened without this app ----

    /**
     * Claude can also be opened with the power button. In the car its banner is handled the same way, unless the
     * driver just ended the conversation.
     */
    private suspend fun watchClaude() {
        while (!busy && phase != Phase.STOPPING && phone.helperOn) {
            val banner = phone.claudeScreen().banner
            if (driverIsDone(banner)) return
            if (banner == null && !audio.microphoneOpen) policy.reset(now())
            handleBanner(banner)
            if (banner == null || !options.autoResume) return
            delay(TICK)
        }
    }

    /** True from the moment the driver ends a conversation until voice mode is opened again. */
    private fun driverIsDone(banner: UiNode?): Boolean {
        if (!stopped) return false
        if (!audio.microphoneOpen) microphoneClosedSinceStop = true
        else if (microphoneClosedSinceStop && banner == null) stopped = false
        return stopped
    }

    // ---- helpers ----

    private fun replaceJob(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }

    private fun set(phase: Phase, detail: String = "") {
        _state.value = State(phase, detail)
        audio.claudeIsOn(phase == Phase.TALKING)
    }

    private fun microphone() = if (audio.microphoneOpen) "open" else "closed"

    private companion object {
        const val TICK = 350L

        /** After this long without a voice button, try the assistant route once. */
        const val TRY_ASSISTANT_AFTER = 8000L
        const val GIVE_UP_AFTER = 16000L

        /** Claude may still show the previous chat for a moment. Don't press the voice button in that one. */
        const val LET_CHAT_LOAD = 1800L

        /** If voice mode closes this soon after it was started, the chat reloaded under it. Start it again. */
        const val EARLY = 5500L

        /** Nothing listening, playing or paused for this long: the conversation is over. */
        const val QUIET_END = 25000L
        const val MAX_LENGTH = 2 * 60 * 60 * 1000L

        const val CANT_OPEN = "Android wouldn't open Claude"
    }
}
