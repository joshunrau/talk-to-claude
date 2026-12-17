package personal.cartalk;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Invisible. Wakes the phone's screen, opens Claude and closes itself. Never asks for or bypasses a PIN. */
public final class HandOffActivity extends Activity {
    static final String NEW_CHAT = "new";
    static final String CURRENT_CHAT = "current";
    static final String ASSISTANT = "assistant";

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean done;
    private int tries;

    private final Runnable timeout = new Runnable() {
        @Override public void run() { finishWith(false, "When parked, unlock your phone, then try again"); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        main.postDelayed(timeout, 5000);
    }

    @Override protected void onResume() {
        super.onResume();
        main.post(new Runnable() { @Override public void run() { unlockThenGo(); } });
    }

    private void unlockThenGo() {
        if (done) return;
        KeyguardManager k = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (!k.isKeyguardLocked()) { go(); return; }
        if (k.isDeviceLocked()) { finishWith(false, "When parked, unlock your phone, then try again"); return; }
        // Extend Unlock is keeping the phone unlocked, so the lock screen just needs to slide away.
        k.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { go(); }
            @Override public void onDismissError() { finishWith(false, "When parked, unlock your phone, then try again"); }
            @Override public void onDismissCancelled() { finishWith(false, "When parked, unlock your phone, then try again"); }
        });
    }

    private void go() {
        if (done) return;
        String how = getIntent().getAction();
        try {
            if (ASSISTANT.equals(how)) {
                Bundle args = new Bundle();
                args.putInt("invocation_type", 6); // the value Android sends for a held power button
                args.putLong("android.intent.extra.TIME", SystemClock.uptimeMillis());
                if (showAssist(args)) {
                    finishWith(true, "asked Android for the assistant");
                } else if (++tries < 6) {
                    main.postDelayed(new Runnable() { @Override public void run() { go(); } }, 250);
                } else {
                    finishWith(false, "Claude opened, but voice mode didn't start");
                }
                return;
            }
            Intent i = CURRENT_CHAT.equals(how)
                    ? getPackageManager().getLaunchIntentForPackage(HelperService.CLAUDE) : null;
            if (i == null) {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new")).setPackage(HelperService.CLAUDE);
            }
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finishWith(true, "opened Claude");
        } catch (RuntimeException e) {
            Report.add("Hand-off failed: " + e);
            finishWith(false, "Android wouldn't open Claude");
        }
    }

    private void finishWith(boolean ok, String why) {
        if (done) return;
        done = true;
        main.removeCallbacks(timeout);
        Talk.get(this).handedOff(ok, why);
        // The assistant belongs to this screen for a moment, so don't vanish from under it.
        main.postDelayed(new Runnable() { @Override public void run() { finish(); } },
                ASSISTANT.equals(getIntent().getAction()) ? 600 : 0);
    }
}
