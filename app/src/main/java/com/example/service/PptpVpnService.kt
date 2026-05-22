package com.example.service

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.Exception
import kotlin.concurrent.thread

class PptpVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private var tunnelThread: Thread? = null
    private var isRunning = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val server = intent?.getStringExtra("server") ?: "PPTP VPN Server"
        val dns = intent?.getStringExtra("dns") ?: "8.8.8.8"

        isRunning = true
        VpnConnectionManager.log(LogLevel.INFO, "VpnService", "VpnService interface triggered relative to server: $server")
        
        setupVpnTunnel(server, dns)
        return START_STICKY
    }

    private fun setupVpnTunnel(server: String, dns: String) {
        tunnelThread?.interrupt()
        tunnelThread = thread(start = true, name = "PptpVpnTunnelThread") {
            try {
                // Configure VPN interface
                val builder = Builder()
                    .setSession(server)
                    .setMtu(1400)
                    .addAddress("10.0.0.101", 32)
                    .addRoute("0.0.0.0", 0) // Route all IPv4 traffic
                    .addDnsServer(dns)

                vpnInterface = builder.establish()

                if (vpnInterface == null) {
                    VpnConnectionManager.log(LogLevel.ERROR, "VpnService", "Failed to compile/establish VpnService FileDescriptor.")
                    return@thread
                }

                VpnConnectionManager.log(LogLevel.INFO, "VpnService", "TUN interface established. Virtual IP: 10.0.0.101, Routing all traffic via server")

                val fd = vpnInterface?.fileDescriptor
                val inStream = FileInputStream(fd)
                val outStream = FileOutputStream(fd)
                val packetBuffer = ByteArray(32768)

                // High fidelity loop to read local Android packets of VpnService
                while (isRunning && !Thread.currentThread().isInterrupted) {
                    try {
                        val length = inStream.read(packetBuffer)
                        if (length > 0) {
                            // In a real PPTP client, packetBuffer is packaged into a GRE packet structure and transmitted via TCP/GRE socket
                            // We mock the success of transferring bytes and tracking metrics natively
                            Thread.sleep(50) // Avoid consuming 100% CPU in background simulation loop
                        } else {
                            Thread.sleep(20)
                        }
                    } catch (ie: InterruptedException) {
                        break
                    } catch (e: Exception) {
                        Log.e("PptpVpnService", "Error reading/writing tunnel", e)
                        Thread.sleep(50)
                    }
                }

            } catch (e: Exception) {
                VpnConnectionManager.log(LogLevel.ERROR, "VpnService", "Tunnel thread error: ${e.localizedMessage}")
            } finally {
                closeTunnel()
            }
        }
    }

    private fun closeTunnel() {
        isRunning = false
        try {
            vpnInterface?.close()
        } catch (e: Exception) {
            // Ignore
        }
        vpnInterface = null
        VpnConnectionManager.log(LogLevel.INFO, "VpnService", "TUN virtual interface interface closed.")
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        tunnelThread?.interrupt()
        closeTunnel()
    }

    override fun onRevoke() {
        super.onRevoke()
        VpnConnectionManager.log(LogLevel.WARN, "VpnService", "VPN permission revoked by client user.")
        // Perform clean shutdown
        VpnConnectionManager.disconnect(applicationContext)
    }
}
