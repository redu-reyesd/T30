package com.redu.t30.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.redu.t30.obd.SocketBinding
import java.net.Socket

/**
 * Pins the app's networking to the phone's Wi-Fi network.
 *
 * The Steren scanner's Wi-Fi AP has no internet access, so Android's
 * "smart network" logic can route the app's traffic over mobile data —
 * making the scanner unreachable even while the phone is connected to
 * its Wi-Fi (the connect error then shows a carrier NAT address such as
 * 10.139.x.x as the source). Android's java.net.Socket has no
 * getFileDescriptor(), so per-socket binding (Network.bindSocket) is not
 * available; the standard alternative is process-wide
 * bindProcessToNetwork, re-evaluated on every connect attempt so a Wi-Fi
 * drop/reconnect heals itself. When no Wi-Fi is present the binding is
 * cleared (default routing) instead of failing.
 */
object WifiNetworkBinder {

    /** Installs the network binder; safe to call repeatedly. */
    fun install(context: Context) {
        val appContext = context.applicationContext
        SocketBinding.preConnect = { _: Socket -> bindToWifi(appContext) }
    }

    private fun bindToWifi(context: Context) {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val wifi = cm.allNetworks.firstOrNull { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            @Suppress("DEPRECATION") // the only socket-level binding API on Android
            cm.bindProcessToNetwork(wifi) // null clears the binding -> default routing
        } catch (_: Exception) {
            // Never let binding failure kill the connect attempt.
        }
    }
}