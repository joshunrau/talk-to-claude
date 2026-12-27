package personal.cartalk

import android.app.Application
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import personal.cartalk.core.Options
import personal.cartalk.core.Project
import personal.cartalk.core.Talk

/** Holds the one conversation that the tile, the setup screen and the helper share. Main thread only. */
class App : Application() {
    val phone by lazy { AndroidPhone(this) }
    val car by lazy { AndroidCar(this) }
    val options: Options by lazy { SavedOptions(this) }
    val talk by lazy {
        Talk(
            phone = phone,
            audio = AndroidAudio(this),
            car = car,
            options = options,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            now = SystemClock::elapsedRealtime,
            log = Report::add,
        )
    }
}

val Context.app get() = applicationContext as App

private class SavedOptions(context: Context) : Options {
    private val prefs = context.getSharedPreferences("options", Context.MODE_PRIVATE)

    override var autoResume: Boolean
        get() = prefs.getBoolean("autoResume", true)
        set(on) = prefs.edit().putBoolean("autoResume", on).apply()

    override var pinned: List<Project>
        get() = Project.load(prefs.getString("pinned", "").orEmpty())
        set(projects) = prefs.edit().putString("pinned", Project.save(projects)).apply()
}
