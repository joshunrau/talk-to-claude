package personal.cartalk;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;
import personal.cartalk.core.ClaudeScreen;
import personal.cartalk.core.ResumePolicy;
import personal.cartalk.core.Tile;
import personal.cartalk.core.UiNode;

/** Runs one conversation: opens Claude, starts voice mode, presses "Tap to resume", and stops. Main thread only. */
final class Talk {
    enum Phase { IDLE, STARTING, TALKING, STOPPING, PROBLEM }

    interface Listener { void onTalkChanged(); }

    private static final long TICK = 350;
    /** After this long without a voice button, try the assistant route once. */
    private static final long TRY_ASSISTANT_AFTER = 8000;
    private static final long GIVE_UP_AFTER = 16000;
    /** Claude may still show the previous chat for a moment. Don't press the voice button in that one. */
    private static final long LET_CHAT_LOAD = 1800;
    /** If voice mode closes this soon after it was started, the chat reloaded under it. Start it again. */
    private static final long EARLY = 5500;
    /** Nothing listening, playing or paused for this long: the conversation is over. */
    private static final long QUIET_END = 25000;
    private static final long MAX_LENGTH = 2 * 60 * 60 * 1000L;

    private static Talk self;

    static Talk get(Context c) {
        if (self == null) self = new Talk(c.getApplicationContext());
        return self;
    }

    final Context context;
    final Sound sound;
    final Car car;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final ResumePolicy policy = new ResumePolicy();

