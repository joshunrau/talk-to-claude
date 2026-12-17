package personal.cartalk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The app on a real Android: it opens, and its tile answers the way Android Auto asks. Needs neither Claude nor a car. */
@RunWith(AndroidJUnit4.class)
public class SmokeTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private MediaBrowser browser;

    @After public void disconnect() {
        if (browser != null) onMain(() -> browser.disconnect());
    }

    @Test public void setupScreenOpens() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            s.onActivity(a -> assertNotNull(a.getWindow().getDecorView()));
        }
    }

    @Test public void asksForNoPermissions() throws PackageManager.NameNotFoundException {
        assertNull(context.getPackageManager()
                .getPackageInfo(context.getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions);
    }

    @Test public void tileOffersANewChatAndTheLastOne() throws InterruptedException {
        connect();
        List<String> tabs = children(browser.getRoot());
        assertEquals(List.of("claude"), tabs);
        assertEquals(List.of("new", "current"), children(tabs.get(0)));
    }

    @Test public void tileIsReadyForPlay() throws InterruptedException {
        connect();
        PlaybackState state = new MediaController(context, browser.getSessionToken()).getPlaybackState();
        assertNotNull(state);
        assertEquals(PlaybackState.STATE_PAUSED, state.getState());
        assertTrue((state.getActions() & PlaybackState.ACTION_PLAY) != 0);
        assertTrue((state.getActions() & PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0);
    }

    private void connect() throws InterruptedException {
        CountDownLatch connected = new CountDownLatch(1);
        onMain(() -> {
            browser = new MediaBrowser(context, new ComponentName(context, CarTileService.class),
                    new MediaBrowser.ConnectionCallback() {
                        @Override public void onConnected() { connected.countDown(); }
                    }, null);
            browser.connect();
        });
        assertTrue("the tile didn't answer", connected.await(10, TimeUnit.SECONDS));
    }

    private List<String> children(String parent) throws InterruptedException {
        CountDownLatch loaded = new CountDownLatch(1);
        AtomicReference<List<String>> ids = new AtomicReference<>();
        onMain(() -> browser.subscribe(parent, new MediaBrowser.SubscriptionCallback() {
            @Override public void onChildrenLoaded(String id, List<MediaBrowser.MediaItem> items) {
                List<String> found = new ArrayList<>();
                for (MediaBrowser.MediaItem i : items) found.add(i.getMediaId());
                ids.set(found);
                loaded.countDown();
            }
        }));
        assertTrue("no items for " + parent, loaded.await(10, TimeUnit.SECONDS));
        return ids.get();
    }

    private static void onMain(Runnable r) { InstrumentationRegistry.getInstrumentation().runOnMainSync(r); }
}
