package com.example.ovnspidertv
import android.net.VpnService
import android.content.Intent
import android.os.IBinder

/**
 * VPN permission/service lifecycle shell. A real OpenVPN 3 core must consume the TUN fd
 * and implement the OpenVPN protocol. This build intentionally fails closed rather than
 * reporting a false connected state or silently routing traffic into an unserviced TUN.
 */
class VpnTunnelService : VpnService() {
    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
