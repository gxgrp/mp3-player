package cc.gaoxun.mp3player

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util

const val SEEK_STEP_MS = 10_000L

enum class PressAction(@StringRes val label: Int) {
    PLAY_PAUSE(R.string.play_or_pause),
    NEXT(R.string.next),
    PREVIOUS(R.string.previous),
    FORWARD(R.string.forward_10),
    BACK(R.string.back_10),
    SHUFFLE(R.string.toggle_shuffle),
    NOTHING(R.string.do_nothing),
}

/** The presses the user can choose an action for. */
enum class Press(val key: String, val default: PressAction, val choices: List<PressAction> = PressAction.entries) {
    // Only on or off: earphones also send play and pause by themselves, e.g. when taken out of the ear.
    ONCE("press_once", PressAction.PLAY_PAUSE, listOf(PressAction.PLAY_PAUSE, PressAction.NOTHING)),
    TWICE("press_twice", PressAction.NEXT),
    THREE_TIMES("press_three_times", PressAction.PREVIOUS),
}

class PressSettings(context: Context) {
    private val prefs = context.getSharedPreferences("earphone_buttons", Context.MODE_PRIVATE)

    operator fun get(press: Press): PressAction {
        val saved = prefs.getString(press.key, null)
        return press.choices.find { it.name == saved } ?: press.default
    }

    operator fun set(press: Press, action: PressAction) = prefs.edit { putString(press.key, action.name) }
}

/** Runs the chosen action for earphone presses. Must be used on the main thread. */
@OptIn(UnstableApi::class)
class EarphoneButtons(private val player: Player, private val settings: PressSettings) {
    private val handler = Handler(Looper.getMainLooper())
    private val finish = Runnable(::finishPresses)
    private var presses = 0

    /** Returns false for events Media3 should handle itself. */
    fun onMediaButton(intent: Intent): Boolean {
        if (intent.component != null) return false // a notification button, not an earphone
        val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
        val pressed = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        when (event.keyCode) {
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (pressed) countPress()
            // Most Bluetooth earphones count the presses themselves and send these for two and three.
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (pressed) runNow(Press.TWICE)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (pressed) runNow(Press.THREE_TIMES)
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (pressed) finishPresses()
                return settings[Press.ONCE] == PressAction.NOTHING
            }
            else -> {
                if (pressed) finishPresses()
                return false
            }
        }
        return true
    }

    fun release() = handler.removeCallbacks(finish)

    private fun countPress() {
        handler.removeCallbacks(finish)
        if (++presses == 3) finishPresses()
        else handler.postDelayed(finish, ViewConfiguration.getDoubleTapTimeout().toLong())
    }

    private fun runNow(press: Press) {
        finishPresses()
        run(settings[press])
    }

    private fun finishPresses() {
        handler.removeCallbacks(finish)
        val count = presses
        presses = 0
        when (count) {
            1 -> run(settings[Press.ONCE])
            2 -> run(settings[Press.TWICE])
            3 -> run(settings[Press.THREE_TIMES])
        }
    }

    private fun run(action: PressAction) {
        if (player.mediaItemCount == 0) return
        when (action) {
            PressAction.PLAY_PAUSE -> Util.handlePlayPauseButtonAction(player)
            PressAction.NEXT -> player.seekToNext()
            PressAction.PREVIOUS -> player.seekToPrevious()
            PressAction.FORWARD -> player.seekForward()
            PressAction.BACK -> player.seekBack()
            PressAction.SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
            PressAction.NOTHING -> Unit
        }
    }
}
