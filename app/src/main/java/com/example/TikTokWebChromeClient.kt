package com.example

import android.Manifest
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Custom WebChromeClient untuk:
 * 1. Fullscreen video playback (onShowCustomView / onHideCustomView).
 * 2. Menangani window.open() agar tetap terbuka di WebView utama.
 * 3. Mengelola permission camera & microphone untuk fitur TikTok Live.
 */
class TikTokWebChromeClient(
    private val mainWebView: WebView,
    private val fullscreenContainer: FrameLayout,
    private val onFullscreenChanged: (Boolean) -> Unit,
    private val onPermissionRequested: (Array<String>, (Boolean) -> Unit) -> Unit
) : WebChromeClient() {

    private var customView: View? = null
    private var customViewCallback: CustomViewCallback? = null

    val isInFullscreen: Boolean
        get() = customView != null

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view == null) return
        if (customView != null) {
            callback?.onCustomViewHidden()
            return
        }

        customView = view
        customViewCallback = callback

        fullscreenContainer.removeAllViews()
        fullscreenContainer.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        fullscreenContainer.visibility = View.VISIBLE
        mainWebView.visibility = View.INVISIBLE
        onFullscreenChanged(true)
    }

    override fun onHideCustomView() {
        val currentView = customView ?: return
        fullscreenContainer.removeView(currentView)
        fullscreenContainer.visibility = View.GONE
        mainWebView.visibility = View.VISIBLE

        customViewCallback?.onCustomViewHidden()
        customView = null
        customViewCallback = null
        onFullscreenChanged(false)
    }

    fun exitFullscreen() {
        if (isInFullscreen) {
            onHideCustomView()
        }
    }

    /**
     * Redirect semua window.open() ke WebView yang sama (bukan browser eksternal).
     */
    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        val context = view?.context ?: return false
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

        val tempWebView = WebView(context)
        tempWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                wv: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val targetUrl = request?.url?.toString()
                if (!targetUrl.isNullOrBlank()) {
                    mainWebView.loadUrl(targetUrl, DesktopModeHelper.buildDesktopHeaders())
                }
                tempWebView.destroy()
                return true
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(wv: WebView?, url: String?): Boolean {
                if (!url.isNullOrBlank()) {
                    mainWebView.loadUrl(url, DesktopModeHelper.buildDesktopHeaders())
                }
                tempWebView.destroy()
                return true
            }
        }

        transport.webView = tempWebView
        resultMsg.sendToTarget()
        return true
    }

    /**
     * Tangani permintaan kamera/mikrofon dari WebView (mis. TikTok Live).
     */
    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        val resources = request.resources ?: emptyArray()
        val androidPermissions = mutableListOf<String>()

        if (resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
            androidPermissions.add(Manifest.permission.CAMERA)
        }
        if (resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
            androidPermissions.add(Manifest.permission.RECORD_AUDIO)
        }

        if (androidPermissions.isEmpty()) {
            request.grant(resources)
            return
        }

        onPermissionRequested(androidPermissions.toTypedArray()) { granted ->
            if (granted) {
                request.grant(resources)
            } else {
                request.deny()
            }
        }
    }
}
