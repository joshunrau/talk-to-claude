package personal.cartalk;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Setup checklist, a test button and the problem report. */
public final class MainActivity extends Activity implements Talk.Listener {
    private final Handler main = new Handler(Looper.getMainLooper());
    private Talk talk;
    private TextView status;
    private TextView checks;
    private Button testButton;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        talk = Talk.get(this);
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        final int pad = dp(20);
        page.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom());
                return i;
            }
        });
        setContentView(scroll);

        page.addView(text("Talk to Claude", 28, true));
        page.addView(text("Opens the Claude app's voice mode from your car's screen and presses \"Tap to resume\" "
                + "for you. No internet access, no account.", 16, false));
        page.addView(heading("Setup"));
        checks = text("", 16, false);
        page.addView(checks);
        page.addView(button("Turn on the helper", new Runnable() {
            @Override public void run() { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        }));
        page.addView(text("Turn on \"Use Talk to Claude\" and leave the shortcut off. The shortcut's floating button "
                + "switches the helper off when you press or remove it.", 14, false));
        page.addView(text("If the switch is greyed out: open App info below, tap the three dots, then Allow restricted "
                + "settings. Come back and try again.", 14, false));
        page.addView(button("App info", new Runnable() {
            @Override public void run() {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", getPackageName(), null)));
            }
        }));

        page.addView(heading("Try it here first"));
        status = text("", 16, false);
        page.addView(status);
        testButton = button("", new Runnable() {
            @Override public void run() {
                if (talk.busy()) talk.stop(true);
                else talk.start(true);
            }
        });
        page.addView(testButton);

        page.addView(heading("Options"));
        page.addView(toggle("Press \"Tap to resume\" for me", talk.autoResume(), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) { talk.setAutoResume(on); }
        }));
        page.addView(toggle("Restart my music afterwards", talk.resumeMusic(), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton v, boolean on) { talk.setResumeMusic(on); }
        }));

        page.addView(heading("Something wrong?"));
        page.addView(text("The report lists what the app did and the names of buttons in Claude, which can include chat "
                + "titles. Read it before you share it.", 14, false));
        page.addView(button("Share report", new Runnable() {
            @Override public void run() { share(); }
        }));
    }

    @Override protected void onResume() {
        super.onResume();
        talk.listen(this);
        refresh.run();
    }

    @Override protected void onPause() {
        talk.unlisten(this);
        main.removeCallbacks(refresh);
        super.onPause();
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            onTalkChanged();
            main.postDelayed(this, 2000);
        }
    };

    @Override public void onTalkChanged() {
        checks.setText((talk.claudeInstalled() ? "✓" : "✗") + "  Claude app installed\n"
                + (HelperService.instance != null ? "✓" : "✗") + "  Helper turned on\n"
                + (talk.car.connected() ? "✓  Connected to Android Auto" : "–  Not connected to Android Auto"));
        String s;
        switch (talk.phase()) {
            case STARTING: s = "Opening Claude"; break;
            case TALKING: s = "Talking to Claude"; break;
            case STOPPING: s = "Stopping Claude"; break;
            case PROBLEM: s = talk.detail(); break;
            default: s = talk.detail().length() > 0 ? talk.detail() : "Ready"; break;
        }
        status.setText(s);
        testButton.setText(talk.busy() ? "Stop" : "Talk to Claude");
    }

    private void share() {
        String version = "?";
        String claude = "?";
        String auto = "?";
        version = versionOf(getPackageName());
        claude = versionOf(HelperService.CLAUDE);
        auto = versionOf("com.google.android.projection.gearhead");
        String t = "Talk to Claude " + version + "\nPhone " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                + " (" + Build.ID + ")\nClaude " + claude + "\nAndroid Auto " + auto
                + "\nClaude is the assistant: " + talk.claudeIsAssistant() + "\n\n" + Report.text();
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, t), "Share report"));
    }

    private String versionOf(String pkg) {
        try {
            return getPackageManager().getPackageInfo(pkg, 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "not found";
        }
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(0, dp(4), 0, dp(8));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView heading(String s) {
        TextView t = text(s, 20, true);
        t.setPadding(0, dp(24), 0, dp(4));
        return t;
    }

    private Button button(String s, final Runnable r) {
        Button x = new Button(this);
        x.setText(s);
        x.setAllCaps(false);
        x.setTextSize(16);
        x.setMinHeight(dp(52));
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { r.run(); }
        });
        return x;
    }

    private Switch toggle(String s, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setTextSize(16);
        w.setMinHeight(dp(52));
        w.setChecked(on);
        w.setOnCheckedChangeListener(l);
        return w;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
