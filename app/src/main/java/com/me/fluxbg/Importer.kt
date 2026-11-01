package com.me.fluxbg

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

/** Copies gallery files into app storage and checks that they can be opened. Call off the main thread. */
object Importer {
    @Volatile
    private var last = 0L

    @Synchronized
    private fun stamp(): Long {
        val n = maxOf(System.currentTimeMillis(), last + 1)
        last = n
        return n
    }

    /** true = image, false = video, null = unknown. */
    fun isImageUri(c: Context, uri: Uri): Boolean? {
        val t = c.contentResolver.getType(uri) ?: return null
        return when {
            t.startsWith("image/") -> true
            t.startsWith("video/") -> false
            else -> null
        }
    }

    fun copyIn(c: Context, uri: Uri, image: Boolean): String? {
        val s = stamp()
        val name = if (image) "img_$s.jpg" else "wall_$s.mp4"
        val part = "$name.part"
        var ok = try {
            c.contentResolver.openInputStream(uri)?.use { i ->
                c.openFileOutput(part, Context.MODE_PRIVATE).use { o -> i.copyTo(o) }
            } != null
        } catch (_: Exception) {
            false
        }
        if (ok) ok = File(c.filesDir, part).renameTo(File(c.filesDir, name))
        if (ok) ok = if (image) readableImage(c, name) else readableVideo(c, name)
        if (!ok) {
            File(c.filesDir, part).delete()
            File(c.filesDir, name).delete()
            return null
        }
        return name
    }

    /** When the kind of file is unknown it is tried as an image first, then as a video. */
    fun copyAny(c: Context, uri: Uri, image: Boolean?): String? {
        if (image != null) return copyIn(c, uri, image)
        return copyIn(c, uri, true) ?: copyIn(c, uri, false)
    }

    private fun readableImage(c: Context, name: String): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(File(c.filesDir, name).absolutePath, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    private fun readableVideo(c: Context, name: String): Boolean {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(File(c.filesDir, name).absolutePath)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            d > 0L && w > 0
        } catch (_: Exception) {
            false
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }
}