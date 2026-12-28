package com.me.fluxbg

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

class ApkFileProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "com.me.fluxbg.updates"

        fun uriFor(file: File): Uri =
            Uri.parse("content://$AUTHORITY/${Uri.encode(file.name)}")

        fun updatesDir(ctx: Context): File = File(ctx.cacheDir, "updates")
    }

    private fun resolve(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("No context")
        val name = uri.lastPathSegment
        if (name.isNullOrEmpty() || !name.endsWith(".apk") || name.contains("/") || name.contains("\\")) {
            throw FileNotFoundException("Invalid APK uri: $uri")
        }
        try {
            val dir = updatesDir(ctx).canonicalFile
            val target = File(dir, name).canonicalFile
            if (!target.path.startsWith(dir.path + File.separator) || !target.isFile) {
                throw FileNotFoundException("APK not found: $name")
            }
            return target
        } catch (e: IOException) {
            throw FileNotFoundException(e.message)
        }
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = try {
            resolve(uri)
        } catch (e: FileNotFoundException) {
            return null
        }
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = arrayOfNulls<Any>(cols.size)
        for (i in cols.indices) {
            when (cols[i]) {
                OpenableColumns.DISPLAY_NAME -> row[i] = file.name
                OpenableColumns.SIZE -> row[i] = file.length()
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException()
}
