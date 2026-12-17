package personal.cartalk.core;

import java.util.ArrayList;
import java.util.List;

/** One element on Claude's screen, copied out of Android's accessibility tree so the logic can be tested off the phone. */
public final class UiNode {
    public String text = "";
    public String label = "";
    public String type = "";
    public boolean clickable;
    public boolean enabled = true;
    public int left, top, right, bottom;
    public UiNode parent;
    public final List<UiNode> children = new ArrayList<UiNode>();
    /** The Android element this was copied from. Null in tests. */
    public Object source;

    public UiNode add(UiNode child) {
        child.parent = this;
        children.add(child);
        return this;
    }

    public int width() { return Math.max(0, right - left); }
    public int height() { return Math.max(0, bottom - top); }
    public int centerX() { return (left + right) / 2; }
    public int centerY() { return (top + bottom) / 2; }
}
