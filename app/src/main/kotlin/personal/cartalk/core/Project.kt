package personal.cartalk.core

/** A project in Claude that the driver pinned to the car's screen. [name] is how Claude shows it. */
data class Project(val id: String, val name: String) {
    /** The newer kind of project, with threads. Its page is one ongoing chat, so there is no new chat to start. */
    val threaded get() = id.startsWith(THREADED)
    val link get() = "https://claude.ai/${if (threaded) "code/project" else "project"}/$id"

    companion object {
        private const val THREADED = "chan_"
        private const val UUID = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}"
        private const val CHAN = "$THREADED[0-9A-Za-z]+"
        private val LINK =
            Regex("(?:https?://)?(?:www\\.)?claude\\.ai/(?:project/((?i:$UUID))|code/project/($CHAN))(?:[/?#].*)?")
        private val SAVED = Regex("($UUID|$CHAN) (.+)")
        private val whitespace = Regex("\\s+")

        /** Null if there is no name or [link] isn't a link to a project. Only the project's id is kept from it. */
        fun from(name: String, link: String): Project? {
            val (uuid, chan) = LINK.matchEntire(link.trim())?.destructured ?: return null
            val tidy = name.trim().replace(whitespace, " ")
            // Capitals matter in the newer ids.
            return if (tidy.isEmpty()) null else Project(chan.ifEmpty { uuid.lowercase() }, tidy)
        }

        /** One project per line. Names never contain a line break, [from] removes them. */
        fun save(projects: List<Project>) = projects.joinToString("\n") { "${it.id} ${it.name}" }

        fun load(saved: String): List<Project> = saved.lines().mapNotNull { line ->
            SAVED.matchEntire(line)?.let { Project(it.groupValues[1], it.groupValues[2]) }
        }
    }
}
