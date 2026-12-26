package com.petein3d.museauto.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.petein3d.museauto.R
import com.petein3d.museauto.core.AvatarStore
import com.petein3d.museauto.core.MuseController
import com.petein3d.museauto.core.MuseSnapshot
import com.petein3d.museauto.core.MuseState
import com.petein3d.museauto.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Auto MediaBrowserServiceCompat controller ("Muse Voice").
 * Repurposes Android Auto's media player and steering-wheel buttons as eyes-free
 * voice controls for Meta Muse:
 *  - Custom Mic button: Start / End Muse Voice Mode
 *  - Play / Pause (steering wheel): Unmute / Mute microphone
 *  - Custom Bluetooth Audio button: Route / fix Car Bluetooth SCO audio
 *  - Stop: Hang up Muse Voice session
 */
class MuseMediaService : MediaBrowserServiceCompat() {

    private var mediaSession: MediaSessionCompat? = null
    private val silentLoop = SilentAudioLoop()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var artworkBitmap: Bitmap? = null
    private var initFailed = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        runCatching {
            artworkBitmap = AvatarStore.loadAvatarBitmap(this)
            ensureNotificationChannel()

            val session = MediaSessionCompat(this, "MuseAutoMediaSession").apply {
                setCallback(SessionCallback())
                isActive = true
            }
            mediaSession = session
            sessionToken = session.sessionToken

            MuseState.update { it.copy(mediaServiceRunning = true) }
            MuseState.log("MuseMediaService started")

            serviceScope.launch {
                MuseState.snapshot.collectLatest { snap ->
                    syncSessionToState(snap)
                }
            }
        }.onFailure { err ->
            initFailed = true
            MuseState.update { it.copy(mediaServiceRunning = false) }
            MuseState.log("MuseMediaService init error: ${err.javaClass.simpleName}: ${err.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!initFailed) {
            when (intent?.action) {
                ACTION_TOGGLE_VOICE -> MuseController.toggleVoiceMode(this)
                ACTION_TOGGLE_MUTE -> MuseController.toggleMicMute(this)
                ACTION_END_VOICE -> MuseController.endVoiceMode(this)
                ACTION_ROUTE_AUDIO -> MuseController.refreshCarAudioRoute(this)
                ACTION_REFRESH_ART -> refreshArtworkInternal()
            }
        }
        return START_STICKY
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        val extras = Bundle().apply {
            putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
        }
        return BrowserRoot(MEDIA_ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        if (parentId != MEDIA_ROOT_ID) {
            result.sendResult(mutableListOf())
            return
        }

        val items = mutableListOf(
            buildPlayableItem(
                id = MEDIA_ITEM_VOICE,
                title = "Muse Voice Mode",
                subtitle = "Mic = Start/End · Play/Pause = Live/Muted"
            ),
            buildPlayableItem(
                id = MEDIA_ITEM_AUDIO_FIX,
                title = "Fix Car Audio (BT SCO)",
                subtitle = "Route Muse voice to vehicle Bluetooth mic"
            ),
            buildPlayableItem(
                id = MEDIA_ITEM_HANGUP,
                title = "Hang Up Muse",
                subtitle = "End active Muse Voice session"
            )
        )
        result.sendResult(items)
    }

    override fun onDestroy() {
        silentLoop.stop()
        serviceScope.cancel()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        if (instance === this) instance = null
        MuseState.update { it.copy(mediaServiceRunning = false) }
        MuseState.log("MuseMediaService stopped")
        super.onDestroy()
    }

    private fun buildPlayableItem(
        id: String,
        title: String,
        subtitle: String
    ): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconBitmap(artworkBitmap)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }

