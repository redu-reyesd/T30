package com.redu.t30.obd

import java.net.Socket

/**
 * Pre-connect hook applied to every OBD socket before it connects.
 *
 * [com.redu.t30.service.ObdService] installs a binder that pins the socket
 * to the phone's Wi-Fi network: the Steren scanner's AP has no internet, so
 * Android's smart-network logic would otherwise route the connection over
 * mobile data (symptom: the connect error reports a carrier IP like
 * 10.x.x.x as the local address even while Wi-Fi is connected).
 *
 * Stays null in unit tests, where no network binding is possible.
 */
object SocketBinding {
    @Volatile
    var preConnect: ((Socket) -> Unit)? = null
}