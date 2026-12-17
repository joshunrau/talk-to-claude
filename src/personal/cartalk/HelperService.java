package personal.cartalk;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;
import personal.cartalk.core.ClaudeScreen;
import personal.cartalk.core.UiNode;

/**
 * Presses buttons in the Claude app, and only there. It looks at no other app, stores nothing it reads, and the app
 * has no internet permission, so nothing can be sent anywhere.
 */
public final class HelperService extends AccessibilityService {
    static final String CLAUDE = "com.anthropic.claude";
    private static final int MAX_NODES = 2500;

    static HelperService instance;
    private View awake;
    private boolean warned;

    @Override protected void onServiceConnected() {
        instance = this;
        Report.add("Helper on");
        Talk.get(this).helperChanged();
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        gone();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        gone();
        super.onDestroy();
    }

    private void gone() {
        if (instance != this) return;
        keepAwake(false);
        instance = null;
        Report.add("Helper off");
        Talk.get(this).helperChanged();
    }

    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() != null && CLAUDE.contentEquals(e.getPackageName())) Talk.get(this).claudeChanged();
    }

    /** Copies what Claude is showing. Windows of other apps are skipped without being read. */
    ClaudeScreen claudeScreen() {
        long began = SystemClock.elapsedRealtime();
        forgetOldScreen();
        List<UiNode> roots = new ArrayList<UiNode>();
        int[] left = {MAX_NODES};
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null && root.getPackageName() != null && CLAUDE.contentEquals(root.getPackageName())) {
                    roots.add(copy(root, 0, left));
                }
            }
            if (roots.isEmpty()) {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null && root.getPackageName() != null && CLAUDE.contentEquals(root.getPackageName())) {
                    roots.add(copy(root, 0, left));
                }
            }
        } catch (RuntimeException e) {
            Report.add("Couldn't read Claude's screen: " + e);
        }
        long took = SystemClock.elapsedRealtime() - began;
        if (took > 250) Report.add("Reading Claude's screen took " + took + " ms");
        return new ClaudeScreen(roots);
    }

    /**
     * Android keeps a saved copy of other apps' screens for services like this one, and it can be seconds out of date.
     * Switching the copy off and on again empties it, so the next look is at the real screen.
     */
    private void forgetOldScreen() {
        if (Build.VERSION.SDK_INT < 33) return;
        boolean ok = setCacheEnabled(false);
        ok &= setCacheEnabled(true);
        if (!ok && !warned) {
            warned = true;
            Report.add("Couldn't clear Android's saved copy of the screen");
        }
    }

    private UiNode copy(AccessibilityNodeInfo n, int depth, int[] left) {
        UiNode u = new UiNode();
        u.source = n;
        u.text = n.getText() == null ? "" : n.getText().toString();
        u.label = n.getContentDescription() == null ? "" : n.getContentDescription().toString();
        u.type = n.getClassName() == null ? "" : n.getClassName().toString();
        u.clickable = n.isClickable();
        u.enabled = n.isEnabled();
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        u.left = r.left;
        u.top = r.top;
        u.right = r.right;
        u.bottom = r.bottom;
        left[0]--;
        if (depth < 60) {
            for (int i = 0; i < n.getChildCount() && left[0] > 0; i++) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) u.add(copy(c, depth + 1, left));
            }
        }
        return u;
    }

    boolean press(UiNode n) {
        return n != null && n.source != null
                && ((AccessibilityNodeInfo) n.source).performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** Touches the middle of an element, for text that responds to touch but isn't marked as a button. */
    boolean touch(UiNode n) {
        Path p = new Path();
        p.moveTo(n.centerX(), n.centerY());
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        return dispatchGesture(g, null, null);
    }

    boolean back() { return performGlobalAction(GLOBAL_ACTION_BACK); }

    /** A one-pixel invisible view that stops the phone's screen from switching off mid-conversation. */
    void keepAwake(boolean on) {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try {
            if (on && awake == null) {
                View v = new View(this);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                wm.addView(v, lp);
                awake = v;
            } else if (!on && awake != null) {
                wm.removeView(awake);
                awake = null;
            }
        } catch (RuntimeException e) {
            Report.add("Keep-awake failed: " + e);
            awake = null;
        }
    }
}
