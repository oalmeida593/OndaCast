package com.example.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.PodcastRepository
import com.example.data.model.EpisodeItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

data class PlaybackUiState(
    val currentEpisode: EpisodeItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerMinutes: Int? = null,
    val sleepTimerRemainingSec: Int? = null,
    val bluetoothAutoResumeEnabled: Boolean = true,
    val keepBackgroundSessionEnabled: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false,
    val errorMessage: String? = null,
)

data class PlaybackOverviewState(
    val currentEpisode: EpisodeItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerMinutes: Int? = null,
    val bluetoothAutoResumeEnabled: Boolean = true,
    val keepBackgroundSessionEnabled: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false,
    val errorMessage: String? = null,
) {
    companion object {
        fun from(state: PlaybackUiState) = PlaybackOverviewState(
            currentEpisode = state.currentEpisode,
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering,
            playbackSpeed = state.playbackSpeed,
            sleepTimerMinutes = state.sleepTimerMinutes,
            bluetoothAutoResumeEnabled = state.bluetoothAutoResumeEnabled,
            keepBackgroundSessionEnabled = state.keepBackgroundSessionEnabled,
            isBatteryOptimizationIgnored = state.isBatteryOptimizationIgnored,
            errorMessage = state.errorMessage,
        )
    }
}

