package com.robiulislam723.dsh

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.HttpAuthHandler
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * A thin, trustworthy shell around the DeepSeek Harness web UI.
 *
 * The web app is the product; this activity only gives it a home screen icon, a
 * full-screen WebView, the HTTP basic-auth gate the reverse proxy asks for, and
 * file uploads for the composer.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var prefs: SharedPreferences

    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult
            filePathCallback = null
            callback.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        val root = FrameLayout(this)
        webView = WebView(this)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }

        root.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            progress,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(3)
            )
        )
        setContentView(root)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString DSHAndroid/1.0"
        }
        webView.setBackgroundColor(0xFF0B1220.toInt())
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.isVerticalScrollBarEnabled = true

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                // Everything on our own origin stays inside the app.
                if (url.host == HOST) return false
                return openOutside(url)
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse
            ) {
                // DSH answers 401 on "/" until the browser holds a launch-token
                // session. Send the user to the small page that offers the login
                // link instead of leaving the raw error text on screen.
                if (errorResponse.statusCode == 401 &&
                    request.isForMainFrame &&
                    request.url.host == HOST &&
                    request.url.path.orEmpty().let { it.isEmpty() || it == "/" } &&
                    prefs.getBoolean(KEY_SHOWED_LOGIN, false).not()
                ) {
                    prefs.edit().putBoolean(KEY_SHOWED_LOGIN, true).apply()
                    view.loadUrl("$BASE/relogin")
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                if (request.url.host != HOST) return
                view.loadDataWithBaseURL(
                    null,
                    offlinePage(),
                    "text/html",
                    "utf-8",
                    null
                )
            }

            /**
             * The reverse proxy asks for HTTP basic auth before DSH ever sees the
             * request. Remember the credentials so this dialog appears only once.
             */
            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String,
                realm: String
            ) {
                val user = prefs.getString(KEY_USER, DEFAULT_USER).orEmpty()
                val pass = prefs.getString(KEY_PASS, null)

                if (!pass.isNullOrEmpty()) {
                    handler.proceed(user, pass)
                    return
                }

                val passwordField = EditText(this@MainActivity).apply {
                    hint = getString(R.string.password_hint)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                }

                AlertDialog.Builder(this@MainActivity)
                    .setTitle(R.string.auth_title)
                    .setMessage(getString(R.string.auth_message, host))
                    .setView(passwordField)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val entered = passwordField.text.toString()
                        prefs.edit().putString(KEY_USER, user).putString(KEY_PASS, entered).apply()
                        handler.proceed(user, entered)
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> handler.cancel() }
                    .setOnCancelListener { handler.cancel() }
                    .show()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    fileChooser.launch(params.createIntent())
                    true
                } catch (e: ActivityNotFoundException) {
                    filePathCallback = null
                    false
                }
            }

            override fun onJsAlert(
                view: WebView,
                url: String,
                message: String,
                result: JsResult
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(
                view: WebView,
                url: String,
                message: String,
                result: JsResult
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }

        webView.setDownloadListener { url, _, _, _, _ ->
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(BASE)
        }
    }

    private fun openOutside(url: Uri): Boolean = try {
        startActivity(Intent(Intent.ACTION_VIEW, url))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun offlinePage(): String = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>
          html,body{height:100%;margin:0}
          body{display:flex;align-items:center;justify-content:center;background:#0b1220;color:#e5e7eb;
               font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;padding:24px}
          .c{max-width:360px;text-align:center}
          h1{font-size:18px;margin:0 0 8px}
          p{font-size:13.5px;line-height:1.6;color:#94a3b8;margin:0}
          button{margin-top:18px;background:#4f46e5;color:#fff;border:0;border-radius:10px;
                 padding:12px 18px;font-weight:700;font-size:14px}
        </style></head>
        <body><div class="c">
          <h1>DSH is not reachable</h1>
          <p>The PC that runs DeepSeek Harness looks offline, or the tunnel is down. Start the PC, then try again.</p>
          <button onclick="location.replace('$BASE')">Retry</button>
        </div></body></html>
    """.trimIndent()

    companion object {
        private const val HOST = "dsh.rayanstorebd.com"
        private const val BASE = "https://$HOST"
        private const val PREFS = "dsh"
        private const val KEY_USER = "auth_user"
        private const val KEY_PASS = "auth_pass"
        private const val KEY_SHOWED_LOGIN = "showed_login"
        private const val DEFAULT_USER = "dsh"
    }
}
