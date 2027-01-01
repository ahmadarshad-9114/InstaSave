package com.example.instasave

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.inputmethod.EditorInfo
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.instasave.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var downloads: Downloads
    @Inject lateinit var library: VideoLibrary
    @Inject lateinit var downloader: VideoDownloader
    private lateinit var ui: ActivityMainBinding
    private lateinit var album: RecentVideos
    private var quality = Quality.BEST
    private var pendingUrl: String? = null
    private var displayingTransfer = false
    private val preferences by lazy { getSharedPreferences("choices", MODE_PRIVATE) }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        val pending = pendingUrl
        pendingUrl = null
        val link = VideoLink.parse(ui.link.text.toString())
        if (pending != null && link?.url == pending) {
            if (library.canSave()) downloads.start(link, quality)
            else showError(R.string.storage_text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setOnExitAnimationListener { screen ->
            screen.view.animate().alpha(0f).setDuration(180L)
                .withEndAction { screen.remove() }.start()
        }
        val darkBars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBars, navigationBarStyle = darkBars)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ViewCompat.setOnApplyWindowInsetsListener(ui.scroll) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val openingKeyboard = insets.isVisible(WindowInsetsCompat.Type.ime()) &&
                safe.bottom > view.paddingBottom && ui.link.hasFocus()
            view.updatePadding(safe.left, safe.top, safe.right, safe.bottom)
            if (openingKeyboard) {
                ui.scroll.post {
                    // Reveal the action as well as the text field. On short landscape windows
                    // keep the field above the keyboard, even if the button needs a scroll.
                    val bottom = ui.panel.bottom + safe.top + safe.bottom - view.height
                    val offset = bottom.coerceIn(0, ui.panel.top)
                    if (offset > ui.scroll.scrollY) ui.scroll.smoothScrollTo(0, offset)
                }
            }
            insets
        }
        ui.brand.text = SpannableString(getString(R.string.app_name)).apply {
            val saveStart = lastIndexOf("Save")
            if (saveStart >= 0) setSpan(ForegroundColorSpan(getColor(R.color.rose)), saveStart, length, 0)
        }
        if (Build.VERSION.SDK_INT >= 28) {
            listOf(ui.brand, ui.headline).forEach { it.typeface = Typeface.create(it.typeface, 800, false) }
        }
        quality = Quality.fromName(preferences.getString("quality", null))
        pendingUrl = savedInstanceState?.getString("pending")
        album = RecentVideos(this, ui, library, savedInstanceState?.getBoolean("expanded") == true)
        setupControls()
        if (savedInstanceState == null) {
            lifecycleScope.launch { downloader.warmUp() }
            val active = downloads.state.value as? Transfer.Active
            if (active != null) ui.link.setText(active.link.url)
            acceptShare(intent)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                album.refresh()
                downloads.state.collect { render(it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("expanded", album.expanded)
        outState.putString("pending", pendingUrl)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptShare(intent)
    }

    private fun acceptShare(source: Intent) {
        if (source.action != Intent.ACTION_SEND || source.type != "text/plain") return
        pendingUrl = null
        val text = runCatching { source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
        fillLink(text)
        ui.scroll.scrollTo(0, 0)
    }

    private fun setupControls() = with(ui) {
        help.setOnClickListener {
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.help).setMessage(R.string.instructions)
                .setNeutralButton(R.string.licenses) { _, _ -> showCredits() }
                .setPositiveButton(R.string.got_it, null).show()
        }
        link.doAfterTextChanged {
            paste.isVisible = it.isNullOrBlank()
            clear.isVisible = !paste.isVisible
            if (downloads.state.value !is Transfer.Active) {
                downloads.clearMessage()
                status.isVisible = false
            }
        }
        link.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            hideKeyboard()
            true
        }
        paste.setOnClickListener {
            val clipboard = getSystemService(ClipboardManager::class.java)
            val text = runCatching { clipboard.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
            if (text.isNullOrBlank()) showError(R.string.empty_clipboard) else fillLink(text)
        }
        clear.setOnClickListener {
            link.text.clear()
            hideKeyboard()
        }
        this.quality.text = qualityName(this@MainActivity.quality)
        qualityRow.setOnClickListener { showQualityMenu() }
        download.setOnClickListener {
            hideKeyboard()
            if (downloads.state.value is Transfer.Active) downloads.cancel() else begin()
        }
    }

    private fun showCredits() {
        lifecycleScope.launch {
            val credits = withContext(Dispatchers.IO) {
                listOf(R.raw.manrope_license, R.raw.inter_license).joinToString("\n\n") { id ->
                    resources.openRawResource(id).bufferedReader().use { it.readText() }
                }
            }
            if (!isFinishing && !isDestroyed) {
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle(R.string.licenses)
                    .setMessage(getString(R.string.credits) + "\n\n" + credits)
                    .setPositiveButton(android.R.string.ok, null).show()
            }
        }
    }

    private fun fillLink(text: String?) {
        val link = text?.let { VideoLink.parse(it) }
        ui.link.setText(link?.url.orEmpty())
        if (link == null && downloads.state.value !is Transfer.Active) {
            downloads.update(Transfer.Failed(R.string.bad_link))
        }
        hideKeyboard()
    }

    private fun hideKeyboard() {
        WindowInsetsControllerCompat(window, ui.root).hide(WindowInsetsCompat.Type.ime())
        ui.link.clearFocus()
    }

    private fun qualityName(option: Quality): String =
        option.resolution?.let { getString(R.string.resolution, it) } ?: getString(R.string.best)

    private fun showQualityMenu() {
        hideKeyboard()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.quality)
            .setSingleChoiceItems(Quality.entries.map(::qualityName).toTypedArray(), quality.ordinal) { dialog, i ->
                quality = Quality.entries[i]
                ui.quality.text = qualityName(quality)
                preferences.edit { putString("quality", quality.name) }
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun begin() {
        val link = VideoLink.parse(ui.link.text.toString()) ?: return showError(R.string.bad_link)
        ui.link.setText(link.url)
        when {
            !library.canSave() -> {
                pendingUrl = link.url
                when {
                    shouldShowRequestPermissionRationale(WRITE) -> showStoragePrompt(false)
                    preferences.getBoolean("storageAsked", false) -> showStoragePrompt(true)
                    else -> requestStorage()
                }
            }
            Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !preferences.getBoolean("notificationsAsked", false) -> {
                pendingUrl = link.url
                preferences.edit { putBoolean("notificationsAsked", true) }
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> downloads.start(link, quality)
        }
    }

    private fun requestStorage() {
        preferences.edit { putBoolean("storageAsked", true) }
        permission.launch(WRITE)
    }

    private fun showStoragePrompt(permanent: Boolean) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.storage_title)
            .setMessage(R.string.storage_text)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(if (permanent) R.string.settings else R.string.continue_label) { _, _ ->
                if (permanent) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                } else {
                    pendingUrl = VideoLink.parse(ui.link.text.toString())?.url
                    requestStorage()
                }
            }.show()
    }

    private fun showError(message: Int) {
        if (downloads.state.value is Transfer.Active) return
        ui.status.setTextColor(getColor(R.color.error_text))
        ui.status.setText(message)
        ui.status.isVisible = true
    }

    private fun render(state: Transfer) = with(ui) {
        val active = state as? Transfer.Active
        val busy = active != null
        qualityRow.isEnabled = !busy
        download.isEnabled = active?.progress?.phase != Phase.CANCELLING && active?.progress?.phase != Phase.SAVING
        if (busy != displayingTransfer) {
            displayingTransfer = busy
            download.setText(if (busy) R.string.cancel else R.string.download)
            download.setIconResource(if (busy) R.drawable.ic_clear else R.drawable.ic_download)
            download.setBackgroundResource(if (busy) R.drawable.button_paste else R.drawable.button_download)
        }
        progress.isVisible = busy
        status.setTextColor(getColor(R.color.white))
        when (state) {
            is Transfer.Active -> {
                val amount = state.progress.percent
                progress.isIndeterminate = amount == null
                if (amount != null) progress.setProgressCompat(amount, false)
                status.text = if (amount == null) getString(state.progress.phase.label)
                    else getString(R.string.percent, amount)
                status.isVisible = true
            }
            is Transfer.Saved -> {
                status.setTextColor(getColor(R.color.success_text))
                status.setText(R.string.saved)
                status.isVisible = true
                album.refresh()
            }
            is Transfer.Failed -> showError(state.message)
            Transfer.Idle -> status.isVisible = false
        }
    }

    private companion object {
        const val WRITE = Manifest.permission.WRITE_EXTERNAL_STORAGE
    }
}
