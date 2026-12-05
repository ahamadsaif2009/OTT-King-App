package com.vauth.webviewapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.util.Log
import android.view.Gravity
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat


/**
 * WebView app with floating navigation buttons.
 * 
 * Created by: https://github.com/vauth
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        private const val DEFAULT_URL = "https://example.com"
        private const val GITHUB_URL = "https://github.com/vauth/android-web"
    }

    private var webView: WebView? = null
    private var progressBar: ProgressBar? = null
    private var container: FrameLayout? = null
    private var loadingOverlay: FrameLayout? = null
    private var fabGithub: View? = null
    private var fabBack: View? = null
    private var fabForward: View? = null
    private var isPlayerLocked = false
    private var playerLockOverlay: FrameLayout? = null
    private var isVideoFullscreen = false
    private var previousScreenBrightness = -1f
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var geolocationCallback: GeolocationPermissions.Callback? = null
    private var geolocationOrigin: String? = null
    private var pendingPermissionRequest: PermissionRequest? = null
    private var isDestroyed = false
    private var isFirstPageLoad = true

    // File chooser launcher
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clipData = data?.clipData
                val uris = if (clipData != null) {
                    // Multiple files selected
                    (0 until clipData.itemCount).map { 
                        clipData.getItemAt(it).uri 
                    }.toTypedArray()
                } else {
                    // Single file selected
                    data?.data?.let { arrayOf(it) } ?: arrayOf()
                }
                fileUploadCallback?.onReceiveValue(uris)
            } else {
                fileUploadCallback?.onReceiveValue(null)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling file chooser result", e)
            fileUploadCallback?.onReceiveValue(null)
        } finally {
            fileUploadCallback = null
        }
    }

    // Permission request launcher for geolocation
    private val geolocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        try {
            val locationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            
            geolocationCallback?.invoke(geolocationOrigin, locationGranted, false)
        } catch (e: Exception) {
            Log.e(TAG, "Error handling geolocation permission result", e)
            geolocationCallback?.invoke(geolocationOrigin, false, false)
        } finally {
            geolocationCallback = null
            geolocationOrigin = null
        }
    }

    // Permission request launcher for camera/microphone
    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        try {
            val allGranted = permissions.values.all { it }
            
            pendingPermissionRequest?.let { request ->
                if (allGranted) {
                    request.grant(request.resources)
                } else {
                    request.deny()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling media permission result", e)
            pendingPermissionRequest?.deny()
        } finally {
            pendingPermissionRequest = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            // Create the layout programmatically
            container = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            
            // Create WebView
            webView = WebView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            
            // Create progress bar
            progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    8
                ).apply {
                    gravity = Gravity.TOP
                }
                isIndeterminate = false
                max = 100
                progressDrawable?.setColorFilter(
                    ContextCompat.getColor(context, R.color.progressBarColor),
                    android.graphics.PorterDuff.Mode.SRC_IN
                )
            }
            
            
            // Create OTT King branded loading overlay
            loadingOverlay = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.rgb(10, 10, 18))
                visibility = View.VISIBLE

                val content = android.widget.LinearLayout(context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                }

                val logo = android.widget.ImageView(context).apply {
                    setImageResource(R.drawable.file_000000009af4820bb3543d3c2a15d03d)
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        resources.getDimensionPixelSize(R.dimen.fab_size) * 3,
                        resources.getDimensionPixelSize(R.dimen.fab_size) * 3
                    )
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                }

                val title = android.widget.TextView(context).apply {
                    text = "OTT KING"
                    setTextColor(android.graphics.Color.WHITE)
                    textSize = 28f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(0, 20, 0, 0)
                }

                

                content.addView(logo)
                content.addView(title)
                
                val credit = android.widget.TextView(context).apply {
    text = "PRODUCED BY"
    setTextColor(android.graphics.Color.LTGRAY)
    setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
    textSize = 15f
    gravity = Gravity.CENTER
    setPadding(0, 38, 0, 0)
}

val creator = android.widget.TextView(context).apply {
    text = "SAIF"
    setTextColor(android.graphics.Color.WHITE)
    textSize = 20f
    setTypeface(null, android.graphics.Typeface.BOLD)
    gravity = Gravity.CENTER
    setPadding(0, 6, 0, 0)
}

content.addView(credit)
content.addView(creator)
                addView(content)
            }

            container?.addView(webView )
            container?.addView(progressBar)
            container?.addView(loadingOverlay)
            
            // Create floating action buttons
            
            
            setContentView(container)
            
            // Setup back press handling after views are created
            setupBackPressHandler()
            
            setupWebView()
            
            // Load OTT King Home Screen
webView?.loadUrl("file:///android_asset/index.html")
        
        } catch (e: Exception) {
            Log.e(TAG, "Critical error in onCreate", e)
            Toast.makeText(this, "Failed to initialize app: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    

    
private fun setupBackPressHandler() {
    try {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPlayerLocked) {
                    return
                }

                try {
                    webView?.evaluateJavascript("handleAndroidBack();") { result ->
                        if (result != "true") {
                            android.app.AlertDialog.Builder(this@MainActivity)
                                .setTitle("Exit OTT King?")
                                .setMessage("Are you sure you want to exit?")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Exit") { _, _ ->
                                    finish()
                                }
                                .show()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling back press", e)
                }
            }
        })
    } catch (e: Exception) {
        Log.e(TAG, "Error setting up back press handler", e)
    }
}


    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        try {
            val settings = webView?.settings
            if (settings == null) {
                Log.e(TAG, "WebView settings is null, cannot configure")
                return
            }
            
            settings.apply {
                // Enable JavaScript
                javaScriptEnabled = true
                
                // Enable DOM storage for persistent data
                domStorageEnabled = true
                
                // Enable database storage
                databaseEnabled = true
                
                // Allow file access
                allowFileAccess = true
                allowContentAccess = true
                
                // Enable zoom controls (hidden)
                builtInZoomControls = true
                displayZoomControls = false
                
                // Support viewport meta tag
                useWideViewPort = true
                loadWithOverviewMode = true
                
                // Enable media playback without gesture
                mediaPlaybackRequiresUserGesture = false
                
                // Enable mixed content
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                
                // Cache settings - use cache when available for better performance
                cacheMode = WebSettings.LOAD_DEFAULT
                
                // Enable geolocation
                setGeolocationEnabled(true)
                
                // Support multiple windows for popups
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                
                // Set user agent to indicate mobile app
                userAgentString = "$userAgentString WebViewApp/1.0"
            }
            
            // Enable cookie persistence for login sessions
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(webView, true)
            }
            
// ANDROID BRIGHTNESS BRIDGE
webView?.addJavascriptInterface(object {
    @android.webkit.JavascriptInterface
    fun setPlayerBrightness(value: Int) {
        runOnUiThread {
            val params = window.attributes
            params.screenBrightness =
                (value.coerceIn(10, 100) / 100f)
            window.attributes = params
        }
    }
}, "Android")

        } catch (e: Exception) {
            Log.e(TAG, "Error configuring WebView settings", e)
        }
        
        // Custom WebViewClient for handling navigation
        webView?.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                try {
                    super.onPageStarted(view, url, favicon)
                    progressBar?.visibility = View.VISIBLE
                } catch (e: Exception) {
                    Log.e(TAG, "Error in onPageStarted", e)
                }
            }
            
            
override fun onPageFinished(view: WebView?, url: String?) {
    try {
        super.onPageFinished(view, url)
        progressBar?.visibility = View.GONE

        // Keep OTT King splash screen visible for 2 seconds
        if (isFirstPageLoad) {
            loadingOverlay?.postDelayed({
                loadingOverlay?.visibility = View.GONE
            }, 2000)

            isFirstPageLoad = false
        }
    } catch (e: Exception) {
        Log.e(TAG, "Error in onPageFinished", e)
    }
}

            
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                try {
                    val url = request?.url?.toString() ?: return false
                    
                    // Handle special URLs (tel:, mailto:, etc.)
                    if (url.startsWith("tel:") || url.startsWith("mailto:") || 
                        url.startsWith("sms:") || url.startsWith("whatsapp:")) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (e: Exception) {
                            Log.e(TAG, "Cannot open special link: $url", e)
                            Toast.makeText(this@MainActivity, "Cannot open this link", Toast.LENGTH_SHORT).show()
                        }
                        return true
                    }
                    
                    // Handle external app links
                    if (url.startsWith("intent:")) {
                        try {
                            val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                            startActivity(intent)
                        } catch (e: Exception) {
                            Log.e(TAG, "Cannot parse intent URL: $url", e)
                            // Fallback to browser
                        }
                        return true
                    }
                    
                    // Load URL in WebView
                    return false
                } catch (e: Exception) {
                    Log.e(TAG, "Error in shouldOverrideUrlLoading", e)
                    return false
                }
            }
            
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                try {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        // Show error for main frame only
                        progressBar?.visibility = View.GONE
                        // Hide loading overlay on error
                        if (isFirstPageLoad) {
                            loadingOverlay?.visibility = View.GONE
                            isFirstPageLoad = false
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            Log.e(TAG, "WebView error: ${error?.description}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in onReceivedError", e)
                }
            }
        }
        
        // Custom WebChromeClient for handling permissions, file uploads, etc.
        webView?.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                try {
                    progressBar?.progress = newProgress
                    if (newProgress == 100) {
                        progressBar?.visibility = View.GONE
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in onProgressChanged", e)
                }
            }
            
            // Handle file uploads
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                try {
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = filePathCallback
                    
                    val intent = fileChooserParams?.createIntent()
                    if (intent != null) {
                        fileChooserLauncher.launch(intent)
                    } else {
                        val chooserIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        fileChooserLauncher.launch(chooserIntent)
                    }
                    return true
                } catch (e: Exception) {
                    Log.e(TAG, "Error showing file chooser", e)
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
            }
            
            // Handle geolocation permission
            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                try {
                    geolocationOrigin = origin
                    geolocationCallback = callback
                    
                    val permissions = arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                    
                    if (hasPermissions(permissions)) {
                        callback?.invoke(origin, true, false)
                    } else {
                        geolocationPermissionLauncher.launch(permissions)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling geolocation permission", e)
                    callback?.invoke(origin, false, false)
                }
            }
            
            // Handle popups / new windows
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                try {
                    if (resultMsg == null) {
                        Log.w(TAG, "resultMsg is null in onCreateWindow")
                        return false
                    }
                    
                    val transport = resultMsg.obj as? WebView.WebViewTransport
                    if (transport == null) {
                        Log.w(TAG, "transport is null in onCreateWindow")
                        return false
                    }
                    
                    val newWebView = WebView(this@MainActivity)
                    transport.webView = newWebView
                    resultMsg.sendToTarget()
                    
                    newWebView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            try {
                                webView?.loadUrl(request?.url?.toString() ?: "")
                            } catch (e: Exception) {
                                Log.e(TAG, "Error loading URL in popup", e)
                            }
                            return true
                        }
                    }
                    return true
                } catch (e: Exception) {
                    Log.e(TAG, "Error creating window", e)
                    return false
                }
            }
            
            

// Handle fullscreen video
private var customView: View? = null
private var customViewCallback: CustomViewCallback? = null
private var previousOrientation = requestedOrientation
private var previousSystemUiVisibility = window.decorView.systemUiVisibility

override fun onShowCustomView(
    view: View?,
    callback: CustomViewCallback?
) {
    try {
        if (view == null) return

        if (customView != null) {
            onHideCustomView()
        }

        previousOrientation = requestedOrientation
        previousScreenBrightness = window.attributes.screenBrightness
        previousSystemUiVisibility = window.decorView.systemUiVisibility

        customView = view
        isVideoFullscreen = true
        customViewCallback = callback

        requestedOrientation =
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )

        container?.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
// PLAYER LOCK MENU
playerLockOverlay = FrameLayout(this@MainActivity).apply {
    isClickable = false
    isFocusable = false
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
}

val lockMenuButton = android.widget.TextView(this@MainActivity).apply {
    text = "⋮"
    textSize = 30f
    setTextColor(android.graphics.Color.WHITE)
    gravity = android.view.Gravity.CENTER
    setPadding(24, 8, 24, 8)
    setBackgroundColor(0x99000000.toInt())

    setOnClickListener {
        if (isPlayerLocked) {
            isPlayerLocked = false
            text = "⋮"
            playerLockOverlay?.isClickable = false
            playerLockOverlay?.isFocusable = false
        } else {
            val popup = android.widget.PopupMenu(this@MainActivity, this)

            popup.menu.add("Lock").setOnMenuItemClickListener {
                isPlayerLocked = true
                text = "Unlock"
                playerLockOverlay?.isClickable = true
                playerLockOverlay?.isFocusable = true
                true
            }

            popup.show()
        }
    }
}

val buttonParams = FrameLayout.LayoutParams(
    FrameLayout.LayoutParams.WRAP_CONTENT,
    FrameLayout.LayoutParams.WRAP_CONTENT,
    android.view.Gravity.BOTTOM or android.view.Gravity.END
)

playerLockOverlay?.addView(lockMenuButton, buttonParams)
lockMenuButton.bringToFront()
lockMenuButton.isClickable = true
lockMenuButton.isFocusable = true

container?.addView(
    playerLockOverlay,
    FrameLayout.LayoutParams(
    FrameLayout.LayoutParams.MATCH_PARENT,
    FrameLayout.LayoutParams.MATCH_PARENT
)
)
playerLockOverlay?.bringToFront()

        webView?.visibility = View.GONE

    } catch (e: Exception) {
        Log.e(TAG, "Error showing custom view", e)
    }
}

override fun onHideCustomView() {
    try {
        customView?.let {
            container?.removeView(it)
        }

        webView?.visibility = View.VISIBLE

        requestedOrientation = previousOrientation
        window.decorView.systemUiVisibility = previousSystemUiVisibility
        val brightnessParams = window.attributes
brightnessParams.screenBrightness = previousScreenBrightness
window.attributes = brightnessParams
previousScreenBrightness = -1f

        customViewCallback?.onCustomViewHidden()
// RESET PLAYER LOCK
isPlayerLocked = false
playerLockOverlay?.let {
    container?.removeView(it)
}
playerLockOverlay = null
        customView = null
        isVideoFullscreen = false
        customViewCallback = null

    } catch (e: Exception) {
        Log.e(TAG, "Error hiding custom view", e)
    }
}
            
            // Handle permission requests (camera, microphone)
            override fun onPermissionRequest(request: PermissionRequest?) {
                try {
                    request?.let { permRequest ->
                        val permissions = mutableListOf<String>()
                        
                        permRequest.resources.forEach { resource ->
                            when (resource) {
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                    permissions.add(Manifest.permission.CAMERA)
                                }
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                    permissions.add(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        
                        if (permissions.isEmpty()) {
                            // No special permissions needed, grant the request
                            permRequest.grant(permRequest.resources)
                        } else if (hasPermissions(permissions.toTypedArray())) {
                            // Already have permissions, grant the request
                            permRequest.grant(permRequest.resources)
                        } else {
                            // Need to request permissions, store the request and wait for callback
                            pendingPermissionRequest = permRequest
                            mediaPermissionLauncher.launch(permissions.toTypedArray())
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling permission request", e)
                    request?.deny()
                }
            }
        }
    }
    private fun showPlayerIndicator(message: String) {
    val parent = container ?: return

    val indicator = android.widget.TextView(this).apply {
        text = message
        textSize = 16f
        setTextColor(android.graphics.Color.WHITE)
        setBackgroundColor(0xCC000000.toInt())
        setPadding(30, 18, 30, 18)
        gravity = android.view.Gravity.CENTER
        tag = "playerIndicator"
    }

    (parent.findViewWithTag<android.view.View>("playerIndicator")?.parent as? android.view.ViewGroup)
        ?.removeView(parent.findViewWithTag("playerIndicator"))

    val params = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        android.view.Gravity.CENTER
    )

    parent.addView(indicator, params)

    indicator.postDelayed({
        parent.removeView(indicator)
    }, 1000)
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
    if (isVideoFullscreen && !isPlayerLocked) {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                gestureStartX = event.x
                gestureStartY = event.y
            }

            android.view.MotionEvent.ACTION_UP -> {
                val deltaY = gestureStartY - event.y
                val deltaX = kotlin.math.abs(gestureStartX - event.x)

                if (kotlin.math.abs(deltaY) > 60 && deltaX < 100) {
                    val screenWidth = resources.displayMetrics.widthPixels
                    val screenHeight = resources.displayMetrics.heightPixels
                    val change = (kotlin.math.abs(deltaY) / screenHeight.toFloat()) * 1.5f

                    if (gestureStartX < screenWidth / 2f) {
                        // Left side: Brightness
                        val attributes = window.attributes
                        val currentBrightness = if (attributes.screenBrightness >= 0f) {
                            attributes.screenBrightness
                        } else {
                            try {
                                android.provider.Settings.System.getInt(
                                    contentResolver,
                                    android.provider.Settings.System.SCREEN_BRIGHTNESS
                                ) / 255f
                            } catch (e: Exception) {
                                0.5f
                            }
                        }

                        attributes.screenBrightness =
                            (currentBrightness + if (deltaY > 0) change else -change)
                                .coerceIn(0.05f, 1f)
showPlayerIndicator("☀ Brightness")
                        window.attributes = attributes

                    } else {
                        // Right side: Volume
                        val audioManager =
                            getSystemService(android.content.Context.AUDIO_SERVICE)
                                as android.media.AudioManager

                        val currentVolume =
                            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)

                        val maxVolume =
                            audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)

                        val steps = (change * maxVolume).toInt().coerceAtLeast(1)

                        val newVolume = if (deltaY > 0) {
                            currentVolume + steps
                        } else {
                            currentVolume - steps
                        }

                        audioManager.setStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            newVolume.coerceIn(0, maxVolume),
                            0
                        )
                        showPlayerIndicator("🔊 Volume")
                    }
                }
            }
        }
    }

    return super.dispatchTouchEvent(event)
    }
    private fun hasPermissions(permissions: Array<String>): Boolean {
        return permissions.all { 
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED 
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isDestroyed) {
            try {
                webView?.onResume()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onResume", e)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (!isDestroyed) {
            try {
                webView?.onPause()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onPause", e)
            }
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        try {
            // Clear callbacks to prevent memory leaks
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null
            geolocationCallback?.invoke(geolocationOrigin, false, false)
            geolocationCallback = null
            pendingPermissionRequest?.deny()
            pendingPermissionRequest = null
            
            // Save cookies before cleanup
            CookieManager.getInstance().flush()
            
            // Clean up WebView
            webView?.let { wv ->
                wv.loadUrl("about:blank")
                wv.onPause()
                wv.removeAllViews()
                // Remove from parent last, right before destroy
                container?.removeView(wv)
                wv.destroy()
            }
            webView = null
            progressBar = null
            loadingOverlay = null
            fabGithub = null
            fabBack = null
            fabForward = null
            container = null
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
        }
        super.onDestroy()
    }
}
