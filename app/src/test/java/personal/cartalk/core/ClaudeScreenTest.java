package personal.cartalk.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import org.junit.Test;

public class ClaudeScreenTest {
    private static final String BANNER = "Paused while another app is using audio. Tap to resume.";

    private final UiNode root = node("", "", false, 0, 0, 1080, 2424);

    @Test public void findsVoiceButtonThroughItsClickableParent() {
        UiNode button = node("", "", true, 900, 2200, 1020, 2320);
        button.add(node("", "Voice Mode", false, 930, 2230, 990, 2290));
        root.add(button);

        assertSame(button, screen().voiceButton());
        assertFalse(screen().voiceOpen());
    }

    @Test public void lowestVoiceButtonWinsOverAChatMessage() {
        root.add(node("Voice mode", "", true, 54, 500, 1026, 700));
        UiNode real = node("", "Voice Mode", true, 900, 2200, 1020, 2320);
        root.add(real);

        assertSame(real, screen().voiceButton());
    }

    @Test public void disabledVoiceButtonIsNotPressed() {
        UiNode button = node("", "Voice Mode", true, 900, 2200, 1020, 2320);
        button.enabled = false;
        root.add(button);

        assertNull(screen().voiceButton());
    }

    @Test public void chatMessageQuotingTheBannerIsNotTheBanner() {
        root.add(node("Earlier you said Claude showed \"" + BANNER + "\" and then asked for an unlock", "", true,
                54, 500, 1026, 700));

        assertNull(screen().banner());
    }

    @Test public void bannerPressGoesToTheCardAndNeverTheWholeSheet() {
        UiNode sheet = node("", "", true, 0, 1045, 1080, 2424);
        UiNode card = node("", "", true, 56, 1403, 1025, 1555);
        UiNode text = node(BANNER, "", false, 181, 1430, 860, 1530);
        root.add(sheet.add(card.add(text)));

        assertSame(text, screen().banner());
        assertSame(card, ClaudeScreen.bannerButton(text));

        card.clickable = false;
        assertNull(ClaudeScreen.bannerButton(text));
    }

    @Test public void recognisesOpenVoiceModeWithACurlyApostrophe() {
        root.add(node("", "Mute Claude\u2019s voice", true, 759, 2197, 885, 2323));
        root.add(node("", "Stop", true, 901, 2202, 1017, 2317));

        assertTrue(screen().voiceOpen());
        assertNotNull(screen().endButton());
    }

    @Test public void reportNeverContainsChatText() {
        UiNode bubble = node("", "", true, 95, 404, 1080, 531);
        bubble.add(node("something private", "", false, 120, 420, 900, 500));
        root.add(bubble);
        root.add(node("private too", "", true, 54, 600, 1026, 700));
        root.add(node("", "Attach", true, 60, 2200, 180, 2320));
        assertReportIsClean();

        root.add(node("", "Mute Claude\u2019s voice", true, 759, 2197, 885, 2323));
        assertTrue(screen().voiceOpen());
        assertReportIsClean();
    }

    private void assertReportIsClean() {
        String report = screen().describeButtons();
        assertFalse(report, report.contains("private"));
        assertTrue(report, report.contains("Attach"));
    }

    private ClaudeScreen screen() { return new ClaudeScreen(Collections.singletonList(root)); }

    private static UiNode node(String text, String label, boolean clickable, int l, int t, int r, int b) {
        UiNode n = new UiNode();
        n.text = text;
        n.label = label;
        n.clickable = clickable;
        n.left = l;
        n.top = t;
        n.right = r;
        n.bottom = b;
        return n;
    }
}
