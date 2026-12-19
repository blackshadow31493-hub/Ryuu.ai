package com.ryuu.ai

import android.app.Activity
import android.content.pm.PackageManager
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity
import android.content.Intent
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.WebResourceError
import android.webkit.WebSettings
import android.webkit.JsPromptResult
import android.webkit.JsResult

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var web: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorView: LinearLayout
    private lateinit var errorText: TextView
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private val audioPermissionRequestCode = 4102
    private val prefs by lazy { getSharedPreferences("ryuu", MODE_PRIVATE) }
    private var serverUrl: String
        get() = prefs.getString("server_url", "") ?: ""
        set(value) { prefs.edit().putString("server_url", value.trim().trimEnd('/')).apply() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        buildShell()
        if (serverUrl.isBlank()) showServerSetup() else loadApp()
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(9, 13, 24))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 10, 12, 10)
            setBackgroundColor(Color.rgb(11, 17, 32))
        }
        val title = TextView(this).apply {
            text = "RYUU AI  ·  AI ASSISTANT"
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val serverButton = Button(this).apply {
            text = "Server"
            setOnClickListener { showServerSetup() }
        }
        bar.addView(serverButton)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
        }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val host = Uri.parse(serverUrl).host
                    if (uri.scheme == "https" && uri.host == host) return false
                    if (uri.scheme == "http" && uri.host == host) return false
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) showError(
                        if (!isOnline()) "No internet connection. Check your network and retry."
                        else "Could not reach the Ryuu server. Check the server URL or try again."
                    )
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    request ?: return
                    val originHost = runCatching { Uri.parse(request.origin.toString()).host }.getOrNull()
                    val serverHost = runCatching { Uri.parse(serverUrl).host }.getOrNull()
                    val wantsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    if (originHost != serverHost || !wantsAudio) { request.deny(); return }
                    if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else {
                        pendingWebPermissionRequest = request
                        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), audioPermissionRequestCode)
                    }
                }
                override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?): Boolean {
                    val input = EditText(this@MainActivity).apply { setSingleLine(true); setText(defaultValue ?: "") }
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(message)
                        .setView(input)
                        .setCancelable(false)
                        .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                        .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                        .show()
                    return true
                }
                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage(message)
                        .setCancelable(false)
                        .setPositiveButton("OK") { _, _ -> result?.confirm() }
                        .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                        .show()
                    return true
                }
                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    if (pendingWebPermissionRequest == request) pendingWebPermissionRequest = null
                }
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }
        }
        errorText = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(48, 24, 48, 24)
        }
        val retry = Button(this).apply { text = "Retry"; setOnClickListener { loadApp() } }
        val change = Button(this).apply { text = "Change server"; setOnClickListener { showServerSetup() } }
        errorView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(Color.rgb(9, 13, 24))
            addView(errorText)
            addView(retry)
            addView(change)
        }
        root.addView(bar)
        root.addView(progressBar, LinearLayout.LayoutParams(-1, 3))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(errorView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun showServerSetup() {
        val input = EditText(this).apply {
            setSingleLine(true)
            hint = "https://your-ryuu-server.example.com"
            setText(serverUrl)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setPadding(24, 18, 24, 18)
        }
        AlertDialog.Builder(this)
            .setTitle("Connect Ryuu backend")
            .setMessage("Paste the HTTPS URL where you deployed the Ryuu Node.js backend. The Android app connects to that server.")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Connect") { _, _ ->
                val value = input.text.toString().trim().trimEnd('/')
                val uri = runCatching { Uri.parse(value) }.getOrNull()
                if (uri == null || uri.scheme != "https" || uri.host.isNullOrBlank()) {
                    AlertDialog.Builder(this).setMessage("Please enter a valid HTTPS server URL.").setPositiveButton("OK", null).show()
                } else {
                    serverUrl = value
                    loadApp()
                }
            }
            .show()
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun showError(message: String) {
        errorText.text = message
        web.visibility = View.GONE
        errorView.visibility = View.VISIBLE
    }

    private fun loadApp() {
        if (serverUrl.isBlank()) return
        errorView.visibility = View.GONE
        web.visibility = View.VISIBLE
        if (!isOnline()) { showError("No internet connection. Check your network and retry."); return }
        web.loadUrl(serverUrl)
    }


    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == audioPermissionRequestCode) {
            val request = pendingWebPermissionRequest
            pendingWebPermissionRequest = null
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                request?.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            } else {
                request?.deny()
            }
        }
    }

    override fun onDestroy() {
        pendingWebPermissionRequest?.deny()
        pendingWebPermissionRequest = null
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