    private Phase phase = Phase.IDLE;
    private String detail = "";
    private long startedAt;
    private long pressedVoiceAt;
    private int voicePresses;
    private boolean triedAssistant;
    private boolean opened;
    private long openedAt;
    private long voiceGoneSince;
    private long lastActive;
    private boolean pausedMusic;
    private boolean ticking;
    private boolean micBefore;
    private boolean audioBefore;
    private boolean newChat;
    private boolean heardVoice;
    private boolean restarted;
    private boolean describedVoice;
    private boolean wasOnScreen;
    /** The driver ended it. Don't bring Claude back until voice mode is opened again. */
    private boolean stopped;
    private boolean startedInCar;
    private long talkingSince;
    private boolean musicWanted;
    private boolean pressedStop;
    private long noPlainPlayUntil;
    /** Goes up with every start and stop, so leftover timers from an earlier one do nothing. */
    private int round;
    private boolean microphoneClosedSinceStop;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ticking = false;
            step();
        }
    };

    private Talk(Context c) {
        context = c;
        sound = new Sound(c);
        car = new Car(c);
        prefs = c.getSharedPreferences("options", Context.MODE_PRIVATE);
        sound.whenMusicStarts(new Runnable() {
            @Override public void run() { musicStarted(); }
        });
    }

    Phase phase() { return phase; }
    String detail() { return detail; }
    boolean busy() { return phase == Phase.STARTING || phase == Phase.TALKING; }
    long startedAt() { return startedAt; }

    Tile.Look look() { return Tile.look(phase.ordinal()); }

    /**
     * The car may send "play" by itself just after audio changes hands. That must not bring Claude straight back.
     */
    boolean plainPlayAllowed() {
        return !busy() && phase != Phase.STOPPING && SystemClock.elapsedRealtime() >= noPlainPlayUntil;
    }

    void listen(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    void unlisten(Listener l) { listeners.remove(l); }

    boolean autoResume() { return prefs.getBoolean("autoResume", true); }
    void setAutoResume(boolean on) { prefs.edit().putBoolean("autoResume", on).apply(); }
    boolean resumeMusic() { return prefs.getBoolean("resumeMusic", true); }
    void setResumeMusic(boolean on) { prefs.edit().putBoolean("resumeMusic", on).apply(); }

    boolean claudeInstalled() {
        try {
            context.getPackageManager().getPackageInfo(HelperService.CLAUDE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    boolean claudeIsAssistant() {
        try {
            String s = Settings.Secure.getString(context.getContentResolver(), "assistant");
            ComponentName c = s == null ? null : ComponentName.unflattenFromString(s);
            return c != null && HelperService.CLAUDE.equals(c.getPackageName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Claude's voice mode is running, going by sound and microphone rather than by what its screen shows. */
    private boolean voiceAlive() {
        boolean audio = sound.voiceAudio();
        boolean mic = sound.microphoneOpen();
        // Something else had these open when we started. Once it lets go, they tell us about Claude.
        if (!audio) audioBefore = false;
        if (!mic) micBefore = false;
        return (audio && !audioBefore) || (mic && !micBefore);
    }

    // ---- start ----

    void start(boolean fresh) {
        if (busy()) return;
        Report.add("Start, " + (fresh ? "new chat" : "current chat"));
        if (!claudeInstalled()) { problem("The Claude app isn't installed"); return; }
        if (HelperService.instance == null) { problem("When parked, turn on the helper in Talk to Claude"); return; }
        KeyguardManager k = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        if (k.isDeviceLocked()) { problem("When parked, unlock your phone, then try again"); return; }

        round++;
        startedAt = lastActive = SystemClock.elapsedRealtime();
        pressedVoiceAt = voiceGoneSince = 0;
        voicePresses = 0;
        triedAssistant = opened = describedVoice = stopped = false;
        wasOnScreen = true;
        startedInCar = car.connectedNow();
        newChat = fresh;
        heardVoice = restarted = false;
        micBefore = sound.microphoneOpen();
        audioBefore = sound.voiceAudio();
        pausedMusic = sound.musicPlaying();
        if (pausedMusic) {
            Report.add("Pausing music");
            sound.pauseMusic();
        }
        policy.reset(startedAt);
        set(Phase.STARTING, "Opening Claude");
        HelperService.instance.keepAwake(true);
        open(fresh ? HandOffActivity.NEW_CHAT : HandOffActivity.CURRENT_CHAT);
        schedule(TICK);
    }

    private void open(String how) {
        try {
            HelperService.instance.startActivity(new Intent(context, HandOffActivity.class)
                    .setAction(how).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) {
            problem("Android wouldn't open Claude");
            Report.add("Open failed: " + e);
        }
    }

    /** HandOffActivity reports whether it got as far as opening Claude. */
    void handedOff(boolean ok, String why) {
        Report.add("Hand-off: " + why);
        if (phase != Phase.STARTING) return;
        if (ok) {
            opened = true;
            openedAt = SystemClock.elapsedRealtime();
        }
        else problem(why);
    }

    /** Play was pressed on the tile during a conversation: get a paused Claude going again. */
    void resumeNow() {
        if (phase != Phase.TALKING || HelperService.instance == null) return;
        policy.reset(SystemClock.elapsedRealtime());
        if (HelperService.instance.claudeScreen().isEmpty()) open(HandOffActivity.CURRENT_CHAT);
        schedule(100);
    }

    // ---- stop ----

    void stop(boolean bringMusicBack) {
        if (!busy()) return;
        Report.add("Stop");
        close("Stopping Claude", bringMusicBack && pausedMusic && resumeMusic() ? 2 : 0);
    }

    /** Music came on. During a conversation that means you're done with Claude, wherever Claude is on the phone. */
    private void musicStarted() {
        long now = SystemClock.elapsedRealtime();
        if (sound.inPhoneCall()) return;
        if (phase == Phase.STARTING) {
            Report.add("Music came on while Claude was opening, pausing it");
            pausedMusic = true;
            sound.pauseMusic();
        } else if (phase == Phase.TALKING && now - talkingSince > 1500) {
            Report.add("You started music, closing Claude's voice mode");
            close("Back to your music", 3);
        } else if (phase == Phase.STOPPING && !pressedStop) {
            // The car may pause this tile first and start the music second.
            Report.add("Music came on while closing Claude, keeping it on");
            musicWanted = true;
        }
    }

    /** Where an attempt to close voice mode has got to. */
    private static final class Closing {
        long since;
        int musicPresses;
        int stopPresses;
        int quiet;
        boolean broughtForward;
        long askedAt;
        boolean newChat;
    }

    /**
     * Leaves Claude's voice mode, then lets the music play. A voice mode that is only paused, or that sits behind
     * another app, keeps hold of the audio and cuts the music off again. This goes by whether Claude is still heard,
     * because what the screen shows can lag behind.
     */
    private void close(String why, int musicPresses) {
        markStopped();
        musicWanted = pressedStop = false;
        round++;
        Closing c = new Closing();
        c.since = SystemClock.elapsedRealtime();
        c.musicPresses = musicPresses;
        c.askedAt = c.since;
        set(Phase.STOPPING, why);
        closeStep(round, c);
    }

    private void closeStep(final int r, final Closing c) {
        if (r != round || phase != Phase.STOPPING) return;
        long now = SystemClock.elapsedRealtime();
        HelperService h = HelperService.instance;
        ClaudeScreen s = h == null ? null : h.claudeScreen();
        boolean visible = s != null && !s.isEmpty();
        boolean controls = visible && s.voiceOpen();
        boolean alive = voiceAlive();
        long next = 300;

        if (!alive && (heardVoice || !controls)) {
            if (++c.quiet >= 2) { closed(r, true, c.musicPresses); return; }
        } else {
            c.quiet = 0;
            if (h == null || now - c.since > 11000) {
                Report.add("Couldn't close voice mode" + (visible ? ". Buttons:\n" + s.describeButtons() : ""));
                Report.add("Taking the audio instead: " + sound.interrupt());
                closed(r, false, c.musicPresses);
                return;
            }
            if (controls && c.stopPresses < 4) {
                UiNode end = s.endButton();
                if (end != null) {
                    boolean ok = h.press(end);
                    Report.add("Pressed Claude's stop button" + (ok ? "" : ", but it was already gone"));
                } else {
                    Report.add("No stop button recognised, going back. Buttons:\n" + s.describeButtons());
                    h.back();
                }
                c.stopPresses++;
                pressedStop = true;
                next = 600;
            } else if (!visible && !c.broughtForward) {
                Report.add("Claude isn't on the phone's screen, bringing it up to close it");
                c.broughtForward = true;
                c.askedAt = now;
                open(HandOffActivity.CURRENT_CHAT);
            } else if (!controls && !c.newChat && now - c.askedAt > 4000) {
                Report.add("Claude's controls don't show up, opening a new chat to end the old one");
                c.newChat = true;
                pressedStop = true;
                open(HandOffActivity.NEW_CHAT);
                next = 1000;
            }
        }
        main.postDelayed(new Runnable() {
            @Override public void run() { closeStep(r, c); }
        }, next);
    }

    private void closed(int r, boolean ok, int musicPresses) {
        Report.add(ok ? "Voice mode is closed" : "Voice mode may still be open");
        noPlainPlayUntil = SystemClock.elapsedRealtime() + 2500;
        if (HelperService.instance != null) HelperService.instance.keepAwake(false);
        set(Phase.IDLE, ok ? "" : "Claude may still be listening");
        int presses = musicWanted ? 3 : musicPresses;
        if (presses > 0) keepMusicOn(r, presses, -1, 1200);
    }

    /**
     * Presses play only while the music is off, and leaves it alone once it has played for three seconds. After the
     * first press it waits longer: the phone sometimes cuts music once more about two seconds after Claude closes, and
     * it can come back by itself.
     */
    private void keepMusicOn(final int r, final int presses, final long onSince, final long offFor) {
        if (r != round || busy() || sound.inPhoneCall() || (startedInCar && !car.connectedNow())) return;
        long now = SystemClock.elapsedRealtime();
        int left = presses;
        long on = onSince;
        long off = offFor;
        if (sound.musicPlaying()) {
            off = 0;
            if (on < 0) on = now;
            if (now - on >= 3000) { Report.add("Music is playing"); return; }
        } else {
            on = -1;
            off += 400;
            if (off >= 2000) {
                if (left == 0) { Report.add("Music didn't stay on"); return; }
                Report.add("Music is off, pressing play");
                sound.playMusic();
                left--;
                off = 0;
            }
        }
        final int l = left;
        final long o = on;
        final long f = off;
        main.postDelayed(new Runnable() {
            @Override public void run() { keepMusicOn(r, l, o, f); }
        }, 400);
    }

    // ---- watch ----

    void helperChanged() {
        if (HelperService.instance == null && busy()) problem("The helper was turned off");
        changed();
    }

    /** Claude's screen changed. Outside a conversation this matters only in the car. */
    void claudeChanged() {
        if (busy()) schedule(120);
        else if (phase != Phase.STOPPING && autoResume() && car.connected()) schedule(250);
    }

    private void schedule(long delay) {
        if (ticking) return;
        ticking = true;
        main.postDelayed(tick, delay);
    }

    private void step() {
        HelperService h = HelperService.instance;
        if (h == null || phase == Phase.STOPPING) return;
        long now = SystemClock.elapsedRealtime();
        ClaudeScreen s = h.claudeScreen();
        UiNode banner = s.banner();

        if (phase == Phase.STARTING) {
            stepStarting(h, s, banner, now);
        } else {
            if (!busy() && !followsPowerButton(banner, now)) return;
            stepResume(h, banner, now);
            if (phase == Phase.TALKING) stepTalking(s, banner, now);
        }
        if (busy() || (banner != null && autoResume() && phase != Phase.STOPPING)) schedule(TICK);
    }

    /**
     * Claude can also be opened with the power button, without this app. In the car its banner is handled the same
     * way, unless the driver just ended the conversation.
     */
    private boolean followsPowerButton(UiNode banner, long now) {
        boolean mic = sound.microphoneOpen();
        if (stopped) {
            if (!mic) microphoneClosedSinceStop = true;
            else if (microphoneClosedSinceStop && banner == null) stopped = false;
            if (stopped) return false;
        }
        if (banner == null && !mic) policy.reset(now);
        return true;
    }

    private void markStopped() {
        stopped = true;
        microphoneClosedSinceStop = false;
    }

    private void stepStarting(HelperService h, ClaudeScreen s, UiNode banner, long now) {
        boolean alive = voiceAlive();
        // For a new chat, voice mode left over from the previous one doesn't count.
        boolean pressed = voicePresses > 0 || triedAssistant || !newChat;
        if (opened && pressed && (alive || s.voiceOpen())) {
            Report.add(banner != null ? "Voice mode is open, paused" : "Voice mode is open, microphone "
                    + (sound.microphoneOpen() ? "open" : "closed"));
            talking(now);
            heardVoice = alive;
            return;
        }
        if (opened && now - openedAt > LET_CHAT_LOAD && voicePresses < 3 && now - pressedVoiceAt > 3500 && !s.voiceOpen()) {
            UiNode v = s.voiceButton();
            if (v != null) {
                // If it's refused, the button is already gone. Look again on the next round, never tap blindly.
                if (h.press(v)) {
                    voicePresses++;
                    pressedVoiceAt = now;
                    Report.add("Pressed Claude's voice button");
                }
                return;
            }
        }
        long age = now - startedAt;
        if (!triedAssistant && voicePresses == 0 && age > TRY_ASSISTANT_AFTER && claudeIsAssistant()) {
            triedAssistant = true;
            Report.add("No voice button found, trying the assistant. Buttons:\n" + s.describeButtons());
            open(HandOffActivity.ASSISTANT);
            return;
        }
        if (age > GIVE_UP_AFTER) {
            Report.add("Gave up starting. Buttons:\n" + s.describeButtons());
            // Claude pressed but no microphone seen: it may well be talking. Follow it instead of failing.
            if (voicePresses > 0) {
                talking(now);
            } else {
                problem("Claude opened, but voice mode didn't start");
            }
        }
    }

    private void talking(long now) {
        policy.reset(now);
        lastActive = talkingSince = now;
        set(Phase.TALKING, "");
    }

    private void stepResume(HelperService h, UiNode banner, long now) {
        if (!autoResume()) return;
        ResumePolicy.Action a = policy.next(now, banner != null, sound.musicPlaying(), sound.musicJustStarted(),
                sound.promptPlaying(), sound.inPhoneCall());
        switch (a) {
            case PAUSE_MUSIC:
                Report.add("Claude is paused by music, pausing the music");
                pausedMusic = true;
                sound.pauseMusic();
                break;
            case TAP:
                UiNode b = ClaudeScreen.bannerButton(banner);
                boolean ok = b != null ? h.press(b) : h.touch(banner);
                Report.add("Pressed \"Tap to resume\" (" + (b != null ? "button" : "touch") + "): " + ok);
                break;
            case LET_MUSIC_WIN:
                if (phase == Phase.TALKING) close("Back to your music", 3);
                break;
            case GIVE_UP:
                Report.add("Claude keeps getting paused, giving up");
                if (phase == Phase.TALKING) ended("Something else keeps taking the audio");
                break;
            default:
                break;
        }
    }

    private void stepTalking(ClaudeScreen s, UiNode banner, long now) {
        boolean onScreen = !s.isEmpty();
        if (onScreen != wasOnScreen) {
            wasOnScreen = onScreen;
            Report.add(onScreen ? "Claude is on the phone's screen" : "Claude left the phone's screen (screen "
                    + (((PowerManager) context.getSystemService(Context.POWER_SERVICE)).isInteractive() ? "on" : "off")
                    + ")");
        }
        boolean alive = voiceAlive();
        heardVoice |= alive;
        boolean open = alive || banner != null || s.voiceOpen();
        // Never heard it at all: fall back to what the screen says.
        boolean gone = !open && (heardVoice || (voicePresses > 0 && onScreen && s.voiceButton() != null));
        if (open) lastActive = now;
        if (!gone) voiceGoneSince = 0;
        else if (voiceGoneSince == 0) voiceGoneSince = now;
        else if (now - voiceGoneSince > 1200 && newChat && !restarted && now - pressedVoiceAt < EARLY) {
            // Once only. Closing it again means you closed it.
            Report.add("Voice mode closed right after starting, starting it again");
            restarted = true;
            heardVoice = false;
            voiceGoneSince = 0;
            set(Phase.STARTING, "Opening Claude");
            return;
        } else if (now - voiceGoneSince > 2500) {
            ended("");
            return;
        }
        if (banner == null && !describedVoice && now - startedAt > 6000 && !s.isEmpty()) {
            describedVoice = true;
            Report.add("Voice mode buttons:\n" + s.describeButtons());
        }
        if (now - lastActive > QUIET_END) ended("");
        else if (now - startedAt > MAX_LENGTH) stop(false);
    }

    private void ended(String why) {
        Report.add("Conversation over");
        markStopped();
        if (HelperService.instance != null) HelperService.instance.keepAwake(false);
        set(Phase.IDLE, why);
    }

    private void problem(String what) {
        Report.add("Problem: " + what);
        if (HelperService.instance != null) HelperService.instance.keepAwake(false);
        set(Phase.PROBLEM, what);
    }

    private void set(Phase p, String d) {
        phase = p;
        detail = d;
        changed();
    }

    private void changed() {
        for (Listener l : new ArrayList<Listener>(listeners)) l.onTalkChanged();
    }
}
