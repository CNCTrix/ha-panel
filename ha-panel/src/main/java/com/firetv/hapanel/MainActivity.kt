package com.firetv.hapanel

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject

/**
 * Full-screen WebView for a Home Assistant dashboard.
 * URL and long-lived token come from Settings. When the network drops, the page is
 * retried every 5 s and reloaded as soon as the network comes back.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var store: SettingsStore
    private lateinit var webView: WebView
    private lateinit var statusView: TextView
    private lateinit var settingsButton: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private var isOnline = true
    private var resumed = false
    private var currentUrl = ""
    private var currentToken = ""
    private var pageError = false
    private var tokenReloadDone = false
    private var offlineNoticeShown = false
    private var lastBackPressMs = 0L

    private var backKeyDown = false
    private var backLongPressFired = false
    private var backDownRunnable: Runnable? = null

    private val retryTicker = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 5000)
            if (!resumed) return
            refreshNetworkState()
            if (isOnline && pageError && !offlineNoticeShown) {
                loadDashboard()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsStore(this)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        statusView = findViewById(R.id.statusView)
        settingsButton = findViewById(R.id.settingsButton)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersive()

        settingsButton.setOnClickListener { openSettings() }
        settingsButton.setOnLongClickListener {
            openSettings()
            true
        }

        setupWebView()

        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        registerNetworkCallback()
        handler.postDelayed(retryTicker, 5000)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.BLACK)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = HaWebViewClient()
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        applyImmersive()
        isOnline = checkOnline()
        webView.onResume()
        loadDashboard()
        if (currentUrl.isEmpty()) settingsButton.requestFocus() else webView.requestFocus()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        // Cancel any pending long press and forget a held Back key, so a hold that
        // opened Settings cannot fire again after we return.
        cancelBackLongPress()
        backKeyDown = false
        lastBackPressMs = 0L
        webView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        networkCallback?.let {
            try {
                connectivityManager?.unregisterNetworkCallback(it)
            } catch (_: Exception) {
                // Callback was already removed.
            }
        }
        networkCallback = null
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.destroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersive()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // D-pad path to the corner Settings button: at the top of the page, Up focuses it.
        // Down moves focus back into the WebView.
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && webView.hasFocus() &&
                !webView.canScrollVertically(-1)
            ) {
                settingsButton.requestFocus()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && settingsButton.hasFocus()) {
                webView.requestFocus()
                return true
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    // Only the first key-down of a press starts the long-press timer.
                    // Held-key repeats are consumed and do nothing.
                    if (event.repeatCount == 0 && !backKeyDown) {
                        backKeyDown = true
                        backLongPressFired = false
                        val runnable = Runnable {
                            backDownRunnable = null
                            backLongPressFired = true
                            if (resumed && !isFinishing && !isDestroyed) openSettings()
                        }
                        backDownRunnable = runnable
                        handler.postDelayed(runnable, BACK_LONG_PRESS_MS)
                    }
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    // Ignore a stray key-up whose key-down we never handled (for example
                    // the release of the hold that opened Settings).
                    if (!backKeyDown) return true
                    backKeyDown = false
                    val longPressFired = backLongPressFired
                    cancelBackLongPress()
                    if (!longPressFired) handleShortBack()
                    return true
                }
            }
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_UP) {
            openSettings()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun cancelBackLongPress() {
        backDownRunnable?.let { handler.removeCallbacks(it) }
        backDownRunnable = null
        backLongPressFired = false
    }

    private fun handleShortBack() {
        if (webView.canGoBack()) {
            webView.goBack()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastBackPressMs < 2000) {
            finish()
        } else {
            lastBackPressMs = now
            Toast.makeText(this, R.string.back_again_to_exit, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun applyImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showStatus(text: String) {
        statusView.text = text
        statusView.visibility = View.VISIBLE
    }

    private fun hideStatus() {
        statusView.visibility = View.GONE
    }

    /** Reads settings and loads the dashboard. Shows a message when no URL is set or offline. */
    private fun loadDashboard() {
        if (!resumed) return
        currentUrl = SettingsStore.normalizeUrl(store.dashboardUrl)
        currentToken = store.token.trim()
        tokenReloadDone = false
        pageError = false

        if (currentUrl.isEmpty()) {
            offlineNoticeShown = false
            webView.loadUrl("about:blank")
            showStatus(getString(R.string.setup_needed))
            return
        }

        isOnline = checkOnline()
        if (!isOnline) {
            offlineNoticeShown = true
            showStatus(getString(R.string.no_network))
            return
        }

        offlineNoticeShown = false
        showStatus(getString(R.string.loading))
        webView.loadUrl(currentUrl)
    }

    private fun checkOnline(): Boolean {
        val cm = connectivityManager ?: return false
        return try {
            val network = cm.activeNetwork ?: return false
            cm.getNetworkCapabilities(network) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun registerNetworkCallback() {
        val cm = connectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handler.post {
                    if (!resumed) return@post
                    isOnline = true
                    if (offlineNoticeShown || pageError || statusView.visibility == View.VISIBLE) {
                        offlineNoticeShown = false
                        loadDashboard()
                    }
                }
            }

            override fun onLost(network: Network) {
                handler.post { refreshNetworkState() }
            }
        }
        try {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (_: Exception) {
            // The 5 s ticker still detects network changes.
        }
    }

    private fun refreshNetworkState() {
        if (!resumed) return
        val online = checkOnline()
        if (!online) {
            isOnline = false
            if (!offlineNoticeShown && currentUrl.isNotEmpty()) {
                offlineNoticeShown = true
                showStatus(getString(R.string.no_network))
            }
        } else if (offlineNoticeShown || !isOnline) {
            isOnline = true
            offlineNoticeShown = false
            loadDashboard()
        }
    }

    /**
     * Home Assistant keeps its login tokens in localStorage under "hassTokens".
     * We seed that entry with the long-lived token, then reload once so the dashboard
     * opens without the login page. If the token is rejected, HA's own login page stays.
     */
    private fun seedTokenScript(url: String, token: String): String {
        val origin = SettingsStore.originOf(url) ?: ""
        val originJs = JSONObject.quote(origin)
        val tokenJs = JSONObject.quote(token)
        return "(function(){" +
            "try{" +
            "var t={hassUrl:$originJs,clientId:$originJs+'/'," +
            "expires:Date.now()+315360000000," +
            "refresh_token:$tokenJs,access_token:$tokenJs,expires_in:315360000};" +
            "var cur=null;try{cur=JSON.parse(window.localStorage.getItem('hassTokens')||'null');}catch(e){}" +
            "if(cur&&cur.access_token===t.access_token&&(cur.expires||0)>Date.now()+86400000){return 'ok';}" +
            "window.localStorage.setItem('hassTokens',JSON.stringify(t));return 'seeded';" +
            "}catch(e){return 'err';}" +
            "})()"
    }

    private fun isSameOrigin(a: String, b: String): Boolean {
        val originA = SettingsStore.originOf(a) ?: return false
        val originB = SettingsStore.originOf(b) ?: return false
        return originA == originB
    }

    private inner class HaWebViewClient : WebViewClient() {

        override fun onPageFinished(view: WebView, url: String?) {
            super.onPageFinished(view, url)
            if (url == null) return
            if (pageError) return

            if (currentToken.isNotEmpty() && isSameOrigin(url, currentUrl)) {
                view.evaluateJavascript(seedTokenScript(currentUrl, currentToken)) { result ->
                    if (result == "\"seeded\"" && !tokenReloadDone && !pageError) {
                        tokenReloadDone = true
                        view.reload()
                    }
                }
            }
            if (!pageError && isOnline && statusView.visibility == View.VISIBLE &&
                currentUrl.isNotEmpty()
            ) {
                hideStatus()
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            super.onReceivedError(view, request, error)
            if (!request.isForMainFrame) return
            pageError = true
            val description = error.description?.toString() ?: getString(R.string.unknown_error)
            showStatus(getString(R.string.load_error, description))
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            if (!request.isForMainFrame) return
            if (errorResponse.statusCode >= 500) {
                pageError = true
                showStatus(getString(R.string.load_error, "HTTP ${errorResponse.statusCode}"))
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            pageError = true
            showStatus(getString(R.string.ssl_error))
        }
    }

    companion object {
        private const val BACK_LONG_PRESS_MS = 700L
    }
}
