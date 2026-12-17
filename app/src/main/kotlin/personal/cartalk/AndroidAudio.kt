package personal.cartalk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import personal.cartalk.core.Audio

/** What is playing or recording. Records nothing and plays nothing itself. */
class AndroidAudio(context: Context) : Audio {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var musicStartedAt: Long? = null
    private var musicWasOn = false
    private var claudeOn = false
    private var lastPlaying = ""

    override var onMusicStarted: () -> Unit = {}

    init {
        // Music can start and be cut off again faster than the regular checks, so Android reports it as it happens.
        audio.registerAudioPlaybackCallback(
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(now: List<AudioPlaybackConfiguration>) = playingChanged(now)
            },
            main,
        )
    }

    private fun playingChanged(now: List<AudioPlaybackConfiguration>) {
        val playing = now.joinToString { it.describe() }
        if (playing != lastPlaying) {
            lastPlaying = playing
            Report.add("Playing: ${playing.ifEmpty { "nothing" }}; microphone ${if (microphoneOpen) "open" else "closed"}")
        }
        val on = musicIn(now)
        if (on == musicWasOn) return
        musicWasOn = on
        if (!on) return
        musicStartedAt = SystemClock.elapsedRealtime()
        onMusicStarted()
    }

    override fun claudeIsOn(on: Boolean) {
        claudeOn = on
        musicWasOn = musicIn(audio.activePlaybackConfigurations)
    }

    override val musicPlaying get() = audio.isMusicActive && musicIn(audio.activePlaybackConfigurations)
    override val musicJustStarted get() = musicStartedAt?.let { SystemClock.elapsedRealtime() - it < 2500 } ?: false
    override val promptPlaying get() = isPlaying(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    override val callSound get() = isPlaying(AudioAttributes.USAGE_VOICE_COMMUNICATION)
    override val microphoneOpen get() = audio.activeRecordingConfigurations.isNotEmpty()
    override val inPhoneCall get() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE

    override fun interrupt(): Boolean {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .build()
        val granted = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        main.postDelayed({ audio.abandonAudioFocusRequest(request) }, 500)
        return granted
    }

    private fun musicIn(playing: List<AudioPlaybackConfiguration>) = isMusicOn(
        mediaSounds = playing.count { it.isMedia },
        callSound = playing.any { it.audioAttributes.usage == AudioAttributes.USAGE_VOICE_COMMUNICATION },
        claudeOn = claudeOn || microphoneOpen,
    )

    private fun isPlaying(usage: Int) = audio.activePlaybackConfigurations.any { it.audioAttributes.usage == usage }

    companion object {
        /**
         * Claude's voice mode keeps one sound open the whole time it runs. Over a car's hands-free that is a call
         * sound. Without hands-free it is a media sound that looks just like Spotify's, so then it takes a second one
         * to be music.
         */
        fun isMusicOn(mediaSounds: Int, callSound: Boolean, claudeOn: Boolean) =
            mediaSounds > if (claudeOn && !callSound) 1 else 0

        /** Media sound, except speech and chimes. */
        private val AudioPlaybackConfiguration.isMedia
            get() = audioAttributes.usage == AudioAttributes.USAGE_MEDIA &&
                audioAttributes.contentType != AudioAttributes.CONTENT_TYPE_SPEECH &&
                audioAttributes.contentType != AudioAttributes.CONTENT_TYPE_SONIFICATION

        private fun AudioPlaybackConfiguration.describe() =
            (if (isMedia) "media" else "usage ${audioAttributes.usage}") + " type ${audioAttributes.contentType}"
    }
}
