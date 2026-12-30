package com.example.instasave

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
class VideoEngineTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var downloader: VideoDownloader
    @Inject lateinit var library: VideoLibrary
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setup() = hilt.inject()

    @Test fun embeddedToolsLaunchAndRecognizeAllFourSites() {
        YoutubeDL.init(context)
        FFmpeg.init(context)
        fun run(flag: String) = YoutubeDL.execute(YoutubeDLRequest(emptyList()).addOption(flag)).out.trim()
        assertEquals("2026.12.12", run("--version"))
        val extractors = run("--list-extractors").lowercase().lines()
        listOf("facebook", "instagram", "tiktok", "youtube").forEach { site ->
            assertTrue(site, extractors.any { it.trim() == site })
        }
        val bin = context.applicationInfo.nativeLibraryDir
        listOf("libffmpeg.so", "libqjs.so").forEach { assertTrue(it, File(bin, it).canExecute()) }
    }

    // Only run against a clip supplied explicitly by the person running this test.
    @Test fun authorizedClipPublishesAPlayableVideo() {
        val url = InstrumentationRegistry.getArguments().getString("testVideo")
        assumeNotNull(url)
        val link = requireNotNull(VideoLink.parse(requireNotNull(url)))
        runBlocking {
            val started = SystemClock.elapsedRealtime()
            val firstProgress = AtomicLong(-1)
            val saved = downloader.download(link, Quality.BEST) { progress ->
                if (progress.phase == Phase.DOWNLOADING) {
                    firstProgress.compareAndSet(-1, SystemClock.elapsedRealtime() - started)
                }
            }
            try {
                val video = library.recent().first { it.uri.lastPathSegment == saved.lastPathSegment }
                assertTrue(video.size > 0)
                assertTrue("Transfer progress was never reported", firstProgress.get() >= 0)
                val metadata = MediaMetadataRetriever()
                try {
                    metadata.setDataSource(context, saved)
                    assertEquals("yes", metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))
                    val width = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val height = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    val audio = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    val elapsed = SystemClock.elapsedRealtime() - started
                    android.util.Log.i(
                        "InstaSaveTest",
                        "First progress=${firstProgress.get()}ms, saved=${elapsed}ms, " +
                            "${width}x$height, audio=$audio, bytes=${video.size}"
                    )
                    val frame = requireNotNull(metadata.frameAtTime)
                    frame.recycle()
                } finally {
                    metadata.release()
                }
            } finally {
                context.contentResolver.delete(saved, null, null)
            }
        }
    }
}
