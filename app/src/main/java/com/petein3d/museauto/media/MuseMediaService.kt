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
import com.petein3d.museauto.core.AiAgent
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
 * Android Auto MediaBrowserServiceCompat controller ("AI Voice Auto").
 * Repurposes Android Auto's media player and steering-wheel buttons as eyes-free
 * controls across Meta Muse, Google Antigravity, Claude, and Gemini Live:
 *  - Skip Next / Previous (steering wheel): Switch AI (Muse ↔ Antigravity ↔ Claude ↔ Gemini)
 *  - Custom Mic button: Start / Hang Up voice mode for the selected AI
 *  - Play / Pause (steering wheel): Unmute / Mute microphone
 *  - Custom Bluetooth Audio button: Route / fix Car Bluetooth SCO audio
 *  - Stop: Hang up the active AI voice session
 */
class MuseMediaService : MediaBrowserServiceCompat() {

    private var mediaSession: MediaSessionCompat? = null
    private val silentLoop = SilentAudioLoop()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val artworkCache = mutableMapOf<AiAgent, Bitmap>()
    private var initFailed = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        runCatching {
            reloadArtworkCache()
            ensureNotificationChannel()

            val session = MediaSessionCompat(this, "MuseAutoMediaSession").apply {
                setCallback(SessionCallback())
                isActive = true
            }
            mediaSession = session
            sessionToken = session.sessionToken

            MuseState.refreshPackageStatus(this)
            MuseState.update { it.copy(mediaServiceRunning = true) }
            MuseState.log("MuseMediaService started (Multi-AI mode)")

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
                ACTION_NEXT_AGENT -> MuseController.cycleAgent(this, forward = true)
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

        val snap = MuseState.snapshot.value
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()

        for (agent in AiAgent.entries) {
            val statusSuffix = when {
                snap.activeVoiceAgent == agent -> "Active · Tap to Hang Up"
                snap.isInstalled(agent) -> "Tap to Start Voice · Skip = Switch AI"
                else -> "Not Installed"
            }
            items.add(
                buildPlayableItem(
                    id = mediaIdFor(agent),
                    title = "${agent.displayName} — Voice",
                    subtitle = statusSuffix,
                    artwork = artworkFor(agent)
                )
            )
        }

        items.add(
            buildPlayableItem(
                id = MEDIA_ITEM_AUDIO_FIX,
                title = "Fix Car Audio (BT SCO)",
                subtitle = "Route voice to vehicle Bluetooth mic",
                artwork = artworkFor(snap.selectedAgent)
            )
        )

        items.add(
            buildPlayableItem(
                id = MEDIA_ITEM_HANGUP,
                title = "Hang Up Active AI",
                subtitle = "End current voice session",
                artwork = artworkFor(snap.selectedAgent)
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

    private fun reloadArtworkCache() {
        artworkCache.clear()
        for (agent in AiAgent.entries) {
            artworkCache[agent] = AvatarStore.loadAvatarBitmap(this, agent)
        }
    }

    private fun artworkFor(agent: AiAgent): Bitmap =
        artworkCache[agent] ?: AvatarStore.loadAvatarBitmap(this, agent).also {
            artworkCache[agent] = it
        }

    private fun buildPlayableItem(
        id: String,
        title: String,
        subtitle: String,
        artwork: Bitmap
    ): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconBitmap(artwork)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }

    private fun syncSessionToState(snap: MuseSnapshot) {
        val session = mediaSession ?: return
        runCatching {
            val agent = snap.activeVoiceAgent ?: snap.selectedAgent
            val art = artworkFor(agent)
            val isLive = snap.activeVoiceAgent == agent

            val title = when {
                isLive && snap.micMuted -> "${agent.displayName} (Muted)"
                isLive -> "${agent.displayName} (Live)"
                else -> "${agent.displayName} — Voice"
            }
            val artist = when {
                isLive -> "Mic = Hang Up · Skip = Switch AI · ${snap.audioRouteLabel}"
                else -> "Tap Mic to Talk · Skip = Switch AI · Play/Pause = Mute"
            }

            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, mediaIdFor(agent))
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "AI Voice Auto")
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
                .build()
            session.setMetadata(metadata)

            val playbackStateCode = if (snap.micMuted) {
                PlaybackStateCompat.STATE_PAUSED
            } else {
                PlaybackStateCompat.STATE_PLAYING
            }

            val toggleAction = PlaybackStateCompat.CustomAction.Builder(
                ACTION_TOGGLE_VOICE,
                if (isLive) "Hang Up ${agent.shortName}" else "Talk to ${agent.shortName}",
                if (isLive) R.drawable.ic_call_end else R.drawable.ic_mic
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
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID

            val state = PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playbackStateCode, 0L, 1.0f)
                .addCustomAction(toggleAction)
                .addCustomAction(audioFixAction)
                .addCustomAction(hangupAction)
                .build()
            session.setPlaybackState(state)

            postPhoneNotification(session, snap, agent, title, artist, art)
        }.onFailure { err ->
            MuseState.log("MediaSession sync error: ${err.message}")
        }
    }

