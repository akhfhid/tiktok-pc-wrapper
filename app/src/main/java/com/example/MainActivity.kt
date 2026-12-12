package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.TikTokMagenta
import com.example.ui.theme.TikTokObsidian
import com.example.ui.theme.TikTokPCViewTheme
import com.example.ui.theme.TikTokSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var styleInjector: MobileStyleInjector
    private lateinit var webChromeClient: TikTokWebChromeClient

    // UI States
    private var showSplash by mutableStateOf(true)
    private var isLoading by mutableStateOf(true)
    private var isRestyleEnabled by mutableStateOf(true)
    private var isOfflineError by mutableStateOf(false)
    private var isFullscreenVideo by mutableStateOf(false)
    private var pendingExternalUrl by mutableStateOf<String?>(null)
    private var showNativeBlockedDialog by mutableStateOf(false)
    private var showSearchDialog by mutableStateOf(false)
    private var showQualityDialog by mutableStateOf(false)
    private var videoQuality by mutableStateOf(VideoQuality.AUTO)
    private var lowMemoryDevice by mutableStateOf(false)

    // Safe area CSS pixels untuk JS/CSS injection
    private var safeTopCssPx: Int = 28
    private var safeBottomCssPx: Int = 24

    // Tracking URL & video stream untuk fitur Download
    private var currentLoadedUrl: String = DesktopModeHelper.EXPLORE_URL
    @Volatile
    private var latestInterceptedVideoUrl: String? = null
    @Volatile
    private var latestDomVideoUrl: String? = null

    private var lastBackPressedMillis: Long = 0L

    // Runtime permission callbacks
    private var pendingWebRtcPermissionCallback: ((Boolean) -> Unit)? = null
    private var pendingDownloadAction: (() -> Unit)? = null

    private val webRtcPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val allGranted = results.values.all { it }
            pendingWebRtcPermissionCallback?.invoke(allGranted)
            pendingWebRtcPermissionCallback = null
        }

    private val legacyStoragePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pendingDownloadAction?.invoke()
            } else {
                Toast.makeText(
                    this,
                    getString(R.string.download_failed_copied),
                    Toast.LENGTH_SHORT
                ).show()
            }
            pendingDownloadAction = null
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Notifikasi opsional; download tetap berjalan meski ditolak
        }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.tiktok_webview)
        fullscreenContainer = findViewById(R.id.fullscreen_video_container)
        val overlayComposeView: ComposeView = findViewById(R.id.overlay_compose_view)
        styleInjector = MobileStyleInjector(applicationContext)

        setupWindowInsetsListener()
        setupWebView()
        setupBackPressHandler()
        refreshRemoteSelectors()

        overlayComposeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
        )
        overlayComposeView.setContent {
            TikTokPCViewTheme {
                // Tutup splash otomatis maksimal 2 detik agar tidak pernah menahan user
                LaunchedEffect(Unit) {
                    delay(1800L)
                    showSplash = false
                }

                TikTokOverlayUi(
                    showSplash = showSplash,
                    isLoading = isLoading,
                    isRestyleEnabled = isRestyleEnabled,
                    isOfflineError = isOfflineError,
                    isFullscreenVideo = isFullscreenVideo,
                    pendingExternalUrl = pendingExternalUrl,
                    showNativeBlockedDialog = showNativeBlockedDialog,
                    showSearchDialog = showSearchDialog,
                    onToggleRestyle = { toggleRestyleMode() },
                    onRetry = { retryCurrentOrExplore() },
                    onSearchSubmit = { query ->
                        showSearchDialog = false
                        if (query.isNotBlank()) {
                            loadUrlSafely(TikTokPages.search(query))
                        }
                    },
                    onDismissSearch = { showSearchDialog = false },
                    qualityDialogSelection = if (showQualityDialog) videoQuality else null,
                    lowMemoryDevice = lowMemoryDevice,
                    onQualitySelected = { quality ->
                        showQualityDialog = false
                        applyVideoQuality(quality)
                    },
                    onDismissQuality = { showQualityDialog = false },
                    onConfirmExternalUrl = { url ->
                        pendingExternalUrl = null
                        openInExternalBrowser(url)
                    },
                    onDismissExternalUrl = { pendingExternalUrl = null },
                    onDismissNativeBlocked = { showNativeBlockedDialog = false }
                )
            }
        }

        val initialUrl = extractTikTokIntentUrl(intent) ?: DesktopModeHelper.EXPLORE_URL
        loadUrlSafely(initialUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newUrl = extractTikTokIntentUrl(intent)
        if (!newUrl.isNullOrBlank()) {
            loadUrlSafely(newUrl)
        }
    }

    @SuppressLint("AddJavascriptInterface")
    private fun setupWebView() {
        webView.setBackgroundColor(AndroidColor.parseColor("#0F0F14"))
        DesktopModeHelper.configureWebSettings(webView)
        CookiePersistence.enablePersistentCookies(webView)
        // Harus sebelum loadUrl pertama: paksa player TikTok memilih H.264 dan
        // batasi resolusi stream sesuai pengaturan "Kualitas video".
        lowMemoryDevice = VideoQualityPrefs.isLowMemoryDevice(this)
        videoQuality = VideoQualityPrefs.get(this)
        styleInjector.installDocumentStartScripts(webView, VideoQualityPrefs.resolveCap(this))

        webView.addJavascriptInterface(TikTokJsBridge(), "TikTokPCBridge")

        webChromeClient = TikTokWebChromeClient(
            mainWebView = webView,
            fullscreenContainer = fullscreenContainer,
            onFullscreenChanged = { fullscreen ->
                isFullscreenVideo = fullscreen
                updateSystemBarsForFullscreen(fullscreen)
            },
            onPermissionRequested = { permissions, callback ->
                handleWebRtcPermissions(permissions, callback)
            }
        )
        webView.webChromeClient = webChromeClient

        webView.webViewClient = TikTokWebViewClient(
            styleInjector = styleInjector,
            isRestyleEnabled = { isRestyleEnabled },
            safeInsetsProvider = { safeTopCssPx to safeBottomCssPx },
            onUrlUpdated = { url ->
                runOnUiThread {
                    currentLoadedUrl = url
                }
            },
            onNativeAppBlocked = {
                runOnUiThread {
                    showNativeBlockedDialog = true
                }
            },
            onExternalLinkRequested = { url ->
                runOnUiThread {
                    pendingExternalUrl = url
                }
            },
            onVideoStreamDetected = { videoUrl ->
                latestInterceptedVideoUrl = videoUrl
            },
            onPageLoadingChanged = { loading ->
                runOnUiThread {
                    isLoading = loading
                    if (!loading) {
                        showSplash = false
                    }
                }
            },
            onMainFrameError = {
                runOnUiThread {
                    isOfflineError = true
                    showSplash = false
                }
            }
        )
    }

    private fun setupWindowInsetsListener() {
        val rootView = findViewById<View>(R.id.root_container)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val density = resources.displayMetrics.density.coerceAtLeast(1f)
            val topInsetPx = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            val bottomInsetPx = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            safeTopCssPx = (topInsetPx / density).toInt()
            safeBottomCssPx = (bottomInsetPx / density).toInt()
            styleInjector.updateSafeInsets(webView, safeTopCssPx, safeBottomCssPx)
            insets
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (webChromeClient.isInFullscreen) {
                        webChromeClient.exitFullscreen()
                        return
                    }
                    if (pendingExternalUrl != null) {
                        pendingExternalUrl = null
                        return
                    }
                    if (showNativeBlockedDialog) {
                        showNativeBlockedDialog = false
                        return
                    }
                    if (webView.canGoBack()) {
                        isOfflineError = false
                        webView.goBack()
                        return
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastBackPressedMillis <= 2000L) {
                        finish()
                    } else {
                        lastBackPressedMillis = now
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.toast_back_to_exit),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    /**
     * Menyegarkan konfigurasi selektor dari GitHub tanpa memblokir UI.
     * Bila berhasil, selektor baru dipakai pada injeksi halaman berikutnya.
     */
    private fun refreshRemoteSelectors() {
        lifecycleScope.launch {
            runCatching { RemoteSelectorConfig.refresh(applicationContext) }
        }
    }

    private fun toggleRestyleMode() {
        val next = !isRestyleEnabled
        isRestyleEnabled = next
        styleInjector.setRestyleEnabled(webView, next)
    }

    private fun loadExploreFyp() {
        latestInterceptedVideoUrl = null
        latestDomVideoUrl = null
        loadUrlSafely(DesktopModeHelper.EXPLORE_URL)
    }

    private fun retryCurrentOrExplore() {
        val target = currentLoadedUrl.ifBlank { DesktopModeHelper.EXPLORE_URL }
        loadUrlSafely(target)
    }

    private fun loadUrlSafely(url: String) {
        currentLoadedUrl = url
        if (!isNetworkAvailable()) {
            isOfflineError = true
            isLoading = false
            showSplash = false
            return
        }
        isOfflineError = false
        // Sisipkan penanda sesi desktop (is_from_webapp=1&sender_device=pc)
        // agar TikTok menyajikan varian web-desktop.
        webView.loadUrl(
            DesktopModeHelper.withDesktopQuery(url),
            DesktopModeHelper.buildDesktopHeaders()
        )
    }

    private fun extractTikTokIntentUrl(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        val scheme = data.scheme?.lowercase().orEmpty()
        val host = data.host?.lowercase().orEmpty()
        if ((scheme == "http" || scheme == "https") && TikTokWebViewClient.isTikTokHost(host)) {
            return data.toString()
        }
        return null
    }

    private fun handleWebRtcPermissions(
        permissions: Array<String>,
        callback: (Boolean) -> Unit
    ) {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            callback(true)
            return
        }
        pendingWebRtcPermissionCallback = callback
        webRtcPermissionLauncher.launch(missing.toTypedArray())
    }

    private fun handleVideoDownloadRequest(pageUrl: String, domVideoUrl: String?) {
        if (!domVideoUrl.isNullOrBlank()) {
            latestDomVideoUrl = domVideoUrl
        }

        // Minta izin notifikasi di Android 13+ secara non-blocking agar progress download terlihat
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val executeDownload = {
            VideoDownloadHelper.downloadOrCopyFallback(
                context = this,
                pageUrl = pageUrl,
                domVideoUrl = domVideoUrl ?: latestDomVideoUrl,
                interceptedVideoUrl = latestInterceptedVideoUrl
            )
        }

        // Android 7–9 (API 24–28) memerlukan WRITE_EXTERNAL_STORAGE untuk DownloadManager public dir
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadAction = executeDownload
            legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            executeDownload()
        }
    }

    private fun openInExternalBrowser(url: String) {
        runCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(Intent.createChooser(browserIntent, getString(R.string.dialog_open_browser)))
        }
    }

    private fun updateSystemBarsForFullscreen(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Simpan pilihan kualitas video lalu muat ulang halaman agar langsung berlaku. */
    private fun applyVideoQuality(quality: VideoQuality) {
        if (quality == videoQuality) return
        videoQuality = quality
        VideoQualityPrefs.set(this, quality)
        styleInjector.setQualityCap(webView, VideoQualityPrefs.resolveCap(this))
        webView.reload()
    }

    /**
     * Memori menipis: pause video di luar layar sekarang juga, dan saat kritis
     * buang cache memori WebView (cache disk tidak disentuh).
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::webView.isInitialized) return
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            webView.evaluateJavascript(
                "window.__tiktokPcTrimMemory && window.__tiktokPcTrimMemory();",
                null
            )
        }
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
        ) {
            webView.clearCache(false)
        }
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
        CookiePersistence.flush()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        CookiePersistence.flush()
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    private inner class TikTokJsBridge {
        @JavascriptInterface
        fun onDownloadRequested(pageUrl: String, domVideoUrl: String?) {
            runOnUiThread {
                handleVideoDownloadRequest(pageUrl, domVideoUrl)
            }
        }

        @JavascriptInterface
        fun onVideoUrlDetected(videoUrl: String) {
            if (videoUrl.startsWith("http://") || videoUrl.startsWith("https://")) {
                latestDomVideoUrl = videoUrl
            }
        }

        @JavascriptInterface
        fun onPageStateChanged(url: String, isVideoPage: Boolean) {
            runOnUiThread {
                currentLoadedUrl = url
                if (!isVideoPage) {
                    latestDomVideoUrl = null
                }
            }
        }

        /**
         * Dipanggil dari tiktok-features.js saat user memilih logout.
         * Menghapus cookie sesi TikTok lalu memuat ulang halaman.
         */
        @JavascriptInterface
        fun logout() {
            runOnUiThread {
                TikTokPages.logout()
                loadUrlSafely(DesktopModeHelper.EXPLORE_URL)
            }
        }

        /** Status login untuk dipakai JS bila diperlukan. */
        @JavascriptInterface
        fun isLoggedIn(): Boolean = TikTokPages.isLoggedIn()

        /**
         * Dipanggil dari tombol search di halaman (tiktok-ux.js).
         * Menampilkan dialog input pencarian native.
         */
        @JavascriptInterface
        fun onSearchRequested() {
            runOnUiThread { showSearchDialog = true }
        }

        /** Dipanggil dari tombol pengaturan di halaman (tiktok-ux.js). */
        @JavascriptInterface
        fun onSettingsRequested() {
            runOnUiThread { showQualityDialog = true }
        }
    }
}

