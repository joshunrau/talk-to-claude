package personal.cartalk.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import personal.cartalk.core.SimulatedPhone.Screen
import personal.cartalk.core.Talk.Phase

class ProjectTest {
    private val boat = Project(ID, "Boat plans")
    private val garden = Project(CHAN, "Garden")

    // ---- pinning ----

    @Test fun `a project link gives its id, whatever surrounds it`() {
        for (link in listOf(
            "https://claude.ai/project/$ID", " claude.ai/project/$ID ", "https://www.claude.ai/project/$ID/",
            "https://claude.ai/project/${ID.uppercase()}?tab=files#top",
        )) assertEquals(link, boat, Project.from(" Boat \n plans ", link))
        assertEquals("https://claude.ai/project/$ID", boat.link)
    }

    @Test fun `a project with threads has another kind of link, where capitals matter`() {
        for (link in listOf(
            "https://claude.ai/code/project/$CHAN", "claude.ai/code/project/$CHAN?overviewTab=library",
        )) assertEquals(link, garden, Project.from("Garden", link))
        assertEquals("https://claude.ai/code/project/$CHAN", garden.link)
        assertTrue(garden.threaded)
        assertFalse(boat.threaded)
    }

    @Test fun `other links and missing names are refused`() {
        for (link in listOf(
            "", "https://claude.ai/chat/$ID", "https://claude.ai/project/123", "https://example.com/project/$ID",
            "https://example.com/?https://claude.ai/project/$ID", "https://claude.ai/project/${ID}0",
            "https://claude.ai/project/$CHAN", "https://claude.ai/code/project/$ID", "https://claude.ai/code/$CHAN",
        )) assertNull(link, Project.from("Boat plans", link))
        assertNull(Project.from("  ", boat.link))
    }

    @Test fun `pins survive saving, in order`() {
        val pins = listOf(boat, garden, Project(ID.replace('0', '1'), "Été 2026: notes"))
        assertEquals(pins, Project.load(Project.save(pins)))
        assertEquals(emptyList<Project>(), Project.load(""))
    }

    // ---- talking ----

    @Test fun `voice starts in a new session of the project`() = drive {
        talk.start(fresh = true, boat)
        pass(12000)
        assertTrue(talking)
        assertEquals(boat, phone.openedProject)
        assertEquals(boat, talk.state.value.project)
        assertEquals(1, phone.sessionPresses)
        assertEquals(1, phone.voicePresses)
        assertEquals(Screen.SESSION, phone.voiceStartedFrom)
        assertEquals(0, phone.openedNew)
    }

    @Test fun `a voice button on the project's page is used directly`() = drive {
        phone.projectHasVoiceButton = true
        talk.start(fresh = true, boat)
        pass(12000)
        assertTrue(talking)
        assertEquals(0, phone.sessionPresses)
        assertEquals(Screen.PROJECT, phone.voiceStartedFrom)
    }

    @Test fun `the previous chat is never used while the project loads slowly`() = drive {
        phone.show(Screen.CHAT)
        phone.loadTime = 9000
        talk.start(fresh = true, boat)
        pass(9200)
        assertEquals(0, phone.voicePresses)
        pass(8000)
        assertTrue(talking)
        assertEquals(Screen.SESSION, phone.voiceStartedFrom)
    }

    @Test fun `a project with threads talks in its main chat, messages and all`() = drive {
        phone.show(Screen.CHAT)
        phone.projectName = "Garden"
        phone.loadTime = 5000
        talk.start(fresh = true, garden)
        pass(5200)
        assertEquals(0, phone.voicePresses)
        pass(8000)
        assertTrue(talking)
        assertEquals(garden, phone.openedProject)
        assertEquals(0, phone.sessionPresses)
        assertEquals(Screen.PROJECT, phone.voiceStartedFrom)
    }

    @Test fun `a project with threads is refused under another name`() = drive {
        talk.start(fresh = true, garden)
        pass(30000)
        assertTrue(detail, "check its name" in detail)
        assertEquals(0, phone.voicePresses + phone.sessionPresses)
    }

    @Test fun `an ignored New session press is tried again`() = drive {
        phone.ignoredSessionPresses = 1
        talk.start(fresh = true, boat)
        pass(16000)
        assertEquals(2, phone.sessionPresses)
        assertTrue(talking)
    }

    @Test fun `a wrong project name says so and never starts voice mode elsewhere`() = drive {
        phone.projectName = "Something else"
        phone.claudeIsAssistant = true
        talk.start(fresh = true, boat)
        pass(30000)
        assertEquals(Phase.PROBLEM, phase)
        assertTrue(detail, "check its name" in detail)
        assertEquals(0, phone.voicePresses + phone.sessionPresses + phone.openedAssistant)
    }

    @Test fun `stop works while the project is opening`() = drive {
        talk.start(fresh = true, boat)
        pass(1000)
        talk.stop()
        pass(15000)
        assertEquals(Phase.IDLE, phase)
        assertFalse(phone.alive)
    }

    @Test fun `a new chat after a project is outside it again`() = drive {
        talk.start(fresh = true, boat)
        pass(12000)
        talk.stop()
        pass(5000)
        startTalking()
        assertTrue(talking)
        assertNull(talk.state.value.project)
        assertEquals(Screen.NEW_CHAT, phone.voiceStartedFrom)
    }

    // ---- finding the page ----

    private val root = UiNode(right = 1080, bottom = 2424)
    private val screen get() = ClaudeScreen(listOf(root))
    private fun title() = UiNode("boat  Plans", left = 54, top = 200, right = 700, bottom = 280)

    @Test fun `the page needs the project's name on screen and no messages`() {
        assertNull(screen.projectPage("Boat plans"))
        root.add(UiNode("Boat plans", left = -800, top = 200, right = -100, bottom = 280)) // closed side menu
        assertNull(screen.projectPage("Boat plans"))
        root.add(title())
        assertNotNull(screen.projectPage("Boat plans"))
        root.add(UiNode(label = "Good response"))
        assertNull(screen.projectPage("Boat plans"))
    }

    @Test fun `an ordinary chat named after a project with threads isn't that project`() {
        root.add(title())
        assertNull(screen.threadedProjectPage("Boat plans"))
        root.add(UiNode(label = "Open overview", left = 940, top = 1200, right = 1010, bottom = 1280)) // in a message
        assertNull(screen.threadedProjectPage("Boat plans"))
        root.add(UiNode(label = "Open overview", left = 940, top = 210, right = 1010, bottom = 280))
        assertNotNull(screen.threadedProjectPage("Boat plans"))
    }

    @Test fun `the home screen isn't a project's page or a chat in one`() {
        root.add(title()).add(UiNode(label = "Talk with Claude", clickable = true, right = 100, bottom = 100))
        assertNull(screen.projectPage("Boat plans"))
        assertNull(screen.emptyChat)
    }

    @Test fun `the New session button wins over an untitled chat below it`() {
        val button = UiNode("New session", clickable = true, top = 300, right = 500, bottom = 400)
        root.add(button).add(UiNode("New chat", clickable = true, top = 900, right = 500, bottom = 1000))
        assertSame(button, screen.newSessionButton)
    }

    private companion object {
        const val CHAN = "chan_01AbCdEfGhJkMnPqRsTuVwXy"
        const val ID = "0191a2b3-c4d5-6789-abcd-ef0123456789"
    }
}
