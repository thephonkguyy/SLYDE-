package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Wraps the active video [Player] for Media3 [androidx.media3.session.MediaSession] so
 * notification actions, lock-screen controls, and Bluetooth headset buttons drive the real
 * video player and navigate directly across the gallery/playback collection.
 */
@OptIn(UnstableApi::class)
class VideoPlaylistForwardingPlayer(
    player: Player,
    private val hasPreviousProvider: () -> Boolean,
    private val hasNextProvider: () -> Boolean,
    private val onPrevious: () -> Unit,
    private val onNext: () -> Unit
) : ForwardingPlayer(player) {

    override fun isCommandAvailable(command: Int): Boolean {
        return when (command) {
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> hasPreviousProvider() || super.isCommandAvailable(command)
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> hasNextProvider() || super.isCommandAvailable(command)
            else -> super.isCommandAvailable(command)
        }
    }

    override fun getAvailableCommands(): Player.Commands {
        val builder = super.getAvailableCommands().buildUpon()
        if (hasPreviousProvider()) {
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        } else {
            builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        if (hasNextProvider()) {
            builder.add(Player.COMMAND_SEEK_TO_NEXT)
            builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        } else {
            builder.remove(Player.COMMAND_SEEK_TO_NEXT)
            builder.remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        return builder.build()
    }

    override fun hasPreviousMediaItem(): Boolean = hasPreviousProvider()
    override fun hasNextMediaItem(): Boolean = hasNextProvider()

    override fun seekToPrevious() {
        if (currentPosition > 3_000L || !hasPreviousProvider()) {
            seekTo(0L)
        } else {
            onPrevious()
        }
    }

    override fun seekToPreviousMediaItem() {
        if (hasPreviousProvider()) onPrevious() else seekTo(0L)
    }

    override fun seekToNext() {
        if (hasNextProvider()) onNext()
    }

    override fun seekToNextMediaItem() {
        if (hasNextProvider()) onNext()
    }
}

object VideoSessionMetadataBuilder {

    fun isVaultItem(item: FileItem): Boolean {
        return item.path?.contains("sylde_vault_tmp") == true ||
            item.uri.toString().contains("sylde_vault_tmp")
    }

    fun buildMediaMetadata(
        item: FileItem,
        videoWidth: Int,
        videoHeight: Int,
        playlistIndex: Int,
        playlistSize: Int,
        artworkBytes: ByteArray? = null
    ): MediaMetadata {
        if (isVaultItem(item)) {
            return MediaMetadata.Builder()
                .setTitle("Private Vault Video")
                .setArtist("SYLDE Media")
                .setDisplayTitle("Private Vault Video")
                .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                .build()
        }
        val cleanTitle = item.name.substringBeforeLast('.').ifBlank { item.name }
        val subtitle = buildString {
            if (item.extension.isNotEmpty()) append(item.extension.uppercase())
            val res = when {
                videoWidth > 0 && videoHeight > 0 -> "${videoWidth}×${videoHeight}"
                item.resolutionLabel.isNotEmpty() -> item.resolutionLabel
                else -> ""
            }
            if (res.isNotEmpty()) {
                if (isNotEmpty()) append(" • ")
                append(res)
            }
            if (playlistSize > 1) {
                if (isNotEmpty()) append(" • ")
                append("${playlistIndex + 1}/$playlistSize")
            }
            if (isEmpty()) append("SYLDE Video")
        }
        return MediaMetadata.Builder()
            .setTitle(cleanTitle)
            .setArtist(subtitle)
            .setDisplayTitle(cleanTitle)
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
            .apply {
                if (artworkBytes != null && artworkBytes.isNotEmpty()) {
                    setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()
    }

    fun buildVideoMediaItem(
        item: FileItem,
        videoWidth: Int,
        videoHeight: Int,
        playlistIndex: Int,
        playlistSize: Int,
        artworkBytes: ByteArray? = null
    ): MediaItem {
        return MediaItem.Builder()
            .setUri(item.uri)
            .setMediaId(item.uri.toString())
            .setMediaMetadata(
                buildMediaMetadata(
                    item = item,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    playlistIndex = playlistIndex,
                    playlistSize = playlistSize,
                    artworkBytes = artworkBytes
                )
            )
            .build()
    }

    suspend fun loadVideoThumbnailBytes(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 512
    ): ByteArray? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context.applicationContext, uri)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return@withContext null
            val maxSide = maxOf(raw.width, raw.height)
            val scaled = if (maxSide > maxDimensionPx && maxSide > 0) {
                val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * ratio).toInt().coerceAtLeast(1),
                    (raw.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                raw
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
            baos.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
