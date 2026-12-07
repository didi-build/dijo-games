package build.didi.dijo.tv

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The TV's own IPv4 address on the home network. Doot builds the join link and QR code from
 * the page URL (S1), so the WebView must load the site via this address, not 127.0.0.1.
 */
object LanAddress {
    fun current(context: Context): String? {
        // Prefer the active network (Wi-Fi or Ethernet) as Android sees it.
        val cm = context.getSystemService(ConnectivityManager::class.java)!!
        cm.activeNetwork?.let { net ->
            cm.getLinkProperties(net)?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.let { return it.hostAddress }
        }
        // Fallback: any up, non-loopback interface with a site-local IPv4 (e.g. wlan0, eth0).
        return NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }
}
