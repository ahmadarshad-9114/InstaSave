package com.example.instasave

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface Transfer {
    data object Idle : Transfer
    data class Active(
        val link: VideoLink,
        val quality: Quality,
        val progress: Progress = Progress(Phase.PREPARING)
    ) : Transfer
    data class Failed(@param:StringRes val message: Int) : Transfer
    data class Saved(val uri: Uri) : Transfer
}

/** One transfer at a time. The activity can stop or rotate while the service owns the work. */
@Singleton
class Downloads @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val current = MutableStateFlow<Transfer>(Transfer.Idle)
    val state = current.asStateFlow()

    fun start(link: VideoLink, quality: Quality) {
        if (current.value is Transfer.Active) return
        current.value = Transfer.Active(link, quality)
        try {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        } catch (_: RuntimeException) {
            current.value = Transfer.Failed(R.string.cannot_start)
        }
    }

    fun cancel() {
        if (current.value is Transfer.Active) context.startService(cancelIntent())
    }

    fun cancelIntent() = Intent(context, DownloadService::class.java).setAction(CANCEL)

    fun clearMessage() {
        if (current.value !is Transfer.Active) current.value = Transfer.Idle
    }

    internal fun update(state: Transfer) {
        current.value = state
    }

    companion object {
        const val CANCEL = "com.example.instasave.CANCEL"
    }
}

@get:StringRes
val Phase.label: Int get() = when (this) {
    Phase.PREPARING -> R.string.preparing
    Phase.DOWNLOADING -> R.string.downloading
    Phase.MERGING -> R.string.merging
    Phase.SAVING -> R.string.saving
    Phase.CANCELLING -> R.string.cancelling
}

@StringRes
internal fun failureMessage(error: Exception): Int {
    val message = error.message.orEmpty().lowercase()
    return when {
        error is SecurityException -> R.string.cannot_save
        "no space" in message || "enospc" in message -> R.string.full_storage
        "timed out" in message || "network is unreachable" in message ||
            "name resolution" in message || "getaddrinfo" in message ||
            "no address associated" in message || "unable to resolve" in message -> R.string.check_connection
        "login" in message || "log in" in message || "sign in" in message ||
            "private" in message || "cookies" in message || "403" in message -> R.string.restricted
        error is java.io.IOException -> R.string.cannot_save
        "unsupported url" in message || "not a valid url" in message -> R.string.bad_link
        else -> R.string.video_unavailable
    }
}