    private fun refreshArtworkInternal() {
        reloadArtworkCache()
        syncSessionToState(MuseState.snapshot.value)
        notifyChildrenChanged(MEDIA_ROOT_ID)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI Voice Auto Controls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Quick Talk, Switch AI, Mute, and Hang Up controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postPhoneNotification(
        session: MediaSessionCompat,
        snap: MuseSnapshot,
        agent: AiAgent,
        title: String,
        subtitle: String,
        art: Bitmap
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
            val switchPi = serviceActionPendingIntent(ACTION_NEXT_AGENT, 2)
            val mutePi = serviceActionPendingIntent(ACTION_TOGGLE_MUTE, 3)

            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(agent.iconRes)
                .setLargeIcon(art)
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
                    R.drawable.ic_muse_spark,
                    "Next AI",
                    switchPi
                )
                .addAction(
                    if (snap.micMuted) R.drawable.ic_mic else R.drawable.ic_mic_off,
                    if (snap.micMuted) "Unmute" else "Mute",
                    mutePi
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
                MEDIA_ITEM_AUDIO_FIX -> MuseController.refreshCarAudioRoute(this@MuseMediaService)
                MEDIA_ITEM_HANGUP -> MuseController.endVoiceMode(this@MuseMediaService)
                else -> {
                    val agent = agentFromMediaId(mediaId) ?: MuseState.snapshot.value.selectedAgent
                    MuseController.toggleVoiceMode(this@MuseMediaService, agent)
                }
            }
        }

        override fun onPlay() {
            silentLoop.start()
            MuseController.setMicMuted(this@MuseMediaService, false)
        }

        override fun onPause() {
            MuseController.setMicMuted(this@MuseMediaService, true)
        }

        override fun onSkipToNext() {
            MuseController.cycleAgent(this@MuseMediaService, forward = true)
        }

        override fun onSkipToPrevious() {
            MuseController.cycleAgent(this@MuseMediaService, forward = false)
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
        const val MEDIA_ITEM_PREFIX = "ai_agent_"
        const val MEDIA_ITEM_AUDIO_FIX = "muse_audio_fix"
        const val MEDIA_ITEM_HANGUP = "muse_hangup"

        const val ACTION_TOGGLE_VOICE = "com.petein3d.museauto.ACTION_TOGGLE_VOICE"
        const val ACTION_TOGGLE_MUTE = "com.petein3d.museauto.ACTION_TOGGLE_MUTE"
        const val ACTION_END_VOICE = "com.petein3d.museauto.ACTION_END_VOICE"
        const val ACTION_ROUTE_AUDIO = "com.petein3d.museauto.ACTION_ROUTE_AUDIO"
        const val ACTION_NEXT_AGENT = "com.petein3d.museauto.ACTION_NEXT_AGENT"
        const val ACTION_REFRESH_ART = "com.petein3d.museauto.ACTION_REFRESH_ART"

        private const val CHANNEL_ID = "muse_auto_media_controls"
        private const val NOTIFICATION_ID = 4102

        @Volatile
        private var instance: MuseMediaService? = null

        fun mediaIdFor(agent: AiAgent): String = "$MEDIA_ITEM_PREFIX${agent.id}"

        fun agentFromMediaId(mediaId: String?): AiAgent? {
            if (mediaId == null || !mediaId.startsWith(MEDIA_ITEM_PREFIX)) return null
            return AiAgent.fromId(mediaId.removePrefix(MEDIA_ITEM_PREFIX))
        }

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
