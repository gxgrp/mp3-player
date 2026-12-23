package cc.gaoxun.mp3player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONObject

private const val LATEST = "https://api.github.com/repos/gxgrp/mp3-player/releases/latest"
private const val CHECK_EVERY_MS = 24 * 60 * 60 * 1000L
private const val TAG = "Updater"

class Release(val version: String, val apkUrl: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object CheckFailed : UpdateState
    class Available(val release: Release) : UpdateState
    class Downloading(val percent: Int) : UpdateState
    /** Android wants the user to confirm; an activity on screen has to open [intent]. */
    class Confirm(val intent: Intent) : UpdateState
    data object Installing : UpdateState
    class InstallFailed(val release: Release?) : UpdateState
}

/** Whether version [candidate] is newer than [current], comparing the numbers between the dots. */
fun isNewer(candidate: String, current: String): Boolean {
    val a = candidate.split('.').map { it.toIntOrNull() ?: return false }
    val b = current.split('.').map { it.toIntOrNull() ?: return false }
    for (i in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}

fun Context.appVersion(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

/** Updates the app from its GitHub releases. Android only accepts an APK signed with this app's key. */
object Updater {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var release: Release? = null

    /** Called on the main thread. */
    var onChange: (() -> Unit)? = null

    var state: UpdateState = UpdateState.Idle
        private set(value) {
            field = value
            onChange?.invoke()
        }

    private val busy get() = state is UpdateState.Checking || state is UpdateState.Downloading

    /** Checks at most once a day, and only calls [found] when there is a newer version. */
    fun autoCheck(context: Context, found: (Release) -> Unit) {
        val settings = Settings(context)
        val age = System.currentTimeMillis() - settings.lastCheck
        if (settings.autoCheck && age !in 0 until CHECK_EVERY_MS) check(context, found)
    }

    fun check(context: Context, found: (Release) -> Unit = {}) {
        if (busy) return
        val app = context.applicationContext
        state = UpdateState.Checking
        io.execute {
            val result = runCatching { latest() }.onFailure { Log.w(TAG, "Check failed", it) }
            main.post {
                val latest = result.getOrNull()
                if (latest != null) Settings(app).lastCheck = System.currentTimeMillis()
                release = latest?.takeIf { isNewer(it.version, app.appVersion()) }
                val newer = release
                state = when {
                    latest == null -> UpdateState.CheckFailed
                    newer == null -> UpdateState.UpToDate
                    else -> UpdateState.Available(newer)
                }
                if (newer != null) found(newer)
            }
        }
    }

    fun install(context: Context, wanted: Release) {
        if (busy) return
        val app = context.applicationContext
        release = wanted
        state = UpdateState.Downloading(0)
        io.execute {
            runCatching { downloadAndCommit(app, wanted) }.onFailure {
                Log.w(TAG, "Update failed", it)
                main.post { state = UpdateState.InstallFailed(wanted) }
            }
        }
    }

    /** Takes the confirmation to open, so that it opens only once. */
    fun takeConfirm(): Intent? {
        val confirm = state as? UpdateState.Confirm ?: return null
        state = UpdateState.Installing
        return confirm.intent
    }

    fun onInstallResult(intent: Intent) {
        state = when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.UpToDate
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { UpdateState.Confirm(it) }
                    ?: UpdateState.InstallFailed(release)
            PackageInstaller.STATUS_FAILURE_ABORTED -> // the user said no
                release?.let { UpdateState.Available(it) } ?: UpdateState.Idle
            else -> {
                Log.w(TAG, "Install failed: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                UpdateState.InstallFailed(release)
            }
        }
    }

    private fun latest(): Release {
        val json = JSONObject(open(LATEST).run { inputStream.use { it.readBytes().decodeToString() } })
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map(assets::getJSONObject).first { it.getString("name").endsWith(".apk") }
        return Release(json.getString("tag_name").removePrefix("v"), apk.getString("browser_download_url"))
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode} from $url")
        return connection
    }

    private fun downloadAndCommit(app: Context, wanted: Release) {
        val installer = app.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val connection = open(wanted.apkUrl)
                val total = connection.contentLengthLong
                session.openWrite("base.apk", 0, total).use { out ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var shown = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else 0
                            if (percent != shown) {
                                shown = percent
                                main.post { state = UpdateState.Downloading(percent) }
                            }
                        }
                        if (total > 0 && done != total) throw IOException("Got $done of $total bytes")
                    }
                    session.fsync(out)
                }
                main.post { state = UpdateState.Installing }
                // Mutable: the installer adds the result.
                val result = PendingIntent.getBroadcast(
                    app, id, Intent(app, UpdateReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

/** Gets the result of an install. After a successful one Android has already replaced the app. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onInstallResult(intent)
}
