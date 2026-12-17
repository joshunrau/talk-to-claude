package personal.cartalk

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A short log kept in memory only. It leaves the phone only if you press "Share report". */
object Report {
    private const val MAX = 250
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun add(line: String) {
        Log.i("TalkToClaude", line)
        if (lines.size >= MAX) lines.removeFirst()
        lines.addLast(SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date()) + "  " + line)
    }

    @Synchronized
    fun text(): String = lines.joinToString("") { "$it\n" }.ifEmpty { "(nothing yet)\n" }
}
