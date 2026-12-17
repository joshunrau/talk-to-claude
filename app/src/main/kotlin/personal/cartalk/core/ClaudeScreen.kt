package personal.cartalk.core

import java.util.Locale

/** Finds the few controls this app may press on Claude's screen. Always by wording, never by position alone. */
class ClaudeScreen(roots: List<UiNode> = emptyList()) {
    private val all = roots.flatMap { it.all() }

    /** Claude isn't on the phone's screen. */
    val isEmpty get() = all.isEmpty()

    /** "Paused while another app is using audio. Tap to resume." The smallest element with that wording. */
    val banner: UiNode? by lazy {
        all.filter { (isBanner(it.text) || isBanner(it.label)) && it.width > 0 && it.height > 0 }
            .reduceOrNull { best, next -> if (next.area <= best.area) next else best }
    }

    /** The control that starts voice mode. The lowest one wins, so a chat message can't be taken for it. */
    val voiceButton: UiNode? get() = lowest(VOICE)

    /** The control that leaves voice mode. Voice mode's own buttons sit along the bottom, so the lowest one wins. */
    val endButton: UiNode? get() = lowest(END)

    /** Voice mode is open, going by controls that only voice mode has. */
    val voiceOpen: Boolean by lazy {
        banner != null || all.any { node ->
            val label = clean(node.label).replace('\u2019', '\'')
            label == "audio output" || VOICE_MODE_ONLY.any(label::startsWith)
        }
    }

    /** Only fixed control names may reach the report or Android log. Labels can contain chat titles. */
    fun describeButtons(): String =
        all.filter { it.clickable }
            .joinToString("") { node ->
                val name = node.controlName() ?: "(unknown)"
                "  [${node.left},${node.top} ${node.width}x${node.height}] $name\n"
            }
            .ifEmpty { "  (nothing pressable visible)\n" }

    private fun lowest(names: Set<String>): UiNode? =
        all.filter { clean(it.label) in names || clean(it.text) in names }
            .mapNotNull { node -> node.andParents().take(4).firstOrNull { it.clickable }?.takeIf { it.enabled } }
            .maxWithOrNull(compareBy({ it.centerY }, { it.centerX }))

    companion object {
        /** "Voice Mode" sits in a chat's message box; "Talk with Claude" on the home screen. */
        private val VOICE =
            setOf("voice mode", "talk with claude", "start voice mode", "use voice mode", "voice chat")
        private val END = setOf(
            "stop", "stop voice mode", "stop voice", "end", "end voice mode", "end voice", "end voice chat",
            "end conversation", "end chat", "exit", "exit voice mode", "leave voice mode", "close voice mode",
            "close voice", "close",
        )
        private val VOICE_MODE_ONLY = listOf("voice model", "mute claude", "unmute claude")

        /**
         * The element to press for the banner, or null to touch the banner's own text instead. A clickable parent
         * counts only if it is about the banner's size: pressing a whole sheet would do something else.
         */
        fun bannerButton(banner: UiNode): UiNode? =
            banner.andParents().take(5)
                .firstOrNull { it.clickable && it.enabled && it.height <= maxOf(banner.height * 3, 1) }

        private fun isBanner(s: String): Boolean {
            val text = clean(s)
            // A long text that happens to quote the banner (a chat message, say) is not the banner.
            return text.length <= 90 && "tap to resume" in text && ("paused" in text || "audio" in text)
        }

        private fun clean(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

        private val UiNode.area get() = width.toLong() * height

        private fun UiNode.controlName(depth: Int = 0): String? = when (clean(label)) {
            in VOICE -> "Voice mode"
            in END -> "End"
            "attach" -> "Attach"
            "microphone" -> "Microphone"
            "dismiss" -> "Dismiss"
            "audio output" -> "Audio output"
            "" -> if (depth < 4) children.firstNotNullOfOrNull { it.controlName(depth + 1) } else null
            else -> null
        }
    }
}
