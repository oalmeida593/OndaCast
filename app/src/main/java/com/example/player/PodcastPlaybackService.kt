package com.example.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R
import com.example.data.PodcastRepository
import com.example.data.local.PodcastDatabase
import com.example.data.model.EpisodeItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class PodcastPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private lateinit var bluetoothResumeTracker: BluetoothResumeTracker
    private lateinit var behaviorPrefs: AppBehaviorPreferences
    private lateinit var repository: PodcastRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var serviceProgressJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingBluetoothResumeRunnable: Runnable? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                bluetoothResumeTracker.onPlaybackStarted()
                startServiceProgressSaver()
            } else {
                bluetoothResumeTracker.onPlaybackStoppedMomentarily()
                stopServiceProgressSaver()
                persistCurrentPlayerProgress(completed = false)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> {
                        bluetoothResumeTracker.onPausedByAudioBecomingNoisy()
                    }
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> {
                        cancelPendingBluetoothResume()
                        bluetoothResumeTracker.onPausedByUser()
                    }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                cancelPendingBluetoothResume()
                bluetoothResumeTracker.onPlaybackEnded()
                stopServiceProgressSaver()
                if (!PlaybackController.hasActiveUiClient()) {
                    handleBackgroundEpisodeEnded()
                }
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (addedDevices.any { isBluetoothMediaSink(it) }) {
                scheduleBluetoothResumeCheck()
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (removedDevices.any { isBluetoothMediaSink(it) }) {
                cancelPendingBluetoothResume()
                val player = mediaSession?.player
                val isPlayingNow = player?.isPlaying == true
                bluetoothResumeTracker.onBluetoothAudioDisconnected(isCurrentlyPlaying = isPlayingNow)
                if (isPlayingNow) {
                    player.pause()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensurePlaybackNotificationChannel()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(PLAYBACK_NOTIFICATION_ID)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.playback_notification_channel_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_notification_ondacast)
            }
        setMediaNotificationProvider(notificationProvider)

        behaviorPrefs = AppBehaviorPreferences(this)
        repository = PodcastRepository(
            applicationContext,
            PodcastDatabase.getInstance(applicationContext).podcastDao(),
        )
        bluetoothResumeTracker = BluetoothResumeTracker(
            BluetoothResumeTracker.PrefsResumeFlagStore(this)
        )

        val audioEffectsManager = AudioEffectsManager.getInstance(applicationContext)
        val surroundProcessor = Surround71AudioProcessor(
            configProvider = { audioEffectsManager.currentConfig },
        )
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(surroundProcessor))
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(15_000L)
            .setSeekForwardIncrementMs(30_000L)
            .build()

        player.skipSilenceEnabled = audioEffectsManager.currentConfig.skipSilenceEnabled
        player.addListener(playerListener)

        serviceScope.launch {
            audioEffectsManager.uiState
                .map { it.config.skipSilenceEnabled }
                .distinctUntilChanged()
                .collect { skipSilence ->
                    player.skipSilenceEnabled = skipSilence
                }
        }

        val openPlayerIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOW_PLAYING, true)
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()

        audioManager = getSystemService(AudioManager::class.java)
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH_NOTIFICATION) {
            val session = mediaSession
            if (session != null && session.player.mediaItemCount > 0) {
                onUpdateNotification(session, session.player.playWhenReady)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun startServiceProgressSaver() {
        if (serviceProgressJob?.isActive == true) return
        serviceProgressJob = serviceScope.launch {
            while (isActive) {
                delay(15_000L)
                val player = mediaSession?.player
                if (player != null && player.isPlaying && !PlaybackController.hasActiveUiClient()) {
                    persistCurrentPlayerProgress(completed = false)
                }
            }
        }
    }

    private fun stopServiceProgressSaver() {
        serviceProgressJob?.cancel()
        serviceProgressJob = null
    }

    private fun persistCurrentPlayerProgress(completed: Boolean) {
        val player = mediaSession?.player ?: return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it > 0L } ?: 0L
        serviceScope.launch {
            val episode = repository.getEpisodeById(mediaId) ?: return@launch
            repository.savePlaybackProgress(
                episode = episode,
                positionMs = if (completed) 0L else pos,
                durationMs = if (dur > 0L) dur else episode.durationMs,
                completed = completed,
            )
        }
    }

    private fun handleBackgroundEpisodeEnded() {
        val player = mediaSession?.player ?: return
        val finishedId = player.currentMediaItem?.mediaId ?: return
        val currentDuration = player.duration.takeIf { it > 0L } ?: 0L

        serviceScope.launch {
            val finished = repository.getEpisodeById(finishedId) ?: return@launch
            val resolvedDuration = if (currentDuration > 0L) currentDuration else finished.durationMs
            repository.savePlaybackProgress(
                episode = finished,
                positionMs = 0L,
                durationMs = resolvedDuration,
                completed = true,
            )

            val nextItem: EpisodeItem? = if (finished.isLocal) {
                repository.getNextLocalTrack(
                    feedUrl = finished.feedUrl,
                    isShortAudio = finished.isShortAudio,
                    currentTrackNumber = finished.trackNumber,
                )?.copy(positionMs = 0L, isCompleted = false)
            } else {
                null
            } ?: repository.observeQueuedEpisodes().firstOrNull()?.firstOrNull()
                ?.takeIf { it.id != finished.id }

            if (nextItem != null) {
                val mediaItem = buildMediaItem(nextItem)
                val startPos = if (nextItem.savesPlaybackPosition && !nextItem.isCompleted && nextItem.positionMs > 1000L) {
                    nextItem.positionMs
                } else {
                    0L
                }
                player.setMediaItem(mediaItem, startPos)
                player.prepare()
                player.play()
                repository.savePlaybackProgress(
                    episode = nextItem,
                    positionMs = startPos,
                    durationMs = nextItem.durationMs,
                    completed = false,
                )
                repository.removeFromQueue(nextItem.id)
            }
        }
    }

    private fun buildMediaItem(episode: EpisodeItem): MediaItem {
        val artworkUri = episode.effectiveArtworkUrl.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        val metadata = MediaMetadata.Builder()
            .setTitle(episode.title)
            .setDisplayTitle(episode.title)
            .setSubtitle(episode.podcastTitle)
            .setArtist(episode.podcastTitle)
            .setAlbumTitle(episode.podcastTitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply {
                if (artworkUri != null) setArtworkUri(artworkUri)
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(episode.id)
            .setUri(episode.audioUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun ensurePlaybackNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(PLAYBACK_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    PLAYBACK_CHANNEL_ID,
                    getString(R.string.playback_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.playback_notification_channel_name)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun scheduleBluetoothResumeCheck() {
        cancelPendingBluetoothResume()
        if (!bluetoothResumeTracker.shouldResumeOnBluetoothConnect) return

        val runnable = Runnable {
            val player = mediaSession?.player ?: return@Runnable
            val shouldResume = bluetoothResumeTracker.consumeResumeIfEligible(
                hasMediaItem = player.mediaItemCount > 0,
                isCurrentlyPlaying = player.isPlaying,
                isEnded = player.playbackState == Player.STATE_ENDED,
            )
            if (shouldResume) {
                player.play()
            }
        }
        pendingBluetoothResumeRunnable = runnable
        // Small delay so the Bluetooth A2DP/LE Audio route finishes stabilizing
        mainHandler.postDelayed(runnable, 450L)
    }

    private fun cancelPendingBluetoothResume() {
        pendingBluetoothResumeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingBluetoothResumeRunnable = null
    }

    private fun isBluetoothMediaSink(device: AudioDeviceInfo): Boolean {
        if (!device.isSink) return false
        return when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
            else -> {
                val isHearingAid = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    device.type == AudioDeviceInfo.TYPE_HEARING_AID
                val isBleAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                isHearingAid || isBleAudio
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val keepSession = behaviorPrefs.isKeepBackgroundSessionEnabled()
        val hasLoadedAudio = player != null && player.mediaItemCount > 0
        val isPlayingNow = player?.playWhenReady == true

        if (isPlayingNow || (keepSession && hasLoadedAudio)) {
            // Keep foreground/media session intact so playback or paused notification survives task swipe
            persistCurrentPlayerProgress(completed = false)
            return
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopServiceProgressSaver()
        persistCurrentPlayerProgress(completed = false)
        cancelPendingBluetoothResume()
        audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "ondacast_playback_channel"
        const val PLAYBACK_NOTIFICATION_ID = 1001
        const val EXTRA_OPEN_NOW_PLAYING = "extra_open_now_playing"
        const val ACTION_REFRESH_NOTIFICATION = "com.example.player.ACTION_REFRESH_NOTIFICATION"
    }
}
