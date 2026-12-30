package com.example.instasave

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class SavedVideo(val uri: Uri, val name: String, val size: Long, val mime: String)

@Singleton
class VideoLibrary @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val resolver = context.contentResolver
    private val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    private val relativePath = "${Environment.DIRECTORY_MOVIES}/InstaSave/"

    @Suppress("DEPRECATION")
    private val legacyFolder get() = File(Environment.getExternalStorageDirectory(), relativePath)

    fun canSave() = Build.VERSION.SDK_INT >= 29 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    /** Only query our album. Deleting a video in the gallery removes it here as well. */
    @Suppress("DEPRECATION")
    suspend fun recent(): List<SavedVideo> = withContext(Dispatchers.IO) {
        if (!canSave()) return@withContext emptyList()
        val columns = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.MIME_TYPE
        )
        val (where, argument) = if (Build.VERSION.SDK_INT >= 29) {
            "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.IS_PENDING} = 0" to relativePath
        } else {
            "${MediaStore.Video.Media.DATA} LIKE ?" to "${legacyFolder.absolutePath}/%"
        }
        val items = mutableListOf<SavedVideo>()
        resolver.query(collection, columns, where, arrayOf(argument), "_id DESC")?.use { cursor ->
            while (items.size < 20 && cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                val name = cursor.getString(1) ?: continue
                items += SavedVideo(uri, name, cursor.getLong(2), cursor.getString(3) ?: "video/*")
            }
        }
        items
    }

    @Suppress("DEPRECATION")
    suspend fun publish(source: File, title: String): Uri {
        val mime = when (source.extension) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            else -> throw IOException("Unsupported video container")
        }
        val name = videoName(title, source.extension)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
            values.put(MediaStore.Video.Media.IS_PENDING, 1)
            val uri = resolver.insert(collection, values) ?: throw IOException("Album unavailable")
            try {
                val stream = resolver.openOutputStream(uri) ?: throw IOException("Cannot write video")
                stream.use { copy(source, it) }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                if (resolver.update(uri, values, null, null) != 1) throw IOException("Cannot publish video")
                return uri
            } catch (error: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        }

        // API 24–28 have no pending rows. Reserve a non-conflicting file before indexing it.
        val directory = legacyFolder
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create album")
        var file = File(directory, name)
        var suffix = 1
        while (!file.createNewFile()) {
            file = File(directory, "${name.substringBeforeLast('.')} (${suffix++}).${source.extension}")
        }
        try {
            file.outputStream().use { copy(source, it) }
            values.put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            values.put(MediaStore.Video.Media.DATA, file.absolutePath)
            values.put(MediaStore.Video.Media.SIZE, file.length())
            return resolver.insert(collection, values) ?: throw IOException("Cannot index video")
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private suspend fun copy(source: File, stream: OutputStream) {
        val job = currentCoroutineContext()
        source.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                job.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                stream.write(buffer, 0, count)
            }
        }
    }
}
