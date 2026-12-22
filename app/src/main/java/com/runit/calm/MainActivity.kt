package com.runit.calm

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private val names = listOf("YouTube", "Instagram")
    private val homes = listOf("https://m.youtube.com/", "https://www.instagram.com/")
    private val allowedHosts = listOf(
        "youtube.com", "youtu.be", "google.com", "instagram.com", "facebook.com"
    )

    private val webViews = mutableListOf<WebView>()
    private val tabs = mutableListOf<TextView>()
    private var current = 0

    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val filterScript by lazy {
        assets.open("filter.js").bufferedReader().use { it.readText() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        root.fitsSystemWindows = true

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL

        val pages = FrameLayout(this)
        content.addView(pages, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val bar = LinearLayout(this)
        bar.setBackgroundColor(Color.parseColor("#101418"))
        content.addView(bar, LinearLayout.LayoutParams(MATCH, dp(52)))

        for (i in names.indices) {
            val web = createWebView()
            web.visibility = View.GONE
            pages.addView(web, FrameLayout.LayoutParams(MATCH, MATCH))
            webViews.add(web)

            val tab = TextView(this)
            tab.text = names[i]
            tab.textSize = 15f
            tab.gravity = Gravity.CENTER
            tab.setOnClickListener { show(i) }
            bar.addView(tab, LinearLayout.LayoutParams(0, MATCH, 1f))
            tabs.add(tab)
        }

        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        show(savedInstanceState?.getInt("tab") ?: 0)
    }

    private fun show(index: Int) {
        // Tapping the open tab again goes back to its home page
        val reselect = index == current && webViews[index].url != null
        webViews[current].onPause()
        current = index

        for (i in webViews.indices) {
            webViews[i].visibility = if (i == index) View.VISIBLE else View.GONE
            tabs[i].setTextColor(Color.parseColor(if (i == index) "#7FD1B9" else "#8A949E"))
        }

        val web = webViews[index]
        web.onResume()
        if (web.url == null || reselect) web.loadUrl(homes[index])
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val host = uri.host ?: ""
                val inside = uri.scheme == "https" &&
                    allowedHosts.any { host == it || host.endsWith(".$it") }
                if (inside) return false
                if (uri.scheme == "https" || uri.scheme == "http") {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (e: ActivityNotFoundException) {
                        // No browser installed
                    }
                }
                // Other schemes (open-in-app links) are ignored
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                view.evaluateJavascript(filterScript, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(filterScript, null)
                CookieManager.getInstance().flush()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                view.evaluateJavascript(filterScript, null)
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                fullscreenView = view
                fullscreenCallback = callback
                content.visibility = View.GONE
                root.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
                window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            }

            override fun onHideCustomView() {
                fullscreenView?.let { root.removeView(it) }
                fullscreenView = null
                fullscreenCallback = null
                content.visibility = View.VISIBLE
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    startActivityForResult(params.createIntent(), FILE_REQUEST)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }
        return web
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_REQUEST) {
            fileCallback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            )
            fileCallback = null
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val web = webViews[current]
        when {
            fullscreenView != null -> fullscreenCallback?.onCustomViewHidden()
            web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", current)
    }

    override fun onPause() {
        super.onPause()
        webViews[current].onPause()
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        webViews[current].onResume()
    }

    override fun onDestroy() {
        webViews.forEach { it.destroy() }
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val FILE_REQUEST = 1
    }
}
