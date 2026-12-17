package personal.cartalk;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.List;

/** What is playing or recording, and the play/pause key. Records nothing and plays nothing itself. */
final class Sound {
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long lastKey = -100000;
    private long musicStartedAt = -100000;
    private boolean musicWasOn;
    private String lastPlaying = "";
    private Runnable onMusic;

    Sound(Context c) {
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        // Music can start and be cut off again faster than the regular checks, so Android reports it as it happens.
        audio.registerAudioPlaybackCallback(new AudioManager.AudioPlaybackCallback() {
            @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> now) {
                String playing = describe(now);
                if (!playing.equals(lastPlaying)) {
                    lastPlaying = playing;
                    Report.add("Playing: " + (playing.length() == 0 ? "nothing" : playing)
                            + "; microphone " + (microphoneOpen() ? "open" : "closed"));
                }
                boolean on = false;
                for (AudioPlaybackConfiguration p : now) on |= isMusic(p);
                if (on == musicWasOn) return;
                musicWasOn = on;
                if (!on) return;
                musicStartedAt = SystemClock.elapsedRealtime();
                if (onMusic != null && musicJustStarted()) onMusic.run();
            }
        }, main);
    }

    /** Called the moment a music app starts, unless this app pressed play. */
    void whenMusicStarts(Runnable r) { onMusic = r; }

    /** Media sound, except speech and chimes: Claude's own voice must never count as Spotify. */
    private static boolean isMusic(AudioPlaybackConfiguration p) {
        AudioAttributes a = p.getAudioAttributes();
        return a.getUsage() == AudioAttributes.USAGE_MEDIA
                && a.getContentType() != AudioAttributes.CONTENT_TYPE_SPEECH
                && a.getContentType() != AudioAttributes.CONTENT_TYPE_SONIFICATION;
    }

    private static String describe(List<AudioPlaybackConfiguration> list) {
        StringBuilder b = new StringBuilder();
        for (AudioPlaybackConfiguration p : list) {
            AudioAttributes a = p.getAudioAttributes();
            if (b.length() > 0) b.append(", ");
            b.append(isMusic(p) ? "music (type " + a.getContentType() + ")"
                    : "usage " + a.getUsage() + " type " + a.getContentType());
        }
        return b.toString();
    }

    /** A music app started playing within the last few seconds, not counting music this app turned on itself. */
    boolean musicJustStarted() {
        long now = SystemClock.elapsedRealtime();
        return now - musicStartedAt < 2500 && musicStartedAt - lastKey > 1500;
    }

    boolean musicPlaying() {
        if (!audio.isMusicActive()) return false;
        return playing(AudioAttributes.USAGE_MEDIA) || playing(AudioAttributes.USAGE_GAME);
    }

    boolean promptPlaying() { return playing(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE); }

    boolean anythingPlaying() { return !audio.getActivePlaybackConfigurations().isEmpty(); }

    private boolean playing(int usage) { return has(audio.getActivePlaybackConfigurations(), usage); }

    private static boolean has(List<AudioPlaybackConfiguration> list, int usage) {
        for (AudioPlaybackConfiguration p : list) {
            if (p.getAudioAttributes().getUsage() == usage) return true;
        }
        return false;
    }

    /**
     * Claude's voice mode holds a call-type sound open the whole time it runs, talking or not, whatever is on the
     * phone's screen. Seen in every report from the car.
     */
    boolean voiceAudio() { return playing(AudioAttributes.USAGE_VOICE_COMMUNICATION); }

    /** True while some app has the microphone open. Android doesn't say which app. */
    boolean microphoneOpen() { return !audio.getActiveRecordingConfigurations().isEmpty(); }

    boolean inPhoneCall() {
        int m = audio.getMode();
        return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_RINGTONE;
    }

    void pauseMusic() { key(KeyEvent.KEYCODE_MEDIA_PAUSE); }

    void playMusic() { key(KeyEvent.KEYCODE_MEDIA_PLAY); }

    /** Our own play/pause key can come back to our own car tile. The tile ignores keys this soon after. */
    boolean justSentKey() { return SystemClock.elapsedRealtime() - lastKey < 1200; }

    private void key(int code) {
        lastKey = SystemClock.elapsedRealtime();
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    /** Takes the audio for a moment. Claude answers that by pausing itself, which closes its microphone. */
    boolean interrupt() {
        final AudioFocusRequest r = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .build();
        boolean ok = audio.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        main.postDelayed(new Runnable() {
            @Override public void run() { audio.abandonAudioFocusRequest(r); }
        }, 500);
        return ok;
    }
}
