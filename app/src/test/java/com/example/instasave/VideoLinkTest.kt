package com.example.instasave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class VideoLinkTest {
    @Test fun youtubeLinksUseOnlyTheVideo() {
        listOf(
            "m.youtube.com/watch?v=v-1_ab&list=demo",
            "www.youtube.com/shorts/Example1234",
            "youtu.be/Example1234?si=example",
            "music.youtube.com/watch?v=123",
            "youtube.com/live/Example1234"
        ).forEach { assertEquals(it, Platform.YOUTUBE, VideoLink.parse(it)?.platform) }
        assertNull(VideoLink.parse("https://youtube.com/playlist?list=demo"))
        assertNull(VideoLink.parse("https://youtube.com/watch?list=demo"))
    }

    @Test fun tiktokCaptionsAndShortLinks() {
        assertEquals("https://vm.tiktok.com/Zabc/", VideoLink.parse("Watch this! https://vm.tiktok.com/Zabc/ #fun")?.url)
        assertEquals(Platform.TIKTOK, VideoLink.parse("https://www.tiktok.com/@person/video/1234567890")?.platform)
        assertEquals(Platform.TIKTOK, VideoLink.parse("https://vt.tiktok.com/example/")?.platform)
        assertEquals(Platform.TIKTOK, VideoLink.parse("https://www.tiktok.com/t/Zabc/")?.platform)
    }

    @Test fun acceptsReelsAndPosts() {
        listOf("reel/code/", "reels/code/", "p/example/", "user/reel/example/", "share/reel/example").forEach {
            assertEquals(Platform.INSTAGRAM, VideoLink.parse("https://www.instagram.com/$it?igsh=abc")?.platform)
        }
        listOf("fb.watch/abc/", "m.facebook.com/watch/?v=12", "facebook.com/user/videos/123",
            "www.facebook.com/share/r/a123", "www.facebook.com/reel/123").forEach {
            assertEquals(Platform.FACEBOOK, VideoLink.parse("https://$it")?.platform)
        }
    }

    @Test fun blocksUnsupportedDomainsLocalFilesAndProfiles() {
        listOf("", "copy a link", "file:///etc/example", "http://127.0.0.1/video.mp4",
            "https://youtube.com.evil.example/watch?v=abc", "https://youtube.com@evil.example/watch?v=abc",
            "https://evil.example@youtube.com/watch?v=abc", "https://youtu.be:8080/abc",
            "https://youtube.com\\@evil.example/watch?v=abc", "https://www.instagram.com/user/",
            "https://tiktok.com/@user", "https://facebook.com/", "https://youtu.be/" + "x".repeat(5000)
        ).forEach { assertNull(it, VideoLink.parse(it)) }
    }

    @Test fun normalizesOnlyWebLinksAndRemovesFragments() {
        assertEquals("https://youtu.be/AbC-12?si=A%2Fb", VideoLink.parse(
            "Shared (HTTP://YOUTU.BE/AbC-12?si=A%2Fb#t=5)."
        )?.url)
        assertEquals("https://www.instagram.com/reel/ABC/", VideoLink.parse(
            "https://example.org/something\nhttps://www.instagram.com/reel/ABC/."
        )?.url)
    }

    @Test fun namesAreSafeAndKeepTheRealExtension() {
        assertEquals("a b c Video.mp4", videoName("../a|b:c\nVideo? ", "mp4"))
        assertEquals("InstaSave.webm", videoName(".../...", "webm"))
        assertTrue(videoName("🎬".repeat(100), "mkv").length <= 64)
        assertEquals("a".repeat(59) + ".mp4", videoName("a".repeat(59) + "🎬", "mp4"))
    }

    @Test fun bestQualityIsUncappedAndPreferencesRecover() {
        assertTrue(Quality.BEST.sortOrder.startsWith("res,"))
        assertTrue(Quality.HD.sortOrder.startsWith("res:720,"))
        assertEquals(Quality.BEST, Quality.fromName("unknown"))
        assertEquals(Quality.FULL_HD, Quality.fromName("FULL_HD"))
    }

    @Test fun quickLookupRequiresAudioAndChecksBothVideoOrientations() {
        val fullHdOrHigher = "[width>=1080][height>=1080]"
        assertEquals("bv*$fullHdOrHigher+ba/b$fullHdOrHigher", Quality.BEST.fastFormat)
        for (choice in listOf(Quality.FULL_HD, Quality.HD, Quality.SD)) {
            val edge = requireNotNull(choice.resolution)
            val landscape = "[width>=$edge][height=$edge]"
            val portrait = "[width=$edge][height>=$edge]"
            assertEquals("bv*$landscape+ba/b$landscape/bv*$portrait+ba/b$portrait", choice.fastFormat)
        }
    }

    @Test fun failuresGiveActionableMessagesWithoutRawUrls() {
        assertEquals(R.string.full_storage, failureMessage(IOException("ENOSPC")))
        assertEquals(R.string.check_connection, failureMessage(Exception("Connection timed out")))
        assertEquals(R.string.restricted, failureMessage(Exception("Log in to view https://example.com")))
        assertEquals(R.string.cannot_save, failureMessage(SecurityException()))
        assertEquals(R.string.video_unavailable, failureMessage(NoVideoException()))
    }
}
