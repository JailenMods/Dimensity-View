package com.dimensity.view.net

import com.dimensity.view.model.HostInfo
import com.dimensity.view.model.toMonitorList
import com.dimensity.view.model.toStringList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

object LanDiscovery {
    private const val DISCOVERY_PORT = 48620
    private val PROBE = "DV_DISCOVER".toByteArray(Charsets.UTF_8)

    fun discoverHosts(): Flow<List<HostInfo>> = flow {
        val hosts = linkedMapOf<String, HostInfo>()
        val socket = runCatching {
            DatagramSocket().apply {
                broadcast = true
                soTimeout = 350
            }
        }.getOrNull() ?: return@flow

        try {
            var lastProbe = 0L
            val buf = ByteArray(4096)
            while (currentCoroutineContext().isActive) {
                val now = System.currentTimeMillis()
                if (now - lastProbe >= 1500L) {
                    lastProbe = now
                    sendProbes(socket)
                    // Prune stale hosts (>6s unseen)
                    val changed = hosts.entries.removeAll { now - it.value.lastSeenMs > 6500L }
                    if (changed) emit(hosts.values.toList())
                }

                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    socket.receive(pkt)
                    val jsonStr = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val obj = JSONObject(jsonStr)
                    if (obj.optString("magic") == "DV_HOST") {
                        val ip = obj.optString("ip").ifEmpty { pkt.address?.hostAddress } ?: continue
                        val host = HostInfo(
                            name = obj.optString("name", "Windows PC"),
                            ip = ip,
                            tcpPort = obj.optInt("tcp_port", 48621),
                            version = obj.optString("version", "1.0.0"),
                            monitors = obj.optJSONArray("monitors")?.toMonitorList().orEmpty(),
                            encoders = obj.optJSONArray("encoders")?.toStringList().orEmpty(),
                            lastSeenMs = System.currentTimeMillis()
                        )
                        hosts[ip] = host
                        emit(hosts.values.toList())
                    }
                } catch (_: SocketTimeoutException) {
                    // Normal polling cycle
                } catch (_: Exception) {
                    delay(200)
                }
            }
        } finally {
            runCatching { socket.close() }
        }
    }.flowOn(Dispatchers.IO)

    private fun sendProbes(socket: DatagramSocket) {
        val targets = mutableSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ia in nif.interfaceAddresses) {
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) targets.add(bcast)
                }
            }
        }
        for (addr in targets) {
            runCatching {
                val pkt = DatagramPacket(PROBE, PROBE.size, addr, DISCOVERY_PORT)
                socket.send(pkt)
            }
        }
    }
}
