package com.example.instasave

import android.content.ContentUris
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.text.format.Formatter
import android.util.Size
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.instasave.databinding.ActivityMainBinding
import com.example.instasave.databinding.ItemVideoBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecentVideos(
    private val activity: MainActivity,
    private val ui: ActivityMainBinding,
    private val library: VideoLibrary,
    var expanded: Boolean
) {
    private var load: Job? = null
    private var thumbnails: Job? = null
    private var videos = emptyList<SavedVideo>()

    init {
        ui.more.setOnClickListener {
            expanded = !expanded
            display()
        }
    }

    fun refresh() {
        load?.cancel()
        load = activity.lifecycleScope.launch {
            try {
                val current = library.recent()
                if (current != videos) {
                    videos = current
                    display()
                }
                ui.empty.setText(R.string.empty)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: RuntimeException) {
                videos = emptyList()
                display()
                ui.empty.setText(R.string.library_error)
            }
        }
    }

    private fun display() {
        ui.empty.isVisible = videos.isEmpty()
        ui.more.isVisible = videos.size > 3
        ui.more.setText(if (expanded) R.string.less else R.string.more)
        ui.videos.removeAllViews()
        thumbnails?.cancel()
        val rows = (if (expanded) videos else videos.take(3)).map { video ->
            val row = ItemVideoBinding.inflate(activity.layoutInflater, ui.videos, true)
            row.title.text = video.name.substringBeforeLast('.')
            row.size.text = Formatter.formatShortFileSize(activity, video.size)
            row.thumbnail.clipToOutline = true
            row.root.contentDescription = activity.getString(R.string.open, video.name)
            row.root.setOnClickListener { open(video, share = false) }
            row.share.contentDescription = activity.getString(R.string.share, video.name)
            row.share.setOnClickListener { open(video, share = true) }
            row.thumbnail to video.uri
        }
        thumbnails = activity.lifecycleScope.launch {
            for ((view, uri) in rows) {
                val bitmap = withContext(Dispatchers.IO) {
                    runCatching {
                        val resolver = activity.contentResolver
                        if (Build.VERSION.SDK_INT >= 29) {
                            resolver.loadThumbnail(uri, Size(240, 180), null)
                        } else {
                            @Suppress("DEPRECATION")
                            MediaStore.Video.Thumbnails.getThumbnail(
                                resolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null
                            )
                        }
                    }.getOrNull()
                }
                view.setImageBitmap(bitmap)
            }
        }
    }

    private fun open(video: SavedVideo, share: Boolean) {
        val action = if (share) {
            Intent(Intent.ACTION_SEND).setType(video.mime).putExtra(Intent.EXTRA_STREAM, video.uri)
        } else {
            Intent(Intent.ACTION_VIEW).setDataAndType(video.uri, video.mime)
        }
        action.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(if (share) Intent.createChooser(action, null) else action)
        } catch (_: RuntimeException) {
            Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
            refresh()
        }
    }
}
