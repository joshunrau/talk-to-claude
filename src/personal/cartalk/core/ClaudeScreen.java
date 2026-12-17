package personal.cartalk.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Finds the few controls this app may press on Claude's screen. Always by wording, never by position alone. */
public final class ClaudeScreen {
    /** "Voice Mode" sits in a chat's message box; "Talk with Claude" on the home screen. */
    static final List<String> VOICE = Arrays.asList(
            "voice mode", "talk with claude", "start voice mode", "use voice mode", "voice chat");
    static final List<String> END = Arrays.asList(
            "stop", "stop voice mode", "stop voice", "end", "end voice mode", "end voice", "end voice chat",
            "end conversation", "end chat", "exit", "exit voice mode", "leave voice mode",
            "close voice mode", "close voice", "close");

    private final List<UiNode> all = new ArrayList<UiNode>();

    public ClaudeScreen(List<UiNode> roots) {
        for (UiNode r : roots) collect(r);
    }

    private void collect(UiNode n) {
        all.add(n);
        for (UiNode c : n.children) collect(c);
    }

    public boolean isEmpty() { return all.isEmpty(); }

    /** "Paused while another app is using audio. Tap to resume." Returns the smallest element with that wording. */
    public UiNode banner() {
        UiNode best = null;
        for (UiNode n : all) {
            if (!isBanner(n.text) && !isBanner(n.label)) continue;
            if (n.width() == 0 || n.height() == 0) continue;
            if (best == null || area(n) <= area(best)) best = n;
        }
        return best;
    }

    static boolean isBanner(String s) {
        String t = clean(s);
        // A long text that happens to quote the banner (a chat message, say) is not the banner.
        if (t.length() > 90) return false;
        return t.contains("tap to resume") && (t.contains("paused") || t.contains("audio"));
    }

    /**
     * The element to press for the banner, or null to touch the banner's own text instead. A clickable parent
     * counts only if it is about the banner's size: pressing a whole sheet would do something else.
     */
    public static UiNode bannerButton(UiNode banner) {
        UiNode n = banner;
        for (int i = 0; n != null && i < 5; i++, n = n.parent) {
            if (n.clickable && n.enabled && n.height() <= Math.max(banner.height() * 3, 1)) return n;
        }
        return null;
    }

    /** The control that starts voice mode. The lowest one wins, so a chat message can't be taken for it. */
    public UiNode voiceButton() { return lowest(VOICE); }

    /** Voice mode is open, going by controls that only voice mode has. */
    public boolean voiceOpen() {
        for (UiNode n : all) {
            String l = clean(n.label).replace('\u2019', '\'');
            if (l.startsWith("voice model") || l.startsWith("mute claude") || l.startsWith("unmute claude")
                    || l.equals("audio output")) return true;
        }
        return banner() != null;
    }

    /** The control that leaves voice mode. Voice mode's own buttons sit along the bottom, so the lowest one wins. */
    public UiNode endButton() { return lowest(END); }

    private UiNode lowest(List<String> names) {
        UiNode best = null;
        for (UiNode n : all) {
            if (!names.contains(clean(n.label)) && !names.contains(clean(n.text))) continue;
            UiNode b = clickableSelfOrParent(n);
            if (b == null) continue;
            if (best == null || b.centerY() > best.centerY()
                    || (b.centerY() == best.centerY() && b.centerX() > best.centerX())) best = b;
        }
        return best;
    }

    private static UiNode clickableSelfOrParent(UiNode n) {
        UiNode p = n;
        for (int i = 0; p != null && i < 4; i++, p = p.parent) {
            if (p.clickable) return p.enabled ? p : null;
        }
        return null;
    }

    /**
     * Names of the pressable controls, for the problem report. Outside voice mode the screen holds chat messages, so
     * there only icon names are listed, never text.
     */
    public String describeButtons() {
        boolean voice = voiceOpen();
        StringBuilder b = new StringBuilder();
        for (UiNode n : all) {
            if (!n.clickable) continue;
            String name = voice ? firstName(n, 0) : n.label.trim();
            if (!voice && name.length() == 0) continue;
            if (name.length() > 32) name = name.substring(0, 32) + "...";
            b.append("  [").append(n.left).append(',').append(n.top).append(' ')
                    .append(n.width()).append('x').append(n.height()).append("] ")
                    .append(name.length() == 0 ? "(no name)" : name).append('\n');
        }
        return b.length() == 0 ? "  (nothing pressable visible)\n" : b.toString();
    }

    private static String firstName(UiNode n, int depth) {
        if (n.label.trim().length() > 0) return n.label.trim();
        if (n.text.trim().length() > 0) return n.text.trim();
        if (depth > 3) return "";
        for (UiNode c : n.children) {
            String s = firstName(c, depth + 1);
            if (s.length() > 0) return s;
        }
        return "";
    }

    private static long area(UiNode n) { return (long) n.width() * n.height(); }

    static String clean(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
