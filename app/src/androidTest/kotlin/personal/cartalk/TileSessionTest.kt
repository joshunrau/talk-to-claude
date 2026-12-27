package personal.cartalk

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import personal.cartalk.core.Project
import personal.cartalk.core.SimulatedPhone
import personal.cartalk.core.Talk

/** Send real Android media commands without launching Claude or recording audio. */
@RunWith(AndroidJUnit4::class)
class TileSessionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = MainScope()
    private val phone = SimulatedPhone(scope, SystemClock::elapsedRealtime)
    private lateinit var tile: TileSession
    private lateinit var controller: MediaController

    @Before fun connect() {
        instrumentation.runOnMainSync {
            phone.talk = Talk(phone, phone, phone, phone, scope, SystemClock::elapsedRealtime) {}
            phone.androidAutoGrabsFirst = false
            phone.openVoice()
            tile = TileSession(instrumentation.targetContext, phone.talk, phone)
            controller = MediaController(instrumentation.targetContext, tile.token)
        }
    }

    @After fun disconnect() {
        instrumentation.runOnMainSync {
            tile.release()
            scope.cancel()
        }
    }

    @Test fun keepTalkingPublishesCurrentAndHonorsImmediatePause() {
        controller.transportControls.playFromMediaId("current", null)
        awaitState(PlaybackState.STATE_PLAYING)
        assertEquals("current", controller.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))
        controller.transportControls.pause()
        awaitState(PlaybackState.STATE_PAUSED)
    }

    @Test fun stopWorksAsSoonAsTheSessionPlays() {
        controller.transportControls.playFromMediaId("current", null)
        awaitState(PlaybackState.STATE_PLAYING)
        controller.transportControls.stop()
        awaitState(PlaybackState.STATE_PAUSED)
    }

    @Test fun stopWorksWhileOpeningANewChat() {
        controller.transportControls.playFromMediaId("new", null)
        awaitState(PlaybackState.STATE_BUFFERING)
        assertEquals("new", controller.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))
        controller.transportControls.stop()
        awaitState(PlaybackState.STATE_PAUSED)
    }

    @Test fun theCarPauseButtonCancelsWhileOpening() {
        controller.transportControls.playFromMediaId("new", null)
        awaitState(PlaybackState.STATE_BUFFERING)
        controller.transportControls.pause()
        awaitState(PlaybackState.STATE_PAUSED)
    }

    @Test fun aPinnedProjectOpensThatProject() {
        val project = Project("0191a2b3-c4d5-6789-abcd-ef0123456789", "Boat plans")
        instrumentation.runOnMainSync { phone.pinned = listOf(project) }
        controller.transportControls.playFromMediaId("project:${project.id}", null)
        awaitState(PlaybackState.STATE_BUFFERING)
        assertEquals("project:${project.id}", controller.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))
        controller.transportControls.stop()
        awaitState(PlaybackState.STATE_PAUSED)
    }

    private fun awaitState(expected: Int) {
        val deadline = SystemClock.elapsedRealtime() + 2500
        while (controller.playbackState?.state != expected && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(25)
        }
        assertEquals(expected, controller.playbackState?.state)
    }
}
