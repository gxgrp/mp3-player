package cc.gaoxun.mp3player

import android.app.AlertDialog
import android.app.LocaleManager
import android.app.UiModeManager
import android.content.Intent
import android.os.Bundle
import android.os.LocaleList
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    private lateinit var settings: Settings
    private lateinit var presses: PressSettings
    private lateinit var rows: LinearLayout
    private val refreshers = mutableListOf<() -> Unit>()
    private var dialog: AlertDialog? = null

    private val allowInstalls = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (packageManager.canRequestPackageInstalls()) installUpdate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        settings = Settings(this)
        presses = PressSettings(this)
        rows = findViewById(R.id.rows)
        findViewById<View>(R.id.back).setOnClickListener { finish() }

        val header = findViewById<View>(R.id.header)
        val headerPaddingTop = header.paddingTop
        val rowsPaddingBottom = rows.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.updatePadding(left = bars.left, right = bars.right)
            header.updatePadding(top = headerPaddingTop + bars.top)
            rows.updatePadding(bottom = rowsPaddingBottom + bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        addRows()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_UPDATE, false)) installUpdate()
    }

    override fun onStart() {
        super.onStart()
        Updater.onChange = ::onUpdateChange
        refresh()
        onUpdateChange()
    }

    override fun onStop() {
        Updater.onChange = null
        super.onStop()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun addRows() {
        section(R.string.section_playback)
        choice(R.string.speed, SPEEDS, ::speedLabel, { settings.speed }) { settings.speed = it }
        row(R.string.sleep_timer, ::sleepLabel) {
            pick(R.string.sleep_timer, SLEEP_MINUTES, ::minutesLabel, if (SleepTimer.left == null) 0 else null, SleepTimer::set)
        }
        toggle(R.string.skip_silence, R.string.skip_silence_summary, { settings.skipSilence }) { settings.skipSilence = it }
        toggle(R.string.pause_on_disconnect, null, { settings.pauseOnDisconnect }) { settings.pauseOnDisconnect = it }

        section(R.string.earphone_buttons)
        val action = { it: PressAction -> getString(it.label) }
        choice(R.string.press_once, Press.ONCE.choices, action, { presses[Press.ONCE] }) { presses[Press.ONCE] = it }
        choice(R.string.press_twice, Press.TWICE.choices, action, { presses[Press.TWICE] }) { presses[Press.TWICE] = it }
        choice(R.string.press_three_times, Press.THREE_TIMES.choices, action, { presses[Press.THREE_TIMES] }) {
            presses[Press.THREE_TIMES] = it
        }
        text(R.layout.item_setting_note, R.string.earphone_note)

        section(R.string.section_songs)
        choice(R.string.sort_by, SortBy.entries, { getString(it.label) }, { settings.sortBy }) { settings.sortBy = it }
        choice(R.string.hide_short, MIN_SECONDS, ::shortLabel, { settings.minSeconds }) { settings.minSeconds = it }

        section(R.string.section_appearance)
        choice(R.string.theme, Theme.entries, { getString(it.label) }, { settings.theme }) {
            settings.theme = it
            getSystemService(UiModeManager::class.java).setApplicationNightMode(it.nightMode)
        }
        val locales = getSystemService(LocaleManager::class.java)
        choice(R.string.language, LANGUAGES, ::languageLabel, {
            locales.applicationLocales.let { if (it.isEmpty) "" else it[0].language }
        }) { locales.applicationLocales = LocaleList.forLanguageTags(it) }

        section(R.string.section_updates)
        row(R.string.check_for_updates, ::updateLabel, ::onUpdateClick)
        toggle(R.string.auto_check, R.string.auto_check_summary, { settings.autoCheck }) { settings.autoCheck = it }
    }

    private fun speedLabel(speed: Float) =
        if (speed == 1f) getString(R.string.speed_normal) else NumberFormat.getInstance().format(speed) + "×"

    private fun minutesLabel(minutes: Int) =
        if (minutes == 0) getString(R.string.off) else resources.getQuantityString(R.plurals.minutes, minutes, minutes)

    private fun sleepLabel(): String {
        val left = SleepTimer.left ?: return getString(R.string.off)
        return getString(R.string.sleep_ends, DateFormat.getTimeFormat(this).format(Date(System.currentTimeMillis() + left)))
    }

    private fun shortLabel(seconds: Int) =
        if (seconds == 0) getString(R.string.off) else getString(R.string.hide_short_value, seconds)

    private fun languageLabel(tag: String) =
        if (tag.isEmpty()) getString(R.string.same_as_phone) else Locale.forLanguageTag(tag).let { it.getDisplayName(it) }

    private fun updateLabel() = when (val state = Updater.state) {
        UpdateState.Idle -> getString(R.string.version, appVersion())
        UpdateState.Checking -> getString(R.string.checking)
        UpdateState.UpToDate -> getString(R.string.up_to_date, appVersion())
        UpdateState.CheckFailed -> getString(R.string.check_failed)
        is UpdateState.Available -> getString(R.string.update_ready, state.release.version)
        is UpdateState.Downloading -> getString(R.string.downloading, state.percent)
        is UpdateState.Confirm, UpdateState.Installing -> getString(R.string.installing)
        is UpdateState.InstallFailed -> getString(R.string.install_failed)
    }

    private fun onUpdateClick() {
        when (Updater.state) {
            is UpdateState.Available, is UpdateState.InstallFailed -> installUpdate()
            else -> Updater.check(this)
        }
    }

    private fun onUpdateChange() {
        refresh()
        Updater.takeConfirm()?.let { startActivity(it) }
    }

    private fun installUpdate() {
        val release = when (val state = Updater.state) {
            is UpdateState.Available -> state.release
            is UpdateState.InstallFailed -> state.release
            else -> null
        } ?: return Updater.check(this)
        if (packageManager.canRequestPackageInstalls()) return Updater.install(this, release)
        Toast.makeText(this, R.string.allow_installs, Toast.LENGTH_LONG).show()
        allowInstalls.launch(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()))
    }

    private fun refresh() = refreshers.forEach { it() }

    private fun section(@StringRes title: Int) {
        val view = text(R.layout.item_setting_section, title)
        ViewCompat.setAccessibilityHeading(view, true)
    }

    private fun text(layout: Int, @StringRes text: Int): TextView {
        val view = layoutInflater.inflate(layout, rows, false) as TextView
        view.setText(text)
        rows.addView(view)
        return view
    }

    private fun row(@StringRes title: Int, summary: () -> String?, onClick: () -> Unit): ViewGroup {
        val view = layoutInflater.inflate(R.layout.item_setting, rows, false) as ViewGroup
        view.findViewById<TextView>(R.id.title).setText(title)
        val summaryView = view.findViewById<TextView>(R.id.summary)
        refreshers += {
            summaryView.text = summary()
            summaryView.isVisible = !summaryView.text.isNullOrEmpty()
        }
        view.setOnClickListener { onClick() }
        rows.addView(view)
        return view
    }

    private fun toggle(@StringRes title: Int, @StringRes summary: Int?, get: () -> Boolean, set: (Boolean) -> Unit) {
        val view = row(title, { summary?.let(::getString) }) {
            set(!get())
            refresh()
        }
        val switch = view.findViewById<Switch>(R.id.toggle)
        switch.isVisible = true
        refreshers += { switch.isChecked = get() }
    }

    private fun <T> choice(@StringRes title: Int, options: List<T>, label: (T) -> String, get: () -> T, set: (T) -> Unit) {
        row(title, { label(get()) }) { pick(title, options, label, get(), set) }
    }

    private fun <T> pick(@StringRes title: Int, options: List<T>, label: (T) -> String, current: T?, set: (T) -> Unit) {
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(options.map(label).toTypedArray(), options.indexOf(current)) { shown, index ->
                shown.dismiss()
                set(options[index])
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_UPDATE = "update"
        private val LANGUAGES = listOf("", "en", "zh", "ja", "ko") // "" follows the phone
    }
}
