package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlaylistEntity
import com.example.data.media.AudioOutputRoute
import com.example.data.media.AudioPlayerUiState
import com.example.data.media.AudioRepeatMode
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.SyldeMediaSlider
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.LocalGlassTokens

private val AUDIO_SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 4.0f)

@Composable
fun AudioMiniPlayerBar(
    state: AudioPlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack ?: return
    val glass = LocalGlassTokens.current
    val progress = if (state.durationMillis > 0L) {
        (state.positionMillis.toFloat() / state.durationMillis.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, glass.glassBorder),
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
            .testTag("audio_mini_player")
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    val art = state.currentMetadata?.artwork
                    if (art != null) {
                        Image(
                            bitmap = art.asImageBitmap(),
                            contentDescription = track.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Outlined.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentMetadata?.title ?: track.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.currentMetadata?.artist
                            ?: "${track.extension.uppercase().ifEmpty { "AUDIO" }} • ${FileFormatUtils.formatDuration(state.positionMillis)} / ${FileFormatUtils.formatDuration(state.durationMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.testTag("mini_player_play_pause")) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play"
                    )
                }
                if (state.queue.size > 1) {
                    IconButton(onClick = onNext, modifier = Modifier.testTag("mini_player_next")) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("mini_player_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Stop audio")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(horizontal = 12.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalAudioPlayerScreen(
    state: AudioPlayerUiState,
    favoriteUris: Set<String>,
    playlists: List<PlaylistEntity>,
    selectedPlaylistId: Long?,
    selectedPlaylistTracks: List<FileItem>,
    outputDevices: List<AudioOutputRoute>,
    onMinimize: () -> Unit,
    onStopAndClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onPickAnotherFile: () -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRefreshOutputDevices: () -> Unit,
    onSelectOutputDevice: (AudioOutputRoute?) -> Unit,
    onCreatePlaylist: (String, FileItem?) -> Unit,
    onSelectPlaylist: (Long) -> Unit,
    onPlayPlaylist: (List<FileItem>) -> Unit,
    onAddTrackToPlaylist: (Long, FileItem) -> Unit,
    onRemoveTrackFromPlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit
) {
    BackHandler(onBack = onMinimize)
    val track = state.currentTrack ?: return
    val glass = LocalGlassTokens.current
    val isFavorite = track.uri.toString() in favoriteUris

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showPlaylistsSheet by remember { mutableStateOf(false) }
    var showOutputSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("audio_player_screen"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onMinimize, modifier = Modifier.testTag("audio_minimize_button")) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize player")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${(state.currentIndex + 1).coerceAtLeast(1)} of ${state.queue.size.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onPickAnotherFile, modifier = Modifier.testTag("audio_pick_file_button")) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = "Open another audio file")
                }
                IconButton(onClick = { showInfoDialog = true }, modifier = Modifier.testTag("audio_info_button")) {
                    Icon(Icons.Outlined.Info, contentDescription = "Audio track info")
                }
            }

            Spacer(modifier = Modifier.weight(0.5f))

            // Artwork card
            GlassCard(
                cornerRadius = 32.dp,
                elevated = true,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(236.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val artwork = state.currentMetadata?.artwork
                    if (artwork != null) {
                        Image(
                            bitmap = artwork.asImageBitmap(),
                            contentDescription = state.currentMetadata.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AudioFile,
                                contentDescription = "Audio artwork",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(84.dp)
                            )
                        }
                    }
                    if (state.isBuffering) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Title + Artist + Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentMetadata?.title ?: track.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        state.currentMetadata?.artist?.let { append(it) }
                        state.currentMetadata?.album?.let {
                            if (isNotEmpty()) append(" • ")
                            append(it)
                        }
                        if (isEmpty()) {
                            append(track.extension.uppercase().ifEmpty { "AUDIO" })
                            append(" • ")
                            append(FileFormatUtils.formatBytes(track.sizeBytes))
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onToggleFavorite(track) }, modifier = Modifier.testTag("audio_favorite_button")) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (isFavorite) AccentDanger else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { onShare(track) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share track")
                }
            }

            // Error banner when playback fails
            state.errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        TextButton(onClick = { onOpenExternal(track) }) {
                            Text("Open Externally")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Seek bar
            val safeDuration = state.durationMillis.coerceAtLeast(1L)
            SyldeMediaSlider(
                value = (state.positionMillis.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac -> onSeekTo((frac * safeDuration).toLong()) },
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                modifier = Modifier.fillMaxWidth().testTag("audio_seek_slider")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(FileFormatUtils.formatDuration(state.positionMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(FileFormatUtils.formatDuration(state.durationMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("audio_shuffle_button")) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.testTag("audio_prev_button")) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track", modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = { onSeekBy(-10_000L) }) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds")
                }
                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(66.dp).testTag("audio_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                IconButton(onClick = { onSeekBy(10_000L) }) {
                    Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds")
                }
                IconButton(onClick = onNext, modifier = Modifier.testTag("audio_next_button")) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track", modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = onCycleRepeat, modifier = Modifier.testTag("audio_repeat_button")) {
                    Icon(
                        imageVector = if (state.repeatMode == AudioRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat: ${state.repeatMode.label}",
                        tint = if (state.repeatMode != AudioRepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Secondary tool pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioUtilityChip(
                    icon = Icons.Rounded.Speed,
                    label = "${state.playbackSpeed}x",
                    active = state.playbackSpeed != 1.0f,
                    onClick = { showSpeedSheet = true },
                    modifier = Modifier.testTag("audio_speed_chip")
                )
                AudioUtilityChip(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Queue (${state.queue.size})",
                    active = false,
                    onClick = { showQueueSheet = true },
                    modifier = Modifier.testTag("audio_queue_chip")
                )
                AudioUtilityChip(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = "Playlists",
                    active = false,
                    onClick = { showPlaylistsSheet = true },
                    modifier = Modifier.testTag("audio_playlists_chip")
                )
                AudioUtilityChip(
                    icon = Icons.Outlined.Headphones,
                    label = "Output",
                    active = state.selectedOutputId != null,
                    onClick = {
                        onRefreshOutputDevices()
                        showOutputSheet = true
                    },
                    modifier = Modifier.testTag("audio_output_chip")
                )
                AudioUtilityChip(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = "External",
                    active = false,
                    onClick = { onOpenExternal(track) }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = onStopAndClose) {
                Text("Stop & Close Player", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Audio Playback Speed", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AUDIO_SPEED_OPTIONS.forEach { spd ->
                        FilterChip(
                            selected = state.playbackSpeed == spd,
                            onClick = {
                                onSpeedChange(spd)
                                showSpeedSheet = false
                            },
                            label = { Text("${spd}x") }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Playback Queue (${state.queue.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val queueListState = rememberLazyListState()
                Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    LazyColumn(
                        state = queueListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(state.queue, key = { idx, it -> "${idx}_${it.uri}" }) { index, item ->
                            val itemKey = "${index}_${item.uri}"
                            val active = index == state.currentIndex
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurface,
                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else glass.glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(queueListState, itemKey)
                                    .clickable { onJumpToQueueIndex(index) }
                            ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(26.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = FileFormatUtils.formatBytes(item.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (index > 0) {
                                    IconButton(onClick = { onMoveQueueItem(index, index - 1) }) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                    }
                                }
                                if (index < state.queue.lastIndex) {
                                    IconButton(onClick = { onMoveQueueItem(index, index + 1) }) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                    }
                                }
                                if (state.queue.size > 1) {
                                    IconButton(onClick = { onRemoveFromQueue(index) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove from queue")
                                    }
                                }
                            }
                        }
                        }
                    }
                    SlydeVerticalScrollbar(
                        state = queueListState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        testTag = "audio_queue_scrollbar"
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showPlaylistsSheet) {
        ModalBottomSheet(onDismissRequest = { showPlaylistsSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Local Playlists", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                onCreatePlaylist(newPlaylistName, track)
                                newPlaylistName = ""
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Create")
                    }
                }
                if (playlists.isEmpty()) {
                    Text(
                        "No playlists yet. Create one above to save tracks locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    val playlistListState = rememberLazyListState()
                    Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                        LazyColumn(
                            state = playlistListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(playlists, key = { _, pl -> pl.id }) { _, pl ->
                                val isSelected = selectedPlaylistId == pl.id
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else glass.glassSurface,
                                    border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else glass.glassBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .slydeListItemMotion(playlistListState, pl.id)
                                        .clickable { onSelectPlaylist(pl.id) }
                                ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { onAddTrackToPlaylist(pl.id, track) }) {
                                            Text("+ Add current")
                                        }
                                        IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete playlist")
                                        }
                                    }
                                    if (isSelected) {
                                        if (selectedPlaylistTracks.isEmpty()) {
                                            Text("Empty playlist", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text("${selectedPlaylistTracks.size} track(s)", style = MaterialTheme.typography.labelSmall)
                                                OutlinedButton(onClick = {
                                                    onPlayPlaylist(selectedPlaylistTracks)
                                                    showPlaylistsSheet = false
                                                }) {
                                                    Text("Play All")
                                                }
                                            }
                                            selectedPlaylistTracks.forEach { pt ->
                                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                                    Text(pt.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                    IconButton(onClick = { onRemoveTrackFromPlaylist(pl.id, pt.uri.toString()) }) {
                                                        Icon(Icons.Rounded.Close, contentDescription = "Remove track", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            }
                        }
                        SlydeVerticalScrollbar(
                            state = playlistListState,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            testTag = "audio_playlists_scrollbar"
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showOutputSheet) {
        ModalBottomSheet(onDismissRequest = { showOutputSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Audio Output Device", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Detected Android audio outputs. Playback routes automatically or via preferred output.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (state.selectedOutputId == null) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurface,
                    modifier = Modifier.fillMaxWidth().clickable {
                        onSelectOutputDevice(null)
                        showOutputSheet = false
                    }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Speaker, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("System Automatic Routing", modifier = Modifier.weight(1f))
                        if (state.selectedOutputId == null) Icon(Icons.Rounded.Check, contentDescription = "Selected")
                    }
                }
                outputDevices.forEach { dev ->
                    val selected = state.selectedOutputId == dev.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurface,
                        modifier = Modifier.fillMaxWidth().clickable {
                            onSelectOutputDevice(dev)
                            showOutputSheet = false
                        }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Headphones, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.bodyMedium)
                                Text(dev.typeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected")
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showInfoDialog) {
        SlydeAlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Audio Track Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoPair("File", track.name)
                    InfoPair("Size", FileFormatUtils.formatBytes(track.sizeBytes))
                    InfoPair("Duration", FileFormatUtils.formatDuration(state.durationMillis))
                    InfoPair("MIME", track.mimeType)
                    state.playerTechnicalInfo.forEach { (k, v) ->
                        InfoPair(k, v)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun InfoPair(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
    }
}

@Composable
private fun AudioUtilityChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else glass.glassSurface,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else glass.glassBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
