package personal.cartalk.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeScreenTest {
    private val root = UiNode(right = 1080, bottom = 2424)
    private val screen get() = ClaudeScreen(listOf(root))

    @Test fun `finds the voice button through its clickable parent`() {
        val button = UiNode(clickable = true, left = 900, top = 2200, right = 1020, bottom = 2320)
        button.add(UiNode(label = "Voice Mode", left = 930, top = 2230, right = 990, bottom = 2290))
        root.add(button)

        assertSame(button, screen.voiceButton)
        assertFalse(screen.voiceOpen)
    }

    @Test fun `the lowest voice button wins over a chat message`() {
        root.add(UiNode("Voice mode", clickable = true, left = 54, top = 500, right = 1026, bottom = 700))
        val real = voiceButton()
        root.add(real)

        assertSame(real, screen.voiceButton)
    }

    @Test fun `a disabled voice button is not pressed`() {
        root.add(voiceButton(enabled = false))

        assertNull(screen.voiceButton)
    }

    @Test fun `only the blank composer window supplies a new chat voice button`() {
        root.add(voiceButton())
        root.add(UiNode(label = "New chat"))
        assertNull(screen.newChat)
        val fresh = UiNode().add(UiNode(label = "Ask Claude")).add(UiNode(label = "Incognito chat"))
        val button = UiNode(label = "Voice Mode", clickable = true, right = 100, bottom = 100)
        fresh.add(button)
        assertSame(button, ClaudeScreen(listOf(root, fresh)).newChat?.voiceButton)
    }

    @Test fun `a chat message quoting the banner is not the banner`() {
        val quote = "Earlier you said Claude showed \"$BANNER\" and then asked for an unlock"
        root.add(UiNode(quote, clickable = true, left = 54, top = 500, right = 1026, bottom = 700))

        assertNull(screen.banner)
    }

    @Test fun `short and exact quotes in a chat cannot trigger a resume`() {
        root.add(UiNode("It says audio paused. Tap to resume.", clickable = true, right = 700, bottom = 100))
        root.add(UiNode(BANNER, clickable = true, right = 700, bottom = 200))
        assertFalse(screen.voiceOpen)
        assertNull(screen.banner)
        assertNull(ClaudeScreen(listOf(root, sheet())).banner)
        root.add(sheet())
        assertTrue(screen.voiceOpen)
        assertNull(screen.banner)
    }

    @Test fun `the banner press goes to its card`() {
        val text = UiNode(BANNER, left = 181, top = 1430, right = 860, bottom = 1530)
        val card = UiNode(clickable = true, left = 56, top = 1403, right = 1025, bottom = 1555).add(text)
        card.add(UiNode(label = "Dismiss", clickable = true))
        root.add(UiNode(BANNER, clickable = true, right = 100, bottom = 50))
        root.add(sheet().add(card))

        assertSame(text, screen.banner)
        assertSame(card, ClaudeScreen.bannerButton(text))
    }

    @Test fun `the banner press never goes to the whole sheet`() {
        val text = UiNode(BANNER, left = 181, top = 1430, right = 860, bottom = 1530)
        val card = UiNode(left = 56, top = 1403, right = 1025, bottom = 1555).add(text)
        card.add(UiNode(label = "Dismiss", clickable = true))
        root.add(sheet().add(card))

        assertNull(ClaudeScreen.bannerButton(text))
    }

    @Test fun `a gesture needs a target with its center on screen`() {
        val banner = UiNode(BANNER, left = 50, top = -135, right = 410, bottom = 15)
        assertFalse(banner.canTouch(1080, 2424))
        assertFalse(UiNode(left = 900, right = 1260, bottom = 100).canTouch(1080, 2424))
        assertTrue(UiNode(left = 50, right = 410, bottom = 150).canTouch(1080, 2424))
    }

    @Test fun `recognises open voice mode with a curly apostrophe`() {
        root.add(muteButton())
        root.add(UiNode(label = "Stop", clickable = true, left = 901, top = 2202, right = 1017, bottom = 2317))

        assertTrue(screen.voiceOpen)
        assertNotNull(screen.endButton)
    }

    @Test fun `the report never contains chat text`() {
        val bubble = UiNode(clickable = true, left = 95, top = 404, right = 1080, bottom = 531)
        bubble.add(UiNode("something private", left = 120, top = 420, right = 900, bottom = 500))
        root.add(bubble)
        root.add(UiNode("private too", clickable = true, left = 54, top = 600, right = 1026, bottom = 700))
        root.add(UiNode(label = "Attach", clickable = true, left = 60, top = 2200, right = 180, bottom = 2320))
        assertReportIsClean()

        root.add(muteButton())
        assertTrue(screen.voiceOpen)
        assertReportIsClean()
    }

    @Test fun `unknown descriptions on buttons and their children never enter the log`() {
        root.add(UiNode(label = "private title", clickable = true))
        root.add(UiNode(clickable = true).add(UiNode(label = "Voice model: private suffix")))
        root.add(UiNode(clickable = true).add(UiNode(label = "Attach")))
        assertReportIsClean()
    }

    private fun assertReportIsClean() {
        val report = screen.describeButtons()
        assertFalse(report, "private" in report)
        assertTrue(report, "Attach" in report)
    }

    private fun voiceButton(enabled: Boolean = true) = UiNode(
        label = "Voice Mode", clickable = true, enabled = enabled, left = 900, top = 2200, right = 1020, bottom = 2320,
    )

    private fun muteButton() =
        UiNode(label = "Mute Claude\u2019s voice", clickable = true, left = 759, top = 2197, right = 885, bottom = 2323)

    private fun sheet() = UiNode(clickable = true, top = 1045, right = 1080, bottom = 2424).add(muteButton())

    private companion object {
        const val BANNER = "Paused while another app is using audio. Tap to resume."
    }
}
