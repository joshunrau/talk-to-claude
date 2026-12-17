package personal.cartalk;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;

/** What is playing or recording. Records nothing and plays nothing itself. */
final class Sound {
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long musicStartedAt = -100000;
    private boolean musicWasOn;
    private boolean claudeOn;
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
                boolean on = musicIn(now);
                if (on == musicWasOn) return;
                musicWasOn = on;
                if (!on) return;
                musicStartedAt = SystemClock.elapsedRealtime();
                if (onMusic != null) onMusic.run();
            }
        }, main);
    }

    /** Called the moment a music app starts. */
    void whenMusicStarts(Runnable r) { onMusic = r; }

    /** Whether a conversation is running, so Claude's own sound isn't taken for music. */
    void claudeIsOn(boolean on) {
        claudeOn = on;
        musicWasOn = musicIn(audio.getActivePlaybackConfigurations());
    }

    private boolean musicIn(List<AudioPlaybackConfiguration> list) {
        int media = 0;
        for (AudioPlaybackConfiguration p : list) if (isMusic(p)) media++;
        return isMusicOn(media, has(list, AudioAttributes.USAGE_VOICE_COMMUNICATION), claudeOn || microphoneOpen());
    }

    /**
     * Claude's voice mode keeps one sound open the whole time it runs. Over a car's hands-free that is a call sound.
     * Without hands-free it is a media sound that looks just like Spotify's, so then it takes a second one to be music.
     */
    static boolean isMusicOn(int mediaSounds, boolean callSound, boolean claudeOn) {
        return mediaSounds > (claudeOn && !callSound ? 1 : 0);
    }

    /** Media sound, except speech and chimes. */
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

    /** A music app started playing within the last few seconds. */
    boolean musicJustStarted() { return SystemClock.elapsedRealtime() - musicStartedAt < 2500; }

    boolean musicPlaying() { return audio.isMusicActive() && musicIn(audio.getActivePlaybackConfigurations()); }

    boolean promptPlaying() { return playing(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE); }

    private boolean playing(int usage) { return has(audio.getActivePlaybackConfigurations(), usage); }

    private static boolean has(List<AudioPlaybackConfiguration> list, int usage) {
        for (AudioPlaybackConfiguration p : list) {
            if (p.getAudioAttributes().getUsage() == usage) return true;
        }
        return false;
    }

    /**
     * Over a car's hands-free, Claude's voice mode holds a call-type sound open the whole time it runs, talking or
     * not, whatever is on the phone's screen. Seen in every report from the car.
     */
    boolean voiceAudio() { return playing(AudioAttributes.USAGE_VOICE_COMMUNICATION); }

    /** True while some app has the microphone open. Android doesn't say which app. */
    boolean microphoneOpen() { return !audio.getActiveRecordingConfigurations().isEmpty(); }

    boolean inPhoneCall() {
        int m = audio.getMode();
        return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_RINGTONE;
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
