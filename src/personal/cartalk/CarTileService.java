package personal.cartalk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.media.MediaBrowserService;
import java.util.ArrayList;
import java.util.List;
import personal.cartalk.core.Tile;

/**
 * The tile on the car's screen. Android Auto shows sideloaded apps on a real car only if they are media apps, so this
 * is one, with two items to choose from and a pause button that ends the conversation. It never plays any sound.
 */
public final class CarTileService extends MediaBrowserService implements Talk.Listener {
    private static final String ROOT = "root";
    private static final String TAB = "claude";
    private static final String NEW_CHAT = "new";
    private static final String CURRENT_CHAT = "current";
    private static final String GEARHEAD = "com.google.android.projection.gearhead";
    /** Android Auto can press play by itself when a drive starts. That must never start Claude. */
    private static final long IGNORE_PLAY_FOR = 3000;
    /** Android Auto may also send pause while it switches over to Claude's audio. */
    private static final long IGNORE_PAUSE_FOR = 4000;

    private MediaSession session;
    private Talk talk;
    private long connectedAt;
    private boolean ignoredOnePlay;

    @Override public void onCreate() {
        super.onCreate();
        talk = Talk.get(this);
        connectedAt = SystemClock.elapsedRealtime();
        session = new MediaSession(this, "TalkToClaude");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new Buttons());
        setSessionToken(session.getSessionToken());
        talk.listen(this);
        onTalkChanged();
        session.setActive(true);
    }

    @Override public void onDestroy() {
        talk.unlisten(this);
        session.release();
        super.onDestroy();
    }

    @Override public BrowserRoot onGetRoot(String who, int uid, Bundle hints) {
        boolean allowed = GEARHEAD.equals(who) || getPackageName().equals(who) || uid == android.os.Process.SYSTEM_UID
                || "com.google.android.googlequicksearchbox".equals(who)
                || "com.google.android.mediasimulator".equals(who);
        // "Recent" asks for something to resume after a restart. There is nothing.
        if (!allowed || (hints != null && hints.getBoolean(BrowserRoot.EXTRA_RECENT))) return null;
        Report.add("Car screen connected: " + who);
        Bundle style = new Bundle();
        style.putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true);
        style.putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2); // big tiles
        style.putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1);
        return new BrowserRoot(ROOT, style);
    }

    @Override public void onLoadChildren(String parent, Result<List<MediaBrowser.MediaItem>> result) {
        List<MediaBrowser.MediaItem> items = new ArrayList<MediaBrowser.MediaItem>();
        if (ROOT.equals(parent)) {
            items.add(item(TAB, "Claude", null, R.drawable.ic_talk, MediaBrowser.MediaItem.FLAG_BROWSABLE));
        } else if (TAB.equals(parent)) {
            items.add(item(NEW_CHAT, "Talk to Claude", "New chat", R.drawable.art_talk,
                    MediaBrowser.MediaItem.FLAG_PLAYABLE));
            items.add(item(CURRENT_CHAT, "Keep talking", "Last open chat", R.drawable.art_continue,
                    MediaBrowser.MediaItem.FLAG_PLAYABLE));
        }
        result.sendResult(items);
    }

    private MediaBrowser.MediaItem item(String id, String title, String sub, int icon, int flag) {
        return new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title)
                .setSubtitle(sub).setIconBitmap(picture(this, icon, 256)).build(), flag);
    }

    static Bitmap picture(Context c, int id, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Drawable d = c.getDrawable(id);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(b));
        return b;
    }

    @Override public void onTalkChanged() {
        Tile.Look look = talk.look();
        String title = "Talk to Claude";
        String sub = talk.detail();
        int state = PlaybackState.STATE_PAUSED;
        switch (look) {
            case LOADING:
                state = PlaybackState.STATE_BUFFERING;
                title = "Opening Claude";
                sub = "One moment";
                break;
            case TALKING:
                state = PlaybackState.STATE_PLAYING;
                title = "Talking to Claude";
                sub = "Press pause to stop";
                break;
            case ERROR:
                state = PlaybackState.STATE_ERROR;
                break;
            default:
                if (sub.length() == 0) sub = "Press play to start";
                break;
        }
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, NEW_CHAT)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, sub)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, sub)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, picture(this, R.drawable.art_talk, 320))
                .putLong(MediaMetadata.METADATA_KEY_DURATION, -1)
                .build());
        PlaybackState.Builder p = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
                        | PlaybackState.ACTION_PLAY_FROM_SEARCH)
                .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f);
        if (state == PlaybackState.STATE_ERROR) p.setErrorMessage(sub);
        session.setPlaybackState(p.build());
    }

    private final class Buttons extends MediaSession.Callback {
        @Override public void onPlayFromMediaId(String id, Bundle extras) {
            Report.add("Car: chose " + id);
            talk.start(!CURRENT_CHAT.equals(id));
        }

        @Override public void onPlayFromSearch(String query, Bundle extras) {
            Report.add("Car: asked for by voice");
            talk.start(true);
        }

        @Override public void onPlay() {
            if (talk.sound.justSentKey()) return;
            if (!ignoredOnePlay && SystemClock.elapsedRealtime() - connectedAt < IGNORE_PLAY_FOR) {
                ignoredOnePlay = true;
                Report.add("Car: ignored play just after connecting");
                return;
            }
            if (talk.phase() == Talk.Phase.TALKING) {
                Report.add("Car: play during the conversation, resuming Claude");
                talk.resumeNow();
                return;
            }
            if (!talk.plainPlayAllowed()) {
                Report.add("Car: ignored play from " + who());
                return;
            }
            Report.add("Car: play from " + who());
            talk.start(true);
        }

        @Override public void onPause() { end("pause"); }

        @Override public void onStop() { end("stop"); }

        /** Which app sent the command, to tell the car apart from the phone's own media controls. */
        private String who() {
            try {
                return session.getCurrentControllerInfo().getPackageName();
            } catch (RuntimeException e) {
                return "unknown";
            }
        }

        private void end(String what) {
            if (talk.sound.justSentKey()) return;
            if (!talk.busy()) return;
            if (SystemClock.elapsedRealtime() - talk.startedAt() < IGNORE_PAUSE_FOR) {
                Report.add("Car: ignored " + what + " right after starting");
                return;
            }
            Report.add("Car: " + what + " from " + who());
            talk.stop(true);
        }
    }
}
