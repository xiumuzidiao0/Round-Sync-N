package ca.pkay.rcloneexplorer.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import ca.pkay.rcloneexplorer.Services.EventMonitorService

class WifiConnectivitiyUtil {

    enum class Connection {
        NOT_AVAILABLE, CONNECTED, METERED, DISCONNECTED
    }

    companion object {

        fun dataConnection(mContext: Context): Connection {
            val connMgr = mContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork: Network = connMgr.activeNetwork ?: return Connection.NOT_AVAILABLE
            val capabilities = connMgr.getNetworkCapabilities(activeNetwork)
                ?: return Connection.DISCONNECTED

            return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                Connection.CONNECTED
            } else {
                Connection.METERED
            }
        }

        @JvmStatic
        fun isCharging(context: Context): Boolean {
            val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return false
            val plugged = batteryStatus.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
            return plugged > 0
        }

        @JvmStatic
        fun isWifiConnected(context: Context): Boolean {
            val connMgr = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            @Suppress("DEPRECATION")
            val networks = connMgr.allNetworks
            for (network in networks) {
                val caps = connMgr.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return true
                }
            }
            val activeCaps = connMgr.activeNetwork?.let { connMgr.getNetworkCapabilities(it) }
            return activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }

        @JvmStatic
        fun getCurrentWifiSsid(context: Context): String {
            if (!isWifiConnected(context)) {
                return ""
            }
            val connMgr = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (connMgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val activeNetwork = connMgr.activeNetwork
                val caps = if (activeNetwork != null) connMgr.getNetworkCapabilities(activeNetwork) else null
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    val info = caps.transportInfo as? WifiInfo
                    val normalized = EventTriggerUtils.normalizeSsid(info?.ssid)
                    if (normalized.isNotEmpty()) {
                        return normalized
                    }
                }
            }
            if (EventMonitorService.isRunning) {
                val cached = EventTriggerUtils.normalizeSsid(EventMonitorService.lastKnownWifiSsid)
                if (cached.isNotEmpty()) {
                    return cached
                }
            }
            val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return ""
            @Suppress("DEPRECATION")
            return EventTriggerUtils.normalizeSsid(wifiMgr.connectionInfo?.ssid)
        }
    }
}
