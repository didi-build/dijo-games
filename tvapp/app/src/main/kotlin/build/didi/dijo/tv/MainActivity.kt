package build.didi.dijo.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlin.concurrent.thread

/**
 * Full-screen WebView showing the games, loaded from our own server via the TV's LAN IP
 * (so Doot's join link / QR code point phones at the TV). A one-line status bar shows the
 * address, server and relay health; it is visible for the first 30 s and toggled with the
 * remote's Info / red / Menu key.
 *
 * Debug entry point (Tuesday): `adb shell am start -n build.didi.dijo.tv/.MainActivity --es path /__tv/`
 * opens any path on our server instead of /games/.
 */
open class MainActivity : Activity() {
    /** Leaving this screen stops the servers, unless another screen of ours is still open. */
    protected open val keepServerOnExit = false

    private lateinit var web: WebView
    private lateinit var status: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var loadedIp: String? = "unset"
    private val port = BuildConfig.HTTP_PORT

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)   // no screen saver mid-game
        HostService.start(this)

        // Lets `chrome://inspect` on a laptop debug the page over adb (debug builds only).
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true                    // Doot keeps state in localStorage
            settings.mediaPlaybackRequiresUserGesture = false    // game sounds without a click
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            setBackgroundColor(Color.BLACK)
            webViewClient = WebViewClient()                      // keep navigation inside the app
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    Log.i("dijo-web", "${m.messageLevel()} ${m.message()} (${m.sourceId()}:${m.lineNumber()})"); return true
                }
            }
            isFocusable = true; isFocusableInTouchMode = true
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE); setBackgroundColor(0xCC000000.toInt()); textSize = 14f
            setPadding(24, 8, 24, 8)
        }
        setContentView(FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
        web.requestFocus()   // D-pad keys go to the page as arrow-key events

        refreshStatus()
        ui.postDelayed({ status.visibility = View.GONE }, 30_000)
        waitForServerThenLoad()
        watchNetwork()
    }

    /** Load http://<lan-ip>:8090/<path>; reload when the IP changes. */
    private fun loadSite(force: Boolean = false) {
        val ip = LanAddress.current(this)
        HostState.lanIp = ip
        if (!force && ip == loadedIp) return
        loadedIp = ip
        if (ip == null) {
            // No Wi-Fi/Ethernet: still show the games via loopback, but phones can't join.
            HostState.error = "no LAN address: connect the TV to Wi-Fi/Ethernet; QR codes won't work"
            status.visibility = View.VISIBLE
        } else if (HostState.error?.startsWith("no LAN") == true) HostState.error = null
        val path = intent.getStringExtra(EXTRA_PATH) ?: "/games/"
        web.loadUrl("http://${ip ?: "127.0.0.1"}:$port$path")
    }

    private fun waitForServerThenLoad() = thread(name = "wait-server") {
        repeat(60) {
            try {
                val c = URL("http://127.0.0.1:$port/__tv/status").openConnection(Proxy.NO_PROXY) as HttpURLConnection
                c.connectTimeout = 1000
                if (c.responseCode == 200) { ui.post { loadSite(force = true) }; return@thread }
            } catch (_: Exception) { }
            Thread.sleep(500)
        }
        ui.post { HostState.error = "web server did not start"; status.visibility = View.VISIBLE }
    }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { ui.post { loadSite() } }
        override fun onLost(network: Network) { ui.post { loadSite() } }
    }

    private fun watchNetwork() =
        getSystemService(ConnectivityManager::class.java)!!.registerDefaultNetworkCallback(netCallback)

    private fun refreshStatus() {
        status.text = HostState.statusLine(port)
        ui.postDelayed(::refreshStatus, 2000)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_MENU -> {
                status.visibility = if (status.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                return true
            }
            KeyEvent.KEYCODE_BACK -> if (web.canGoBack()) { web.goBack(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        build.didi.dijo.tv.update.AppUpdates.onAppOpened()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent); setIntent(intent); loadSite(force = true)
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java)!!.unregisterNetworkCallback(netCallback)
        ui.removeCallbacksAndMessages(null)
        // Back out of the app = closed: stop the servers. (Home keeps them running.)
        if (isFinishing && !keepServerOnExit) HostService.stop(this)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PATH = "path"
    }
}

/**
 * A Doot page opened from the native launcher spike: same WebView screen, but a standard
 * activity on top of the launcher (Back returns to it) that leaves the servers running.
 */
class GameActivity : MainActivity() {
    override val keepServerOnExit = true
}
