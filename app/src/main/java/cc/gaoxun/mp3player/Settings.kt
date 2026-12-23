package cc.gaoxun.mp3player

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.content.edit

enum class Theme(@StringRes val label: Int, val nightMode: Int) {
    SYSTEM(R.string.same_as_phone, UiModeManager.MODE_NIGHT_AUTO),
    LIGHT(R.string.theme_light, UiModeManager.MODE_NIGHT_NO),
    DARK(R.string.theme_dark, UiModeManager.MODE_NIGHT_YES),
}

enum class SortBy(@StringRes val label: Int) {
    TITLE(R.string.sort_title),
    ARTIST(R.string.sort_artist),
    ALBUM(R.string.sort_album),
    NEWEST(R.string.sort_newest),
}

val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
val MIN_SECONDS = listOf(0, 15, 30, 60)
val SLEEP_MINUTES = listOf(0, 15, 30, 45, 60, 90)

class Settings(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme: Theme
        get() = prefs.getString("theme", null).let { saved -> Theme.entries.find { it.name == saved } } ?: Theme.SYSTEM
        set(value) = prefs.edit { putString("theme", value.name) }

    var sortBy: SortBy
        get() = prefs.getString("sort_by", null).let { saved -> SortBy.entries.find { it.name == saved } } ?: SortBy.TITLE
        set(value) = prefs.edit { putString("sort_by", value.name) }

    /** Songs shorter than this are left out of the list; 0 shows them all. */
    var minSeconds: Int
        get() = prefs.getInt("min_seconds", 0)
        set(value) = prefs.edit { putInt("min_seconds", value) }

    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(value) = prefs.edit { putFloat("speed", value) }

    var skipSilence: Boolean
        get() = prefs.getBoolean("skip_silence", false)
        set(value) = prefs.edit { putBoolean("skip_silence", value) }

    var pauseOnDisconnect: Boolean
        get() = prefs.getBoolean("pause_on_disconnect", true)
        set(value) = prefs.edit { putBoolean("pause_on_disconnect", value) }

    var autoCheck: Boolean
        get() = prefs.getBoolean("auto_check", true)
        set(value) = prefs.edit { putBoolean("auto_check", value) }

    var lastCheck: Long
        get() = prefs.getLong("last_check", 0)
        set(value) = prefs.edit { putLong("last_check", value) }
}

/** When to stop the music. Kept only while the app runs. Must be used on the main thread. */
object SleepTimer {
    private var endsAt = 0L // elapsedRealtime; 0 when off
    var onChange: (() -> Unit)? = null

    /** Milliseconds left, or null when off. */
    val left: Long?
        get() = if (endsAt == 0L) null else (endsAt - SystemClock.elapsedRealtime()).coerceAtLeast(0)

    fun set(minutes: Int) {
        endsAt = if (minutes == 0) 0 else SystemClock.elapsedRealtime() + minutes * 60_000L
        onChange?.invoke()
    }
}
