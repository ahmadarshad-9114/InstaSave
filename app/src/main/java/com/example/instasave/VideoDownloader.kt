package com.example.instasave

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.AtomicFile
import androidx.core.util.tryWrite
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class Phase { PREPARING, DOWNLOADING, MERGING, SAVING, CANCELLING }

data class Progress(val phase: Phase, val percent: Int? = null)

@Singleton
class VideoDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: VideoLibrary
) {
    private val lock = Mutex()
    private var ready = false
    private val progressLine = Regex("""^transfer:\s*(\d+(?:\.\d+)?)%""")

    /** Prepare local tools without reading a link or starting a network request. */
    suspend fun warmUp() = withContext(Dispatchers.IO) {
        if (!lock.tryLock()) return@withContext
        try {
            initialize()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Retry at download time, where a setup error can be shown to the user.
        } finally {
            lock.unlock()
        }
    }

    // Called under lock. The wrapper copies its script only once, so refresh it on APK updates.
    private fun initialize() {
        if (ready) return
        val engine = File(context.noBackupFilesDir, YoutubeDL.baseName)
        val target = File(File(engine, YoutubeDL.ytdlpDirName), YoutubeDL.ytdlpBin)
        if (!target.isFile || target.lastModified() < File(context.applicationInfo.sourceDir).lastModified()) {
            AtomicFile(target).tryWrite { output ->
                context.resources.openRawResource(R.raw.ytdlp).use { it.copyTo(output) }
            }
        }
        YoutubeDL.init(context)
        FFmpeg.init(context)
        ready = true
    }

    private suspend fun extract(
        link: VideoLink,
        quality: Quality,
        staging: File,
        fast: Boolean,
        report: (Progress) -> Unit
    ): String {
        val request = YoutubeDLRequest(link.url).apply {
            addOption("--ignore-config")
            // Keep reusable extractor data private, separate from the per-transfer files.
            addOption("--cache-dir", File(context.cacheDir, "extractor").absolutePath)
            addOption("--no-playlist")
            addOption("--playlist-items", "1")
            addOption("--match-filters", "!is_live & !is_upcoming")
            if (fast) {
                // Use yt-dlp's built-in JS-less YouTube client first. Keep the normal
                // client set available if the site cannot supply the requested rendition.
                addOption("--extractor-args", "youtube:player_client=visionos")
                addOption("--extractor-retries", 0)
            }
            addOption("--socket-timeout", if (fast) 8 else 20)
            addOption("--retries", 3)
            addOption("--fragment-retries", 3)
            addOption("--abort-on-unavailable-fragments")
            addOption("-f", if (fast) quality.fastFormat else "bv*+ba/b/bv")
            addOption("-S", quality.sortOrder)
            addOption("--merge-output-format", "mp4/mkv")
            addOption("--no-simulate")
            addOption("--progress")
            addOption("--newline")
            addOption("--progress-delta", "0.4")
            addOption("--progress-template", "download:transfer:%(progress._percent_str)s")
            addOption("--print", "post_process:combining")
            addOption("--print", "after_move:title:%(title)j")
            addOption("-o", File(staging, "video.%(ext)s").absolutePath)
        }
        // Interrupting the wrapper stops the native process during cancellation.
        return runInterruptible {
            YoutubeDL.execute(request, null, false) { _, _, line ->
                when {
                    line.startsWith("transfer:") -> {
                        val percent = progressLine.find(line)?.groupValues?.get(1)
                            ?.toFloatOrNull()?.toInt()?.coerceIn(0, 100)
                        report(Progress(Phase.DOWNLOADING, percent))
                    }
                    line == "combining" -> report(Progress(Phase.MERGING))
                }
            }.out
        }
    }

    suspend fun download(
        link: VideoLink,
        quality: Quality,
        report: (Progress) -> Unit
    ): Uri = withContext(Dispatchers.IO) {
        lock.withLock {
            val staging = File(context.cacheDir, "transfer")
            // A killed process may have left fragments behind.
            if (staging.exists() && !staging.deleteRecursively()) throw IOException("Storage unavailable")
            if (!staging.mkdirs()) throw IOException("No space for staging")
            try {
                initialize()
                val output = if (link.platform == Platform.YOUTUBE) {
                    var started = false
                    try {
                        extract(link, quality, staging, fast = true) { progress ->
                            started = true
                            report(progress)
                        }
                    } catch (failure: YoutubeDLException) {
                        currentCoroutineContext().ensureActive()
                        // Never restart a transfer already in progress or mix partial files.
                        if (started || !staging.listFiles().isNullOrEmpty()) throw failure
                        extract(link, quality, staging, fast = false, report)
                    }
                } else {
                    extract(link, quality, staging, fast = false, report)
                }
                currentCoroutineContext().ensureActive()
                val encoded = output.lineSequence().lastOrNull { it.startsWith("title:") }
                    ?.removePrefix("title:") ?: throw NoVideoException()
                val title = JSONTokener(encoded).nextValue() as? String ?: "InstaSave"
                val file = staging.listFiles()?.singleOrNull {
                    it.isFile && it.nameWithoutExtension == "video" && it.length() > 0
                } ?: throw NoVideoException()
                val metadata = MediaMetadataRetriever()
                try {
                    metadata.setDataSource(file.absolutePath)
                    if (metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                        throw NoVideoException()
                    }
                } finally {
                    metadata.release()
                }
                report(Progress(Phase.SAVING))
                library.publish(file, title)
            } finally {
                staging.deleteRecursively()
            }
        }
    }
}

class NoVideoException : Exception()
