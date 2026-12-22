package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AudioTrackMetadata(
    val title: String,
    val artist: String?,
    val album: String?,
    val artwork: Bitmap?,
    val bitrateBps: Int?,
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val codecMime: String?
)

data class AudioOutputRoute(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val deviceInfo: AudioDeviceInfo?
)

object AudioMetadataExtractor {

    suspend fun extract(context: Context, uri: Uri, fallbackName: String): AudioTrackMetadata =
        withContext(Dispatchers.IO) {
            var title: String? = null
            var artist: String? = null
            var album: String? = null
            var artwork: Bitmap? = null
            var bitrate: Int? = null
            var sampleRate: Int? = null

            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                }
                retriever.embeddedPicture?.let { bytes ->
                    artwork = decodeBoundedArtwork(
                        bytes = bytes,
                        maxDimensionPx = 1024,
                        preferredConfig = Bitmap.Config.ARGB_8888
                    )
                }
            }
            runCatching { retriever.release() }

            var channelCount: Int? = null
            var codecMime: String? = null
            val extractor = MediaExtractor()
            runCatching {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME)
                    if (mime?.startsWith("audio/") == true) {
                        codecMime = mime
                        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (sampleRate == null && format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (bitrate == null && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrate = format.getInteger(MediaFormat.KEY_BIT_RATE)
                        }
                        break
                    }
                }
            }
            runCatching { extractor.release() }

            AudioTrackMetadata(
                title = title ?: fallbackName.substringBeforeLast('.').ifBlank { fallbackName },
                artist = artist,
                album = album,
                artwork = artwork,
                bitrateBps = bitrate,
                sampleRateHz = sampleRate,
                channelCount = channelCount,
                codecMime = codecMime
            )
        }

    fun queryOutputDevices(context: Context): List<AudioOutputRoute> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.map { info ->
            val typeLabel = when (info.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Audio"
                AudioDeviceInfo.TYPE_HDMI -> "HDMI"
                AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid"
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                    "Bluetooth LE Audio"
                } else {
                    "Audio Output"
                }
            }
            val product = info.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
            AudioOutputRoute(
                id = info.id,
                name = product ?: typeLabel,
                typeLabel = typeLabel,
                deviceInfo = info
            )
        }.distinctBy { "${it.typeLabel}:${it.name}" }
    }

    private fun decodeBoundedArtwork(
        bytes: ByteArray,
        maxDimensionPx: Int,
        preferredConfig: Bitmap.Config
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSide > maxDimensionPx) {
            while ((maxSide / sampleSize) > maxDimensionPx) {
                sampleSize *= 2
            }
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = preferredConfig
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
