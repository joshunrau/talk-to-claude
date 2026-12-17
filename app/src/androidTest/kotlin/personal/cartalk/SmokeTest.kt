package personal.cartalk

import android.content.ComponentName
import android.content.pm.PackageManager
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app on a real Android: it opens, and its tile answers the way Android Auto asks. Needs neither Claude nor a car. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var browser: MediaBrowser? = null

    @After fun disconnect() {
        onMain { browser?.disconnect() }
    }

    @Test fun setupScreenOpens() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { assertNotNull(it.window.decorView) }
        }
    }

    @Test fun asksForNoPermissions() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertNull(info.requestedPermissions)
    }

    @Test fun tileOffersANewChatAndTheLastOne() {
        val tile = connect()
        assertEquals(listOf("claude"), tile.children(tile.root))
        assertEquals(listOf("new", "current"), tile.children("claude"))
    }

    @Test fun tileIsReadyForPlay() {
        val state = checkNotNull(MediaController(context, connect().sessionToken).playbackState)
        assertEquals(PlaybackState.STATE_PAUSED, state.state)
        assertTrue(state.actions and PlaybackState.ACTION_PLAY != 0L)
        assertTrue(state.actions and PlaybackState.ACTION_PLAY_FROM_MEDIA_ID != 0L)
    }

    private fun connect(): MediaBrowser {
        val connected = CompletableFuture<MediaBrowser>()
        onMain {
            val callback = object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    connected.complete(browser)
                }
            }
            browser = MediaBrowser(context, ComponentName(context, CarTileService::class.java), callback, null)
                .also { it.connect() }
        }
        return connected.get(10, TimeUnit.SECONDS)
    }

    private fun MediaBrowser.children(parent: String): List<String?> {
        val loaded = CompletableFuture<List<String?>>()
        val callback = object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(id: String, items: List<MediaBrowser.MediaItem>) {
                loaded.complete(items.map { it.mediaId })
            }
        }
        onMain { subscribe(parent, callback) }
        return loaded.get(10, TimeUnit.SECONDS)
    }

    private fun onMain(what: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(what)
}
