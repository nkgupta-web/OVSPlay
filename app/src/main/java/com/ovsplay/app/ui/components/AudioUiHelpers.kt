package com.ovsplay.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.MediaOrigin
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object EmbeddedArtCache {
    private val bitmapCache = object : LruCache<String, ImageBitmap>(48) {}
    private val negativeMisses = LinkedHashSet<String>()

    @Synchronized
    fun get(key: String): ImageBitmap? = bitmapCache.get(key)

    @Synchronized
    fun isKnownMissing(key: String): Boolean = key in negativeMisses

    @Synchronized
    fun put(key: String, bitmap: ImageBitmap?) {
        if (bitmap != null) {
            negativeMisses.remove(key)
            bitmapCache.put(key, bitmap)
        } else {
            if (negativeMisses.size > 300) {
                val first = negativeMisses.firstOrNull()
                if (first != null) negativeMisses.remove(first)
            }
            negativeMisses.add(key)
        }
    }
}

@Composable
fun AudioArtworkBox(
    uri: Uri?,
    directFilePath: String? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    fallbackIconSize: Dp = 24.dp
) {
    val context = LocalContext.current
    val cacheKey = uri?.toString() ?: directFilePath
    val artwork by produceState<ImageBitmap?>(initialValue = cacheKey?.let { EmbeddedArtCache.get(it) }, cacheKey) {
        if (cacheKey == null) {
            value = null
            return@produceState
        }
        val cached = EmbeddedArtCache.get(cacheKey)
        if (cached != null) {
            value = cached
            return@produceState
        }
        if (EmbeddedArtCache.isKnownMissing(cacheKey)) {
            value = null
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            loadEmbeddedArtwork(context, uri, directFilePath)
        }?.asImageBitmap()
        EmbeddedArtCache.put(cacheKey, decoded)
        value = decoded
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val art = artwork
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(fallbackIconSize)
            )
        }
    }
}

private fun loadEmbeddedArtwork(
    context: Context,
    uri: Uri?,
    directFilePath: String?
): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        var configured = false
        if (!directFilePath.isNullOrBlank()) {
            val file = File(directFilePath)
            if (file.exists() && file.canRead()) {
                retriever.setDataSource(directFilePath)
                configured = true
            }
        }
        if (!configured && uri != null) {
            retriever.setDataSource(context, uri)
            configured = true
        }
        if (!configured) return null
        val bytes = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 512 || bounds.outHeight / sampleSize > 512) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

fun formatAudioFormatPill(displayName: String?, mimeType: String?): String {
    val ext = displayName?.substringAfterLast('.', "")?.trim()?.uppercase(Locale.US)
        ?.takeIf { it.isNotBlank() && it.length <= 5 && it != displayName.uppercase(Locale.US) }
    if (ext != null) return ext
    val mime = mimeType?.lowercase(Locale.US).orEmpty()
    return when {
        "mpeg" in mime || "mp3" in mime -> "MP3"
        "flac" in mime -> "FLAC"
        "mp4" in mime || "m4a" in mime -> "M4A"
        "aac" in mime -> "AAC"
        "opus" in mime -> "OPUS"
        "ogg" in mime || "vorbis" in mime -> "OGG"
        "wav" in mime || "wave" in mime -> "WAV"
        "wma" in mime || "ms-wma" in mime -> "WMA"
        "amr" in mime -> "AMR"
        "ac3" in mime -> "AC3"
        "dts" in mime -> "DTS"
        else -> "AUDIO"
    }
}

fun shareMediaUris(
    context: Context,
    uris: List<Uri>,
    mimeType: String = "*/*",
    chooserTitle: String = "Share media"
) {
    if (uris.isEmpty()) return
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }.onFailure {
        Toast.makeText(context, "No compatible app found to share.", Toast.LENGTH_SHORT).show()
    }
}

fun setAudioAsRingtone(context: Context, audio: AudioItem) {
    if (!Settings.System.canWrite(context)) {
        Toast.makeText(
            context,
            "Allow \"Modify system settings\" for OVSPlay to set ringtones.",
            Toast.LENGTH_LONG
        ).show()
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }
        return
    }
    if (audio.sourceInfo.origin != MediaOrigin.MEDIA_STORE) {
        Toast.makeText(
            context,
            "Move track into Music or MediaStore storage to set as ringtone.",
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    runCatching {
        RingtoneManager.setActualDefaultRingtoneUri(
            context,
            RingtoneManager.TYPE_RINGTONE,
            audio.contentUri
        )
        Toast.makeText(context, "\"${audio.title}\" set as ringtone", Toast.LENGTH_SHORT).show()
    }.onFailure { err ->
        Toast.makeText(
            context,
            err.message ?: "Unable to set ringtone for this file format.",
            Toast.LENGTH_SHORT
        ).show()
    }
}