class PlaybackController(
    private val context: Context,
    private val repository: PodcastRepository,
) {
    private val bluetoothStore = BluetoothResumeTracker.PrefsResumeFlagStore(context)
    private val behaviorPrefs = AppBehaviorPreferences(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val audioEffectsManager = AudioEffectsManager.getInstance(context)
    val ambientVolumeController = AmbientVolumeController(
        context = context,
        onApplyPlayerVolume = { targetVolume ->
            scope.launch {
                mediaController?.volume = targetVolume.coerceIn(0f, 1f)
            }
        },
    )
    val carMotionController = CarMotionResumeController(
        context = context,
        onResumePlayback = {
            scope.launch {
                val controller = mediaController
                val state = _playbackState.value
                if (controller != null && controller.mediaItemCount > 0 && !controller.isPlaying) {
                    controller.play()
                } else if (state.currentEpisode != null && !state.isPlaying) {
                    togglePlayPause()
                }
            }
        },
    )
    private val _playbackState = MutableStateFlow(
        PlaybackUiState(
            bluetoothAutoResumeEnabled = bluetoothStore.isAutoResumeEnabled(),
            keepBackgroundSessionEnabled = behaviorPrefs.isKeepBackgroundSessionEnabled(),
            isBatteryOptimizationIgnored = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(context),
        )
    )
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    // Estado de baixa frequência para a interface principal. O ticker de posição
    // continua alimentando o player, mas não invalida a Biblioteca a cada 500 ms.
    val playbackOverviewState: StateFlow<PlaybackOverviewState> = _playbackState
        .map { state -> PlaybackOverviewState.from(state) }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = PlaybackOverviewState.from(_playbackState.value),
        )

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var lastSavedAtMs: Long = 0L
    private var pendingEpisode: EpisodeItem? = null
    private var registeredActiveClient: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
            ambientVolumeController.onPlaybackStateChanged(isPlaying)
            carMotionController.onPlaybackStateChanged(
                playing = isPlaying,
                hasLoadedEpisode = _playbackState.value.currentEpisode != null,
            )
            if (!isPlaying) {
                persistCurrentProgress(completed = false)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val controller = mediaController
            val duration = controller?.duration?.takeIf { it > 0L }
                ?: _playbackState.value.currentEpisode?.durationMs
                ?: 0L
            _playbackState.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = duration,
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                handleEpisodeEnded()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val mediaId = mediaItem?.mediaId ?: return
            if (mediaId == _playbackState.value.currentEpisode?.id) return
            scope.launch {
                val episode = repository.getEpisodeById(mediaId) ?: return@launch
                val controller = mediaController
                _playbackState.update {
                    it.copy(
                        currentEpisode = episode,
                        positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: episode.positionMs,
                        durationMs = controller?.duration?.takeIf { d -> d > 0L } ?: episode.durationMs,
                    )
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Não foi possível reproduzir este áudio. Verifique o arquivo ou a conexão.",
                )
            }
        }
    }

    fun connect() {
        if (!registeredActiveClient) {
            registeredActiveClient = true
            activeUiClients.incrementAndGet()
        }
        if (controllerFuture != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PodcastPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    syncFromController(controller)
                    startProgressTicker()
                    pendingEpisode?.let { queued ->
                        pendingEpisode = null
                        startEpisodePlayback(controller, queued)
                    }
                } catch (_: Exception) {
                    _playbackState.update {
                        it.copy(errorMessage = "Serviço de áudio indisponível no momento.")
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playEpisode(episode: EpisodeItem) {
        val controller = mediaController
        if (controller == null) {
            pendingEpisode = episode
            connect()
            _playbackState.update {
                it.copy(
                    currentEpisode = episode,
                    isBuffering = true,
                    positionMs = episode.positionMs,
                    durationMs = episode.durationMs,
                    errorMessage = null,
                )
            }
            return
        }
        startEpisodePlayback(controller, episode)
    }

    private fun startEpisodePlayback(controller: MediaController, episode: EpisodeItem) {
        if (controller.mediaItemCount > 0) {
            persistCurrentProgress(completed = false)
        }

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

        val mediaItem = MediaItem.Builder()
            .setMediaId(episode.id)
            .setUri(episode.audioUrl)
            .setMediaMetadata(metadata)
            .build()

        // Resume directly from saved position automatically (1s threshold)
        val resumePosition = if (episode.savesPlaybackPosition && !episode.isCompleted && episode.positionMs > 1000L) {
            episode.positionMs
        } else {
            0L
        }

        _playbackState.update {
            it.copy(
                currentEpisode = episode,
                isBuffering = true,
                positionMs = resumePosition,
                durationMs = episode.durationMs,
                errorMessage = null,
            )
        }

        ambientVolumeController.applyNightQuietStartIfNeeded(forceCheck = true)
        controller.setMediaItem(mediaItem, resumePosition)
        controller.setPlaybackSpeed(_playbackState.value.playbackSpeed)
        controller.prepare()
        controller.play()

        if (!episode.isLiveRadio) {
            scope.launch {
                repository.savePlaybackProgress(
                    episode = episode,
                    positionMs = resumePosition,
                    durationMs = episode.durationMs,
                    completed = false,
                )
                repository.removeFromQueue(episode.id)
            }
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        val restored = _playbackState.value.currentEpisode
        if (controller.mediaItemCount == 0 && restored != null) {
            startEpisodePlayback(controller, restored)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            ambientVolumeController.applyNightQuietStartIfNeeded()
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        if (_playbackState.value.currentEpisode?.isLiveRadio == true) return
        val controller = mediaController ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        if (controller.mediaItemCount == 0) {
            val restored = _playbackState.value.currentEpisode ?: return
            startEpisodePlayback(controller, restored.copy(positionMs = clamped, isCompleted = false))
            return
        }
        controller.seekTo(clamped)
        _playbackState.update { it.copy(positionMs = clamped) }
        persistCurrentProgress(completed = false)
    }

    fun skipForward(deltaMs: Long = 30_000L) {
        val controller = mediaController ?: return
        val basePos = if (controller.mediaItemCount == 0) {
            _playbackState.value.positionMs
        } else {
            controller.currentPosition
        }
        val duration = controller.duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
        val target = (basePos + deltaMs).let {
            if (duration > 0L) it.coerceAtMost(duration) else it
        }
        seekTo(target)
    }

    fun skipBackward(deltaMs: Long = 15_000L) {
        val controller = mediaController ?: return
        val basePos = if (controller.mediaItemCount == 0) {
            _playbackState.value.positionMs
        } else {
            controller.currentPosition
        }
        val target = (basePos - deltaMs).coerceAtLeast(0L)
        seekTo(target)
    }

    fun setPlaybackSpeed(speed: Float) {
        mediaController?.setPlaybackSpeed(speed)
        _playbackState.update { it.copy(playbackSpeed = speed) }
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _playbackState.update {
                it.copy(sleepTimerMinutes = null, sleepTimerRemainingSec = null)
            }
            return
        }
        val totalSeconds = minutes * 60
        _playbackState.update {
            it.copy(sleepTimerMinutes = minutes, sleepTimerRemainingSec = totalSeconds)
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining -= 1
                _playbackState.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (remaining <= 0) {
                mediaController?.pause()
                _playbackState.update {
                    it.copy(sleepTimerMinutes = null, sleepTimerRemainingSec = null)
                }
            }
        }
    }

    fun toggleBluetoothAutoResume() {
        val next = !_playbackState.value.bluetoothAutoResumeEnabled
        bluetoothStore.setAutoResumeEnabled(next)
        if (!next) {
            bluetoothStore.setWasInterruptedByDisconnect(false)
        }
        _playbackState.update { it.copy(bluetoothAutoResumeEnabled = next) }
    }

    fun toggleKeepBackgroundSession() {
        val next = !_playbackState.value.keepBackgroundSessionEnabled
        behaviorPrefs.setKeepBackgroundSessionEnabled(next)
        _playbackState.update { it.copy(keepBackgroundSessionEnabled = next) }
    }

    fun refreshBatteryOptimizationStatus() {
        val ignored = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(context)
        _playbackState.update { it.copy(isBatteryOptimizationIgnored = ignored) }
    }

    fun flushProgressSnapshot() {
        persistCurrentProgress(completed = false)
    }

    fun refreshMediaNotification() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) return
        try {
            val intent = Intent(context, PodcastPlaybackService::class.java).apply {
                action = PodcastPlaybackService.ACTION_REFRESH_NOTIFICATION
            }
            context.startService(intent)
        } catch (_: Exception) {
        }
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null &&
                    controller.mediaItemCount > 0 &&
                    _playbackState.value.currentEpisode != null
                ) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L }
                        ?: _playbackState.value.durationMs
                    // So emite estado novo quando o segundo muda (ou play/pause/
                    // duracao): emitir a cada tick recompoe a tela inteira e
                    // trava a rolagem da Biblioteca enquanto toca.
                    val current = _playbackState.value
                    if (pos / 1000L != current.positionMs / 1000L ||
                        dur != current.durationMs ||
                        controller.isPlaying != current.isPlaying
                    ) {
                        _playbackState.update {
                            it.copy(
                                positionMs = pos,
                                durationMs = dur,
                                isPlaying = controller.isPlaying,
                            )
                        }
                        if (controller.isPlaying != current.isPlaying) {
                            ambientVolumeController.onPlaybackStateChanged(controller.isPlaying)
                            carMotionController.onPlaybackStateChanged(
                                playing = controller.isPlaying,
                                hasLoadedEpisode = _playbackState.value.currentEpisode != null,
                            )
                        }
                    }
                    // Salvar progresso escreve no banco e faz todas as listas
                    // observadas emitirem de novo. A cada 15s basta para
                    // retomar; audio curto nem salva posicao.
                    val now = System.currentTimeMillis()
                    if (controller.isPlaying &&
                        _playbackState.value.currentEpisode?.savesPlaybackPosition == true &&
                        now - lastSavedAtMs > 15_000L
                    ) {
                        lastSavedAtMs = now
                        persistCurrentProgress(completed = false)
                    }
                }
                delay(1000L)
            }
        }
    }

    private fun syncFromController(controller: MediaController) {
        val currentId = controller.currentMediaItem?.mediaId
        scope.launch {
            if (currentId != null) {
                val episode = repository.getEpisodeById(currentId) ?: return@launch
                _playbackState.update {
                    it.copy(
                        currentEpisode = episode,
                        isPlaying = controller.isPlaying,
                        positionMs = controller.currentPosition.coerceAtLeast(0L),
                        durationMs = controller.duration.takeIf { d -> d > 0L } ?: episode.durationMs,
                    )
                }
                ambientVolumeController.onPlaybackStateChanged(controller.isPlaying)
                carMotionController.onPlaybackStateChanged(
                    playing = controller.isPlaying,
                    hasLoadedEpisode = true,
                )
            } else {
                // Restore last played audiobook or podcast automatically without user remembering!
                val lastPlayed = repository.getMostRecentPlayedEpisode() ?: return@launch
                _playbackState.update {
                    it.copy(
                        currentEpisode = lastPlayed,
                        isPlaying = false,
                        positionMs = if (lastPlayed.isCompleted || !lastPlayed.savesPlaybackPosition) 0L else lastPlayed.positionMs,
                        durationMs = lastPlayed.durationMs,
                    )
                }
                ambientVolumeController.onPlaybackStateChanged(false)
                carMotionController.onPlaybackStateChanged(
                    playing = false,
                    hasLoadedEpisode = true,
                )
            }
        }
    }

    private fun handleEpisodeEnded() {
        val finished = _playbackState.value.currentEpisode ?: return
        val duration = mediaController?.duration?.takeIf { it > 0L } ?: finished.durationMs
        scope.launch {
            repository.savePlaybackProgress(
                episode = finished,
                positionMs = 0L,
                durationMs = duration,
                completed = true,
            )
            if (finished.isLocal) {
                val nextChapter = repository.getNextLocalTrack(
                    feedUrl = finished.feedUrl,
                    isShortAudio = finished.isShortAudio,
                    currentTrackNumber = finished.trackNumber,
                )
                if (nextChapter != null) {
                    playEpisode(nextChapter.copy(positionMs = 0L, isCompleted = false))
                    return@launch
                }
            }
            val nextInQueue = repository.observeQueuedEpisodes().firstOrNull()?.firstOrNull()
            if (nextInQueue != null && nextInQueue.id != finished.id) {
                playEpisode(nextInQueue)
            } else {
                _playbackState.update {
                    it.copy(isPlaying = false, isBuffering = false, positionMs = duration)
                }
            }
        }
    }

    private fun persistCurrentProgress(completed: Boolean) {
        val episode = _playbackState.value.currentEpisode ?: return
        if (episode.isLiveRadio) return
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) return
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val dur = controller.duration.takeIf { it > 0L } ?: episode.durationMs
        scope.launch {
            repository.savePlaybackProgress(
                episode = episode,
                positionMs = pos,
                durationMs = dur,
                completed = completed,
            )
        }
    }

    fun onAppForegrounded() {
        ambientVolumeController.onAppForegrounded()
        carMotionController.refreshStatus()
    }

    fun onAppBackgrounded() {
        ambientVolumeController.onAppBackgrounded()
    }

    fun release() {
        persistCurrentProgress(completed = false)
        progressJob?.cancel()
        sleepTimerJob?.cancel()
        ambientVolumeController.release()
        carMotionController.release()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        if (registeredActiveClient) {
            registeredActiveClient = false
            activeUiClients.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
        }
    }

    companion object {
        private val activeUiClients = AtomicInteger(0)

        fun hasActiveUiClient(): Boolean = activeUiClients.get() > 0
    }
}
