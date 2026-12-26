package com.firetv.hapanel

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Settings screen: dashboard URL, long-lived access token and a connection test. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var store: SettingsStore
    private lateinit var urlEdit: EditText
    private lateinit var tokenEdit: EditText
    private lateinit var statusText: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsStore(this)
        setContentView(R.layout.activity_settings)

        urlEdit = findViewById(R.id.urlEdit)
        tokenEdit = findViewById(R.id.tokenEdit)
        statusText = findViewById(R.id.statusText)

        urlEdit.setText(store.dashboardUrl)
        tokenEdit.setText(store.token)

        findViewById<View>(R.id.btnSave).setOnClickListener { save() }
        findViewById<View>(R.id.btnTest).setOnClickListener { testConnection() }

        urlEdit.requestFocus()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun save() {
        val url = SettingsStore.normalizeUrl(urlEdit.text.toString())
        if (url.isNotEmpty() && !SettingsStore.isValidUrl(url)) {
            showStatus(getString(R.string.bad_url), isError = true)
            return
        }
        store.save(url, tokenEdit.text.toString().trim())
        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun testConnection() {
        val url = SettingsStore.normalizeUrl(urlEdit.text.toString())
        val token = tokenEdit.text.toString().trim()
        if (url.isEmpty()) {
            showStatus(getString(R.string.enter_url_first), isError = true)
            return
        }
        if (!SettingsStore.isValidUrl(url)) {
            showStatus(getString(R.string.bad_url), isError = true)
            return
        }
        showStatus(getString(R.string.testing), isError = false)

        executor.execute {
            val (message, ok) = runTest(url, token)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                showStatus(message, isError = !ok)
            }
        }
    }

    /** With a token: GET <origin>/api/ with the Bearer header. Without: GET the dashboard URL. */
    private fun runTest(url: String, token: String): Pair<String, Boolean> {
        var connection: HttpURLConnection? = null
        return try {
            val origin = SettingsStore.originOf(url)
            val testUrl = if (token.isNotEmpty() && origin != null) "$origin/api/" else url
            connection = (URL(testUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "HAPanel/1.0")
                if (token.isNotEmpty()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            val code = connection.responseCode
            when {
                code in 200..299 && token.isNotEmpty() ->
                    getString(R.string.test_ok_token, code) to true
                code in 200..299 ->
                    getString(R.string.test_ok_no_token, code) to true
                (code == 401 || code == 403) && token.isNotEmpty() ->
                    getString(R.string.test_unauthorized, code) to false
                else -> getString(R.string.test_http_error, code) to false
            }
        } catch (e: Exception) {
            val detail = "${e.javaClass.simpleName}: ${e.message ?: "failed"}"
            getString(R.string.test_failed, detail) to false
        } finally {
            connection?.disconnect()
        }
    }

    private fun showStatus(text: String, isError: Boolean) {
        statusText.text = text
        statusText.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.error else R.color.ok)
        )
        statusText.visibility = View.VISIBLE
    }
}
