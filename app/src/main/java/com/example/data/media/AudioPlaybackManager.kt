package com.example.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.os.Build
import android.os.Bundle
import java.io.ByteArrayOutputStream
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.model.FileItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AudioRepeatMode(val label: String, val playerMode: Int) {
    OFF("Off", Player.REPEAT_MODE_OFF),
    ALL("All", Player.REPEAT_MODE_ALL),
    ONE("One", Player.REPEAT_MODE_ONE)
}

data class AudioPlayerUiState(
    val queue: List<FileItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMillis: Long = 0L,
    val durationMillis: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val currentMetadata: AudioTrackMetadata? = null,
    val playerTechnicalInfo: Map<String, String> = emptyMap(),
    val errorMessage: String? = null,
    val selectedOutputId: Int? = null,
    val isExpanded: Boolean = false
) {
    val currentTrack: FileItem? get() = queue.getOrNull(currentIndex)
}

@OptIn(UnstableApi::class)
class AudioPlaybackManager(
    private val context: Context,
    private val onSavePlaybackPosition: (FileItem, Long, Long) -> Unit,
    private val onLoadSavedPosition: suspend (String) -> Long
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(AudioPlayerUiState())
    val state: StateFlow<AudioPlayerUiState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var pendingStartAction: ((Player) -> Unit)? = null

    init {
        MediaPlaybackCoordinator.registerAudioPauseHandler {
            controller?.pause()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
            }
            _state.update { it.copy(isPlaying = isPlaying) }
            syncPositionSnapshot()
            updateProgressPollingState()
            syncTechnicalInfo()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val activePlayer = controller ?: return
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMillis = activePlayer.duration.coerceAtLeast(it.currentTrack?.durationMillis ?: 0L)
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                _state.value.currentTrack?.let { track ->
                    val dur = activePlayer.duration.coerceAtLeast(track.durationMillis)
                    if (dur > 0L) onSavePlaybackPosition(track, dur, dur)
                }
            }
            syncPositionSnapshot()
            updateProgressPollingState()
            syncTechnicalInfo()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val activePlayer = controller ?: return
            val previousTrack = _state.value.currentTrack
            if (previousTrack != null) {
                onSavePlaybackPosition(previousTrack, _state.value.positionMillis, _state.value.durationMillis)
            }
            val newIdx = activePlayer.currentMediaItemIndex
            _state.update {
                it.copy(
                    currentIndex = newIdx,
                    positionMillis = 0L,
                    durationMillis = it.queue.getOrNull(newIdx)?.durationMillis ?: 0L,
                    errorMessage = null
                )
            }
            refreshMetadataForCurrent()
        }

        override fun onTracksChanged(tracks: Tracks) {
            syncTechnicalInfo()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.localizedMessage ?: "Audio decoder could not play this file."
                )
            }
        }
    }

    private fun ensureController(onReady: (Player) -> Unit) {
        val existing = controller
        if (existing != null) {
            onReady(existing)
            return
        }
        pendingStartAction = onReady
        if (controllerFuture != null) return

        val token = SessionToken(appContext, ComponentName(appContext, SyldeAudioService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching {
                val ctrl = future.get()
                controller = ctrl
                ctrl.addListener(playerListener)
                syncPositionSnapshot()
                updateProgressPollingState()
                pendingStartAction?.invoke(ctrl)
                pendingStartAction = null
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.localizedMessage ?: "Audio service unavailable") }
            }
        }, { runnable -> if (scope.isActive) scope.launch { runnable.run() } })
    }

    private fun syncPositionSnapshot() {
        val p = controller ?: return
        val pos = p.currentPosition.coerceAtLeast(0L)
        val dur = p.duration.coerceAtLeast(_state.value.currentTrack?.durationMillis ?: 0L)
        _state.update { it.copy(positionMillis = pos, durationMillis = dur) }
    }

    private fun updateProgressPollingState() {
        val p = controller
        val shouldPoll = p != null && (p.isPlaying || p.playbackState == Player.STATE_BUFFERING)
        if (!shouldPoll) {
            progressJob?.cancel()
            progressJob = null
            return
        }
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val active = controller
                if (active == null || (!active.isPlaying && active.playbackState != Player.STATE_BUFFERING)) {
                    syncPositionSnapshot()
                    break
                }
                syncPositionSnapshot()
                delay(250L)
            }
        }
    }

    fun playQueue(items: List<FileItem>, startIndex: Int, expandPlayer: Boolean = true, resumeIfSaved: Boolean = true) {
        if (items.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, items.lastIndex)
        val targetTrack = items[safeIdx]

        // Save position of previous track
        _state.value.currentTrack?.let { prev ->
            onSavePlaybackPosition(prev, _state.value.positionMillis, _state.value.durationMillis)
        }

        _state.update {
            it.copy(
                queue = items,
                currentIndex = safeIdx,
                errorMessage = null,
                isExpanded = expandPlayer
            )
        }
        refreshMetadataForCurrent()

        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        scope.launch {
            val savedPos = if (resumeIfSaved) onLoadSavedPosition(targetTrack.uri.toString()) else 0L
            ensureController { p ->
                val mediaItems = items.map { toMediaItem(it) }
                p.setMediaItems(mediaItems, safeIdx, savedPos.coerceAtLeast(0L))
                p.playbackParameters = PlaybackParameters(_state.value.playbackSpeed)
                p.repeatMode = _state.value.repeatMode.playerMode
                p.shuffleModeEnabled = _state.value.shuffleEnabled
                p.prepare()
                p.play()
            }
        }
    }

    fun addToQueue(item: FileItem) {
        val currentQueue = _state.value.queue
        if (currentQueue.isEmpty()) {
            playQueue(listOf(item), 0, expandPlayer = false)
            return
        }
        val updated = currentQueue + item
        _state.update { it.copy(queue = updated) }
        controller?.addMediaItem(toMediaItem(item))
    }

    fun jumpToQueueIndex(index: Int) {
        val queue = _state.value.queue
        if (index !in queue.indices) return
        _state.update { it.copy(currentIndex = index, errorMessage = null) }
        controller?.seekToDefaultPosition(index)
        controller?.play()
        refreshMetadataForCurrent()
    }

    fun removeFromQueue(index: Int) {
        val queue = _state.value.queue.toMutableList()
        if (index !in queue.indices) return
        queue.removeAt(index)
        controller?.removeMediaItem(index)
        if (queue.isEmpty()) {
            stopAndDismiss()
        } else {
            val nextIdx = (controller?.currentMediaItemIndex ?: 0).coerceIn(0, queue.lastIndex)
            _state.update { it.copy(queue = queue, currentIndex = nextIdx) }
            refreshMetadataForCurrent()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val queue = _state.value.queue.toMutableList()
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        val item = queue.removeAt(fromIndex)
        queue.add(toIndex, item)
        controller?.moveMediaItem(fromIndex, toIndex)
        val cur = controller?.currentMediaItemIndex ?: _state.value.currentIndex
        _state.update { it.copy(queue = queue, currentIndex = cur) }
    }

    fun togglePlayPause() {
        val p = controller ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMillis = positionMs.coerceAtLeast(0L)) }
    }

    fun seekBy(deltaMs: Long) {
        val p = controller ?: return
        val next = (p.currentPosition + deltaMs).coerceIn(0L, p.duration.coerceAtLeast(0L))
        p.seekTo(next)
        _state.update { it.copy(positionMillis = next) }
    }

    fun nextTrack() {
        val p = controller ?: return
        if (p.hasNextMediaItem()) p.seekToNextMediaItem()
    }

    fun previousTrack() {
        val p = controller ?: return
        if (p.currentPosition > 3000L) {
            p.seekTo(0L)
        } else if (p.hasPreviousMediaItem()) {
            p.seekToPreviousMediaItem()
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        _state.update { it.copy(playbackSpeed = clamped) }
        controller?.playbackParameters = PlaybackParameters(clamped)
    }

    fun cycleRepeatMode() {
        val modes = AudioRepeatMode.entries
        val next = modes[(modes.indexOf(_state.value.repeatMode) + 1) % modes.size]
        _state.update { it.copy(repeatMode = next) }
        controller?.repeatMode = next.playerMode
    }

    fun toggleShuffle() {
        val next = !_state.value.shuffleEnabled
        _state.update { it.copy(shuffleEnabled = next) }
        controller?.shuffleModeEnabled = next
    }

    fun setExpanded(expanded: Boolean) {
        _state.update { it.copy(isExpanded = expanded) }
    }

    fun setPreferredAudioDevice(device: AudioDeviceInfo?): Boolean {
        _state.update { it.copy(selectedOutputId = device?.id) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val args = Bundle().apply {
                putInt(SyldeAudioService.EXTRA_DEVICE_ID, device?.id ?: -1)
            }
            controller?.sendCustomCommand(
                SessionCommand(SyldeAudioService.ACTION_SET_OUTPUT_DEVICE, Bundle.EMPTY),
                args
            )
            return true
        }
        return false
    }

    fun pauseIfBackgroundDisabled(backgroundAudioEnabled: Boolean) {
        if (!backgroundAudioEnabled) {
            controller?.pause()
        }
    }

    fun stopAndDismiss() {
        progressJob?.cancel()
        progressJob = null
        _state.value.currentTrack?.let { prev ->
            onSavePlaybackPosition(prev, _state.value.positionMillis, _state.value.durationMillis)
        }
        controller?.stop()
        controller?.clearMediaItems()
        MediaPlaybackCoordinator.releaseOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        _state.value = AudioPlayerUiState()
    }

    fun release() {
        progressJob?.cancel()
        progressJob = null
        pendingStartAction = null
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        scope.cancel()
    }

    private fun refreshMetadataForCurrent() {
        val track = _state.value.currentTrack ?: return
        scope.launch {
            val meta = AudioMetadataExtractor.extract(appContext, track.uri, track.name)
            if (_state.value.currentTrack?.uri == track.uri) {
                _state.update { it.copy(currentMetadata = meta) }
                pushMetadataToActiveSession(track, meta)
                syncTechnicalInfo()
            }
        }
    }

    private fun pushMetadataToActiveSession(track: FileItem, meta: AudioTrackMetadata) {
        val p = controller ?: return
        val idx = p.currentMediaItemIndex
        val current = p.currentMediaItem ?: return
        if (current.mediaId != track.uri.toString()) return
        val isVaultTemp = track.path?.contains("sylde_vault_tmp") == true ||
            track.uri.toString().contains("sylde_vault_tmp")
        if (isVaultTemp) return

        val artBytes = meta.artwork?.let { bmp ->
            runCatching {
                val maxSide = 512
                val scaled = if (maxOf(bmp.width, bmp.height) > maxSide) {
                    val ratio = maxSide.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * ratio).toInt().coerceAtLeast(1),
                        (bmp.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else bmp
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                if (scaled !== bmp) scaled.recycle()
                baos.toByteArray()
            }.getOrNull()
        }

        val updatedMeta = current.mediaMetadata.buildUpon()
            .setTitle(meta.title)
            .apply {
                meta.artist?.let { setArtist(it) }
                meta.album?.let { setAlbumTitle(it) }
                artBytes?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
            }
            .build()
        val updatedItem = current.buildUpon().setMediaMetadata(updatedMeta).build()
        runCatching {
            p.replaceMediaItem(idx, updatedItem)
        }
    }

    private fun syncTechnicalInfo() {
        val p = controller ?: return
        val meta = _state.value.currentMetadata
        var fmt: Format? = null
        for (group in p.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        fmt = group.getTrackFormat(i)
                        break
                    }
                }
            }
            if (fmt != null) break
        }
        val info = buildMap<String, String> {
            (fmt?.sampleMimeType ?: meta?.codecMime)?.let { put("Audio codec", it) }
            val sr = fmt?.sampleRate?.takeIf { it > 0 } ?: meta?.sampleRateHz
            if (sr != null && sr > 0) put("Sample rate", "$sr Hz")
            val br = fmt?.bitrate?.takeIf { it > 0 } ?: meta?.bitrateBps
            if (br != null && br > 0) put("Bitrate", "${br / 1000} kbps")
            val ch = fmt?.channelCount?.takeIf { it > 0 } ?: meta?.channelCount
            if (ch != null && ch > 0) put("Channels", if (ch == 1) "Mono (1)" else if (ch == 2) "Stereo (2)" else "$ch ch")
            meta?.artist?.let { put("Artist", it) }
            meta?.album?.let { put("Album", it) }
        }
        _state.update { it.copy(playerTechnicalInfo = info) }
    }

    private fun toMediaItem(item: FileItem): MediaItem {
        val isVaultTemp = item.path?.contains("sylde_vault_tmp") == true ||
            item.uri.toString().contains("sylde_vault_tmp")
        val title = if (isVaultTemp) {
            "Private Vault Audio"
        } else {
            item.name.substringBeforeLast('.').ifBlank { item.name }
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .build()
        return MediaItem.Builder()
            .setUri(item.uri)
            .setMediaId(item.uri.toString())
            .setMediaMetadata(metadata)
            .build()
    }
}