    private fun syncSessionToState(snap: MuseSnapshot) {
        val session = mediaSession ?: return
        runCatching {
            val title = when {
                snap.voiceActive && snap.micMuted -> "Muse Voice Mode (Muted)"
                snap.voiceActive -> "Muse Voice Mode (Live)"
                else -> "Muse Voice Mode"
            }
            val artist = when {
                snap.voiceActive -> "Mic = Hang Up · Play/Pause = Live/Mute · ${snap.audioRouteLabel}"
                else -> "Tap Mic to Talk · Play/Pause = Live/Mute"
            }

            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, MEDIA_ITEM_VOICE)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Muse Auto")
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artworkBitmap)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, artworkBitmap)
                .build()
            session.setMetadata(metadata)

            val playbackStateCode = if (snap.micMuted) {
                PlaybackStateCompat.STATE_PAUSED
            } else {
                PlaybackStateCompat.STATE_PLAYING
            }

            val toggleAction = PlaybackStateCompat.CustomAction.Builder(
                ACTION_TOGGLE_VOICE,
                if (snap.voiceActive) "Hang Up" else "Talk to Muse",
                if (snap.voiceActive) R.drawable.ic_call_end else R.drawable.ic_mic
            ).build()

            val audioFixAction = PlaybackStateCompat.CustomAction.Builder(
                ACTION_ROUTE_AUDIO,
                "Car Audio",
                R.drawable.ic_bluetooth_audio
            ).build()

            val hangupAction = PlaybackStateCompat.CustomAction.Builder(
                ACTION_END_VOICE,
                "End Session",
                R.drawable.ic_call_end
            ).build()

            val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID

            val state = PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playbackStateCode, 0L, 1.0f)
                .addCustomAction(toggleAction)
                .addCustomAction(audioFixAction)
                .addCustomAction(hangupAction)
                .build()
            session.setPlaybackState(state)

            postPhoneNotification(session, snap, title, artist)
        }.onFailure { err ->
            MuseState.log("MediaSession sync error: ${err.message}")
        }
    }

    private fun refreshArtworkInternal() {
        artworkBitmap = AvatarStore.loadAvatarBitmap(this)
        syncSessionToState(MuseState.snapshot.value)
        notifyChildrenChanged(MEDIA_ROOT_ID)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Muse Auto Controls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Quick Talk, Mute, and Hang Up controls for Meta Muse"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postPhoneNotification(
        session: MediaSessionCompat,
        snap: MuseSnapshot,
        title: String,
        subtitle: String
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            val openAppIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val talkPi = serviceActionPendingIntent(ACTION_TOGGLE_VOICE, 1)
            val mutePi = serviceActionPendingIntent(ACTION_TOGGLE_MUTE, 2)
            val endPi = serviceActionPendingIntent(ACTION_END_VOICE, 3)

            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic)
                .setLargeIcon(artworkBitmap)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setContentIntent(openAppIntent)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(snap.voiceActive)
                .addAction(
                    if (snap.voiceActive) R.drawable.ic_call_end else R.drawable.ic_mic,
                    if (snap.voiceActive) "Hang Up" else "Talk",
                    talkPi
                )
                .addAction(
                    if (snap.micMuted) R.drawable.ic_mic else R.drawable.ic_mic_off,
                    if (snap.micMuted) "Unmute" else "Mute",
                    mutePi
                )
                .addAction(
                    R.drawable.ic_call_end,
                    "End",
                    endPi
                )
                .setStyle(
                    MediaStyle()
                        .setMediaSession(session.sessionToken)
                        .setShowActionsInCompactView(0, 1, 2)
                )
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MuseMediaService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private inner class SessionCallback : MediaSessionCompat.Callback() {
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            silentLoop.start()
            when (mediaId) {
                MEDIA_ITEM_VOICE -> MuseController.toggleVoiceMode(this@MuseMediaService)
                MEDIA_ITEM_AUDIO_FIX -> MuseController.refreshCarAudioRoute(this@MuseMediaService)
                MEDIA_ITEM_HANGUP -> MuseController.endVoiceMode(this@MuseMediaService)
                else -> MuseController.toggleVoiceMode(this@MuseMediaService)
            }
        }

        override fun onPlay() {
            silentLoop.start()
            MuseController.setMicMuted(this@MuseMediaService, false)
        }

        override fun onPause() {
            MuseController.setMicMuted(this@MuseMediaService, true)
        }

        override fun onStop() {
            silentLoop.stop()
            MuseController.endVoiceMode(this@MuseMediaService)
        }

        override fun onCustomAction(action: String?, extras: Bundle?) {
            when (action) {
                ACTION_TOGGLE_VOICE -> {
                    silentLoop.start()
                    MuseController.toggleVoiceMode(this@MuseMediaService)
                }
                ACTION_ROUTE_AUDIO -> MuseController.refreshCarAudioRoute(this@MuseMediaService)
                ACTION_END_VOICE -> {
                    silentLoop.stop()
                    MuseController.endVoiceMode(this@MuseMediaService)
                }
            }
        }
    }

    companion object {
        const val MEDIA_ROOT_ID = "muse_auto_root"
        const val MEDIA_ITEM_VOICE = "muse_voice_mode"
        const val MEDIA_ITEM_AUDIO_FIX = "muse_audio_fix"
        const val MEDIA_ITEM_HANGUP = "muse_hangup"

        const val ACTION_TOGGLE_VOICE = "com.petein3d.museauto.ACTION_TOGGLE_VOICE"
        const val ACTION_TOGGLE_MUTE = "com.petein3d.museauto.ACTION_TOGGLE_MUTE"
        const val ACTION_END_VOICE = "com.petein3d.museauto.ACTION_END_VOICE"
        const val ACTION_ROUTE_AUDIO = "com.petein3d.museauto.ACTION_ROUTE_AUDIO"
        const val ACTION_REFRESH_ART = "com.petein3d.museauto.ACTION_REFRESH_ART"

        private const val CHANNEL_ID = "muse_auto_media_controls"
        private const val NOTIFICATION_ID = 4102

        @Volatile
        private var instance: MuseMediaService? = null

        fun ensureStarted(context: Context) {
            runCatching {
                context.applicationContext.startService(
                    Intent(context.applicationContext, MuseMediaService::class.java)
                )
            }.onFailure { err ->
                MuseState.log("Deferred MuseMediaService start: ${err.message}")
            }
        }

        fun refreshArtwork(context: Context) {
            instance?.refreshArtworkInternal() ?: runCatching {
                val intent = Intent(context.applicationContext, MuseMediaService::class.java)
                    .setAction(ACTION_REFRESH_ART)
                context.applicationContext.startService(intent)
            }
        }
    }
}
