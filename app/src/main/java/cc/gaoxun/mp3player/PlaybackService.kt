package cc.gaoxun.mp3player

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Plays in the background; Media3 adds the notification, lock-screen controls and earphone buttons. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var earphoneButtons: EarphoneButtons? = null
    private var failures = 0
    private val handler = Handler(Looper.getMainLooper())
    private val sleep = Runnable {
        session?.player?.pause()
        SleepTimer.set(0)
    }
    private lateinit var settings: Settings
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applySettings() }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) return
                failures = 0
                if (SleepTimer.left == 0L) SleepTimer.set(0) // ran out while paused
                scheduleSleep()
            }

            override fun onPlayerError(error: PlaybackException) {
                // Skip a song that can't be played, until every song in the queue has failed in a row.
                if (++failures < player.mediaItemCount && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                }
            }
        })
        val buttons = EarphoneButtons(player, PressSettings(this))
        earphoneButtons = buttons
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // Controllers in other apps send songs without their URI.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.mapNotNull { item ->
                        if (item.localConfiguration != null) item
                        else item.mediaId.toLongOrNull()?.let { item.buildUpon().setUri(songUri(it)).build() }
                    }.toMutableList()
                )

                @OptIn(UnstableApi::class)
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent,
                ) = buttons.onMediaButton(intent)
            })
            .build()
        settings = Settings(this)
        applySettings()
        settings.prefs.registerOnSharedPreferenceChangeListener(settingsListener)
        SleepTimer.onChange = ::scheduleSleep
        scheduleSleep()
    }

    @OptIn(UnstableApi::class)
    private fun applySettings() {
        val player = session?.player as? ExoPlayer ?: return
        player.setPlaybackSpeed(settings.speed)
        player.skipSilenceEnabled = settings.skipSilence
        player.setHandleAudioBecomingNoisy(settings.pauseOnDisconnect)
    }

    private fun scheduleSleep() {
        handler.removeCallbacks(sleep)
        SleepTimer.left?.let { handler.postDelayed(sleep, it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(settingsListener)
        SleepTimer.onChange = null
        handler.removeCallbacks(sleep)
        earphoneButtons?.release()
        earphoneButtons = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
