package personal.cartalk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import personal.cartalk.core.Talk
import personal.cartalk.core.Talk.Phase

/**
 * The tile on the car's screen. Android Auto shows sideloaded apps on a real car only if they are media apps, so this
 * is one, with two items to choose from and a pause button that ends the conversation. It never plays any sound.
 */
class CarTileService : MediaBrowserService() {
    private val scope = MainScope()
    private val talk by lazy { app.talk }
    private lateinit var session: MediaSession
    private var connectedAt = 0L
    private var ignoredOnePlay = false

    override fun onCreate() {
        super.onCreate()
        connectedAt = SystemClock.elapsedRealtime()
        session = MediaSession(this, "TalkToClaude")
        session.setCallback(Buttons())
        sessionToken = session.sessionToken
        show(talk.state.value)
        session.isActive = true
        scope.launch { talk.state.collect(::show) }
    }

    override fun onDestroy() {
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    override fun onGetRoot(who: String, uid: Int, hints: Bundle?): BrowserRoot? {
        val allowed = who in CALLERS || who == packageName || uid == Process.SYSTEM_UID
        // "Recent" asks for something to resume after a restart. There is nothing.
        if (!allowed || hints?.getBoolean(BrowserRoot.EXTRA_RECENT) == true) return null
        Report.add("Car screen connected: $who")
        val style = Bundle()
        style.putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
        style.putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2) // big tiles
        style.putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
        return BrowserRoot(ROOT, style)
    }

    override fun onLoadChildren(parent: String, result: Result<List<MediaItem>>) {
        result.sendResult(
            when (parent) {
                ROOT -> listOf(item(TAB, "Claude", null, R.drawable.ic_talk, MediaItem.FLAG_BROWSABLE))
                TAB -> listOf(
                    item(NEW_CHAT, "Talk to Claude", "New chat", R.drawable.art_talk, MediaItem.FLAG_PLAYABLE),
                    item(CURRENT_CHAT, "Keep talking", "Last open chat", R.drawable.art_continue, MediaItem.FLAG_PLAYABLE),
                )
                else -> emptyList()
            },
        )
    }

    private fun item(id: String, title: String, subtitle: String?, icon: Int, flag: Int): MediaItem {
        val description = MediaDescription.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconBitmap(picture(icon, 256))
        return MediaItem(description.build(), flag)
    }

    private fun show(state: Talk.State) {
        val (title, subtitle, playback) = when (state.phase) {
            Phase.STARTING -> Triple("Opening Claude", "One moment", PlaybackState.STATE_BUFFERING)
            Phase.TALKING -> Triple("Talking to Claude", "Press pause to stop", PlaybackState.STATE_PLAYING)
            Phase.PROBLEM -> Triple(TITLE, state.detail, PlaybackState.STATE_ERROR)
            Phase.IDLE, Phase.STOPPING ->
                Triple(TITLE, state.detail.ifEmpty { "Press play to start" }, PlaybackState.STATE_PAUSED)
        }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, NEW_CHAT)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, -1)
                .build(),
        )
        val playbackState = PlaybackState.Builder()
            .setActions(ACTIONS)
            .setState(playback, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
        if (playback == PlaybackState.STATE_ERROR) playbackState.setErrorMessage(subtitle)
        session.setPlaybackState(playbackState.build())
    }

    private val art by lazy { picture(R.drawable.art_talk, 320) }

    private inner class Buttons : MediaSession.Callback() {
        override fun onPlayFromMediaId(id: String, extras: Bundle?) {
            Report.add("Car: chose $id")
            talk.start(fresh = id != CURRENT_CHAT)
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            Report.add("Car: asked for by voice")
            talk.start(fresh = true)
        }

        override fun onPlay() {
            when {
                !ignoredOnePlay && SystemClock.elapsedRealtime() - connectedAt < IGNORE_PLAY_FOR -> {
                    ignoredOnePlay = true
                    Report.add("Car: ignored play just after connecting")
                }
                talk.state.value.phase == Phase.TALKING -> {
                    Report.add("Car: play during the conversation, resuming Claude")
                    talk.resumeNow()
                }
                !talk.plainPlayAllowed -> Report.add("Car: ignored play from ${who()}")
                else -> {
                    Report.add("Car: play from ${who()}")
                    talk.start(fresh = true)
                }
            }
        }

        override fun onPause() = end("pause")

        override fun onStop() = end("stop")

        private fun end(what: String) {
            if (!talk.busy) return
            if (SystemClock.elapsedRealtime() - talk.startedAt < IGNORE_PAUSE_FOR) {
                Report.add("Car: ignored $what right after starting")
                return
            }
            Report.add("Car: $what from ${who()}")
            talk.stop()
        }

        /** Which app sent the command, to tell the car apart from the phone's own media controls. */
        private fun who() = try {
            session.currentControllerInfo.packageName
        } catch (_: RuntimeException) {
            "unknown"
        }
    }

    private companion object {
        const val ROOT = "root"
        const val TAB = "claude"
        const val NEW_CHAT = "new"
        const val CURRENT_CHAT = "current"
        const val TITLE = "Talk to Claude"
        val CALLERS = setOf(
            AndroidPhone.ANDROID_AUTO,
            "com.google.android.googlequicksearchbox",
            "com.google.android.mediasimulator",
        )

        /** Android Auto can press play by itself when a drive starts. That must never start Claude. */
        const val IGNORE_PLAY_FOR = 3000

        /** Android Auto may also send pause while it switches over to Claude's audio. */
        const val IGNORE_PAUSE_FOR = 4000

        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH

        fun Context.picture(id: Int, size: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val drawable = checkNotNull(getDrawable(id))
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(bitmap))
            return bitmap
        }
    }
}
