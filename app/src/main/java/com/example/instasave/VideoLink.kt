package com.example.instasave

import java.net.URI
import java.util.Locale

enum class Platform { TIKTOK, FACEBOOK, INSTAGRAM, YOUTUBE }

class VideoLink private constructor(val url: String, val platform: Platform) {
    companion object {
        private val webLink = Regex("""https?://[^\s<>"\p{Z}]+""", RegexOption.IGNORE_CASE)
        private val videoId = Regex("""(?:^|&)v=[\w-]+(?:&|$)""")

        /** Shared text often has a caption and hashtags surrounding the link. */
        fun parse(text: String): VideoLink? {
            if (text.length > 16_384) return null
            val trimmed = text.trim()
            val links = webLink.findAll(trimmed)
            if (!links.iterator().hasNext()) return parseUrl("https://$trimmed")
            return links.firstNotNullOfOrNull { parseUrl(it.value.trimEnd('.', ',', ')', ']', '!', '…', '。')) }
        }

        private fun parseUrl(value: String): VideoLink? {
            if (value.length > 4096 || value.contains('\\')) return null
            val uri = runCatching { URI(value) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.rawAuthority != uri.host || uri.rawPath.isNullOrBlank()) return null
            val path = uri.rawPath.trim('/').lowercase(Locale.ROOT)
            if (path.isEmpty() || path.split('/').any { it == ".." || it == "." }) return null
            val segments = path.split('/')
            val first = segments.first()
            val query = uri.rawQuery.orEmpty()
            val site = when (host) {
                "youtu.be", "www.youtu.be" -> Platform.YOUTUBE
                "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> {
                    if (first == "watch" && videoId.containsMatchIn(query) ||
                        first in setOf("shorts", "embed", "live", "v") && segments.size >= 2
                    ) Platform.YOUTUBE else return null
                }
                "instagram.com", "www.instagram.com", "m.instagram.com", "instagr.am" -> {
                    if (segments.dropLast(1).none { it in setOf("p", "reel", "reels", "tv", "share") }) return null
                    Platform.INSTAGRAM
                }
                "vm.tiktok.com", "vt.tiktok.com" -> Platform.TIKTOK
                "www.tiktok.com", "m.tiktok.com", "tiktok.com" -> {
                    if (segments.dropLast(1).none { it in setOf("video", "t", "v", "embed") } &&
                        !path.startsWith("z")) return null
                    Platform.TIKTOK
                }
                "fb.watch", "www.fb.watch", "fb.me" -> Platform.FACEBOOK
                "facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com",
                "mbasic.facebook.com", "fb.com", "www.fb.com" -> {
                    if (segments.dropLast(1).none { it in setOf("watch", "reel", "reels", "share", "videos", "posts") } &&
                        !(first in setOf("watch", "video.php", "story.php", "permalink.php") && query.isNotEmpty())
                    ) return null
                    Platform.FACEBOOK
                }
                else -> return null
            }
            val secure = "https://$host" + uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
            return VideoLink(secure, site)
        }
    }
}

enum class Quality(val resolution: Int?) {
    BEST(null), FULL_HD(1080), HD(720), SD(480);

    // Sort by the shorter dimension so a vertical 1080x1920 reel also counts as 1080p.
    val sortOrder: String
        get() = (resolution?.let { "res:$it" } ?: "res") + ",ext:mp4:m4a,vcodec:h264,acodec:aac"

    // Only accept a quick result with audio and the selected short edge. If the
    // exact size is missing, let the regular lookup choose the nearest format.
    val fastFormat: String
        get() {
            fun withAudio(size: String) = "bv*$size+ba/b$size"
            // Best stays uncapped. A limited response below full HD gets a full lookup.
            val edge = resolution ?: return withAudio("[width>=1080][height>=1080]")
            return withAudio("[width>=$edge][height=$edge]") + "/" +
                withAudio("[width=$edge][height>=$edge]")
        }

    companion object {
        fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: BEST
    }
}

internal fun videoName(title: String, extension: String): String {
    val clean = title.replace(Regex("""[\\/:*?"<>|\p{Cc}\p{Cf}]"""), " ")
        .replace(Regex("""\s+"""), " ").trim(' ', '.').take(60).trimEnd()
        .dropLastWhile { it.isHighSurrogate() }
    return clean.ifBlank { "InstaSave" } + "." + extension
}
