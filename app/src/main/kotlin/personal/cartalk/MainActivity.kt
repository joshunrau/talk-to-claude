package personal.cartalk

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import personal.cartalk.core.Project
import personal.cartalk.core.Talk.Phase

/** Setup checklist, a test button and the problem report. */
class MainActivity : Activity() {
    private val scope = MainScope()
    private var refreshing: Job? = null
    private val talk by lazy { app.talk }
    private lateinit var checks: TextView
    private lateinit var status: TextView
    private lateinit var testButton: Button
    private lateinit var pins: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val scroll = ScrollView(this).apply {
            addView(page)
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION") // the replacement needs Android 11
                view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
        }
        setContentView(scroll)
        page.fill()
    }

    private fun LinearLayout.fill() {
        addView(text("Talk to Claude", 28, bold = true))
        addView(
            text(
                "Opens the Claude app's voice mode from your car's screen and presses \"Tap to resume\" for you. " +
                    "No internet access, no account.",
            ),
        )

        addView(heading("Setup"))
        checks = text("").also(::addView)
        addView(button("Turn on the helper") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        addView(
            text(
                "Turn on \"Use Talk to Claude\" and leave the shortcut off. The shortcut's floating button switches " +
                    "the helper off when you press or remove it.",
                14,
            ),
        )
        addView(
            text(
                "If the switch is greyed out: open App info below, tap the three dots, then Allow restricted " +
                    "settings. Come back and try again.",
                14,
            ),
        )
        addView(
            button("App info") {
                val app = Uri.fromParts("package", packageName, null)
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
            },
        )

        addView(heading("Try it here first"))
        status = text("").also(::addView)
        testButton = button("") { if (talk.busy) talk.stop() else talk.start(fresh = true) }.also(::addView)

        addView(heading("Pinned projects"))
        addView(
            text(
                "Each one gets its own tile on the car's screen and starts voice mode in that project. Projects with " +
                    "threads carry on in their main chat, others start a new one. Open the project on claude.ai in a " +
                    "browser and copy the page's address. Type the name exactly as Claude shows it.",
                14,
            ),
        )
        pins = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }.also(::addView)
        showPins()
        val name = field("Project name", InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).also(::addView)
        val link = field("https://claude.ai/…/project/…", InputType.TYPE_TEXT_VARIATION_URI).also(::addView)
        addView(
            button("Pin project") {
                val project = Project.from(name.text.toString(), link.text.toString())
                when {
                    name.text.isBlank() -> name.error = "Type the project's name"
                    project == null -> link.error = "This isn't a link to a Claude project"
                    else -> {
                        val old = app.options.pinned
                        // Pinning the same project again corrects its name.
                        val known = old.any { it.id == project.id }
                        pin(if (known) old.map { if (it.id == project.id) project else it } else old + project)
                        name.text.clear()
                        link.text.clear()
                    }
                }
            },
        )

        addView(heading("Options"))
        addView(toggle("Press \"Tap to resume\" for me", app.options.autoResume) { app.options.autoResume = it })

        addView(heading("Something wrong?"))
        addView(
            text(
                "The report includes app and phone versions, what the helper did and which controls it recognized. " +
                    "Read it before you share it.",
                14,
            ),
        )
        addView(button("Share report") { share() })
    }

    override fun onResume() {
        super.onResume()
        refreshing = scope.launch {
            launch { talk.state.collect { show() } }
            // The checklist changes without telling us.
            while (true) {
                show()
                delay(2000)
            }
        }
    }

    override fun onPause() {
        refreshing?.cancel()
        super.onPause()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun show() {
        fun mark(ok: Boolean) = if (ok) "✓" else "✗"
        checks.text = listOf(
            "${mark(app.phone.claudeInstalled)}  Claude app installed",
            "${mark(app.phone.helperOn)}  Helper turned on",
            if (app.car.connected()) "✓  Connected to Android Auto" else "–  Not connected to Android Auto",
        ).joinToString("\n")
        val state = talk.state.value
        status.text = when (state.phase) {
            Phase.STARTING -> "Opening Claude"
            Phase.TALKING -> "Talking to Claude"
            Phase.STOPPING -> "Stopping Claude"
            Phase.PROBLEM -> state.detail
            Phase.IDLE -> state.detail.ifEmpty { "Ready" }
        }
        testButton.text = if (state.busy) "Stop" else "Talk to Claude"
    }

    private fun pin(projects: List<Project>) {
        app.options.pinned = projects
        CarTileService.pinsChanged()
        showPins()
    }

    private fun showPins() {
        pins.removeAllViews()
        for (project in app.options.pinned) {
            pins.addView(text(project.name, bold = true))
            pins.addView(button("Try it") { if (!talk.busy) talk.start(fresh = true, project) })
            pins.addView(button("Unpin") { pin(app.options.pinned.filter { it.id != project.id }) })
        }
    }

    private fun share() {
        fun version(name: String) = app.phone.versionOf(name) ?: "not found"
        val report = """
            |Talk to Claude ${version(packageName)}
            |Phone ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.ID})
            |Claude ${version(AndroidPhone.CLAUDE)}
            |Android Auto ${version(AndroidPhone.ANDROID_AUTO)}
            |Claude is the assistant: ${app.phone.claudeIsAssistant}
            |
            |
        """.trimMargin() + Report.text()
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
        startActivity(Intent.createChooser(send, "Share report"))
    }

    private fun text(content: String, size: Int = 16, bold: Boolean = false) = TextView(this).apply {
        text = content
        textSize = size.toFloat()
        setLineSpacing(0f, 1.2f)
        setPadding(0, dp(4), 0, dp(8))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun heading(content: String) = text(content, 20, bold = true).apply { setPadding(0, dp(24), 0, dp(4)) }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        minHeight = dp(52)
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun field(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        inputType = InputType.TYPE_CLASS_TEXT or type
        textSize = 16f
        minHeight = dp(52)
    }

    private fun toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = label
        textSize = 16f
        minHeight = dp(52)
        isChecked = on
        setOnCheckedChangeListener { _, checked -> onChange(checked) }
    }

    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)
}