@Composable
private fun TikTokOverlayUi(
    showSplash: Boolean,
    isLoading: Boolean,
    isRestyleEnabled: Boolean,
    isOfflineError: Boolean,
    isFullscreenVideo: Boolean,
    pendingExternalUrl: String?,
    showNativeBlockedDialog: Boolean,
    showSearchDialog: Boolean,
    onToggleRestyle: () -> Unit,
    onRetry: () -> Unit,
    onSearchSubmit: (String) -> Unit,
    onDismissSearch: () -> Unit,
    qualityDialogSelection: VideoQuality?,
    lowMemoryDevice: Boolean,
    onQualitySelected: (VideoQuality) -> Unit,
    onDismissQuality: () -> Unit,
    onConfirmExternalUrl: (String) -> Unit,
    onDismissExternalUrl: () -> Unit,
    onDismissNativeBlocked: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Progress bar tipis di bagian atas saat memuat halaman
        if (isLoading && !isOfflineError && !showSplash && !isFullscreenVideo) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .height(2.5.dp)
                    .align(Alignment.TopCenter),
                color = TikTokCyan,
                trackColor = Color.Transparent
            )
        }

        // Halaman error offline custom dengan tombol Retry
        AnimatedVisibility(
            visible = isOfflineError && !showSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            OfflineErrorOverlay(onRetry = onRetry)
        }

        // Splash screen sederhana dengan logo teks "TikTok PC View"
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            SplashScreenOverlay()
        }

        // Dialog konfirmasi tautan eksternal non-TikTok
        if (pendingExternalUrl != null) {
            AlertDialog(
                onDismissRequest = onDismissExternalUrl,
                containerColor = TikTokSurface,
                title = {
                    Text(
                        text = stringResource(R.string.dialog_external_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.dialog_external_message, pendingExternalUrl),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { onConfirmExternalUrl(pendingExternalUrl) },
                        colors = ButtonDefaults.buttonColors(containerColor = TikTokCyan)
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_open_browser),
                            color = Color(0xFF061316),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissExternalUrl) {
                        Text(stringResource(R.string.dialog_stay_in_app))
                    }
                }
            )
        }

        // Dialog saat attempt membuka app TikTok native diblokir
        if (showNativeBlockedDialog) {
            AlertDialog(
                onDismissRequest = onDismissNativeBlocked,
                containerColor = TikTokSurface,
                title = {
                    Text(
                        text = stringResource(R.string.dialog_native_blocked_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.dialog_native_blocked_message),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onDismissNativeBlocked,
                        colors = ButtonDefaults.buttonColors(containerColor = TikTokMagenta)
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_stay_in_app),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        }

        // Dialog pencarian: TikTok tidak punya halaman /search tanpa query,
        // jadi keyword diminta lewat dialog native sebelum navigasi.
        if (showSearchDialog) {
            var query by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            AlertDialog(
                onDismissRequest = onDismissSearch,
                containerColor = TikTokSurface,
                title = {
                    Text(
                        text = stringResource(R.string.search_dialog_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.search_dialog_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { onSearchSubmit(query.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = TikTokCyan),
                        enabled = query.isNotBlank()
                    ) {
                        Text(
                            text = stringResource(R.string.action_search),
                            color = Color(0xFF061316),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissSearch) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // Dialog pengaturan kualitas video (dibuka dari tombol di halaman).
        if (qualityDialogSelection != null) {
            VideoQualityDialog(
                current = qualityDialogSelection,
                lowMemoryDevice = lowMemoryDevice,
                onSelected = onQualitySelected,
                onDismiss = onDismissQuality
            )
        }
    }
}

@Composable
private fun VideoQualityDialog(
    current: VideoQuality,
    lowMemoryDevice: Boolean,
    onSelected: (VideoQuality) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by androidx.compose.runtime.remember(current) {
        androidx.compose.runtime.mutableStateOf(current)
    }
    val autoDesc = stringResource(
        if (lowMemoryDevice) R.string.quality_auto_desc_low_ram else R.string.quality_auto_desc
    )
    val options = listOf(
        Triple(VideoQuality.AUTO, stringResource(R.string.quality_auto), autoDesc),
        Triple(
            VideoQuality.SAVER,
            stringResource(R.string.quality_saver),
            stringResource(R.string.quality_saver_desc)
        ),
        Triple(
            VideoQuality.HIGH,
            stringResource(R.string.quality_high),
            stringResource(R.string.quality_high_desc)
        )
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TikTokSurface,
        title = {
            Text(
                text = stringResource(R.string.quality_dialog_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                options.forEach { (quality, label, desc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected == quality,
                                onClick = { selected = quality },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == quality, onClick = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(text = label, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelected(selected) },
                colors = ButtonDefaults.buttonColors(containerColor = TikTokCyan)
            ) {
                Text(
                    text = stringResource(R.string.action_apply),
                    color = Color(0xFF061316),
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun SplashScreenOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1A1524),
                        TikTokObsidian
                    )
                )
            )
            .testTag("splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TikTokSurface)
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(TikTokCyan, TikTokMagenta)),
                        shape = RoundedCornerShape(20.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = stringResource(R.string.app_name),
                    tint = TikTokCyan,
                    modifier = Modifier.size(38.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.app_name),
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.splash_subtitle),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun OfflineErrorOverlay(onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TikTokObsidian)
            .padding(24.dp)
            .testTag("offline_error_view"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(TikTokSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.WifiOff,
                    contentDescription = stringResource(R.string.error_offline_title),
                    tint = TikTokMagenta,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = stringResource(R.string.error_offline_title),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.error_offline_desc),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TikTokCyan),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("retry_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = Color(0xFF061316),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_retry),
                    color = Color(0xFF061316),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
