package personal.cartalk

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import personal.cartalk.core.Car

/** Whether the phone is connected to Android Auto, from Android Auto's own public status. */
class AndroidCar(private val context: Context) : Car {
    private var checkedAt: Long? = null
    private var connected = false

    override fun connected(): Boolean {
        val fresh = checkedAt?.let { SystemClock.elapsedRealtime() - it < 3000 } ?: false
        return if (fresh) connected else connectedNow()
    }

    override fun connectedNow(): Boolean {
        checkedAt = SystemClock.elapsedRealtime()
        val now = ask()
        if (now != connected) Report.add(if (now) "Connected to Android Auto" else "Not connected to Android Auto")
        connected = now
        return now
    }

    private fun ask(): Boolean = try {
        context.contentResolver.query(STATUS, arrayOf(STATE), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(STATE)
            cursor.moveToNext() && column >= 0 && cursor.getInt(column) != 0
        } ?: false
    } catch (e: RuntimeException) {
        Report.add("Car status unavailable: $e")
        false
    }

    private companion object {
        val STATUS: Uri = Uri.parse("content://androidx.car.app.connection")
        const val STATE = "CarConnectionState"
    }
}
