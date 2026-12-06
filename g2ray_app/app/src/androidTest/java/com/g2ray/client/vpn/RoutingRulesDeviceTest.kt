package com.g2ray.client.vpn

import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.g2ray.client.G2RayApplication
import com.g2ray.client.model.ActiveVpnEngine
import com.g2ray.client.parser.VlessUriParser
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoutingRulesDeviceTest {
    @Test fun androidReplacesSameLengthCorruptGeodata() {
        val app = ApplicationProvider.getApplicationContext<G2RayApplication>()
        val prefs = VpnEnginePreferences(app.secureStore)
        val previous = prefs.getRoutingPolicy()
        val scratch = File(app.cacheDir, "routing-geodata-${UUID.randomUUID()}")
        check(scratch.mkdir()) { "Cannot create isolated geodata test directory" }
        val context = object : ContextWrapper(app) {
            override fun getFilesDir(): File = scratch
        }
        val policy = RoutingPolicy(customRulesEnabled = true, customRules = RoutingRules.parse("""
            [
              {"outboundTag":"direct","ip":["geoip:private"]},
              {"outboundTag":"block","domain":["geosite:category-ads-all"]}
            ]
        """.trimIndent()))
        try {
            val installed = File(RoutingGeoData.prepare(context, policy))
            val files = listOf("geoip.dat", "geosite.dat").map(installed::resolve)
            val originals = files.associateWith(File::readBytes)
            for ((file, original) in originals) {
                val damaged = original.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
                file.writeBytes(damaged)
                assertEquals(original.size.toLong(), file.length())
            }
            assertEquals(installed.absolutePath, RoutingGeoData.prepare(context, policy))
            for ((file, original) in originals) assertArrayEquals(original, file.readBytes())
            assertEquals(previous, prefs.getRoutingPolicy())
        } finally {
            check(scratch.deleteRecursively()) { "Cannot remove isolated geodata test directory" }
        }
    }

    @Test fun packagedGeoRulesDirectAndBlockLoopbackWithoutSavingPreferences(): Unit = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<G2RayApplication>()
        val prefs = VpnEnginePreferences(app.secureStore)
        val previous = prefs.getRoutingPolicy()
        check(SocketProtector.vpnService == null) { "Stop G2Ray before testing the isolated local Xray instance" }
        val loopback = InetAddress.getByName("127.0.0.1")
        val profile = VlessUriParser.parse(
            "vless://00000000-0000-4000-8000-000000000001@127.0.0.1:1?" +
                "encryption=none&type=ws&security=tls&host=fixture.invalid&sni=fixture.invalid&path=%2Fws"
        ).getOrThrow()
        ServerSocket(0, 1, loopback).use { allowed ->
            ServerSocket(0, 1, loopback).use { blocked ->
                allowed.soTimeout = 4_000
                blocked.soTimeout = 500
                val rules = RoutingRules.parse("""
                    [
                      {"outboundTag":"block","ip":["127.0.0.1"],"port":"${blocked.localPort}"},
                      {"outboundTag":"direct","ip":["geoip:private","geoip:ir"]},
                      {"outboundTag":"block","domain":["geosite:category-ads-all","geosite:category-ir","geosite:private"]}
                    ]
                """.trimIndent())
                val policy = RoutingPolicy(customRulesEnabled = true, customRules = rules)
                val core = XrayCoreManager()
                try {
                    core.start(profile, 0, RoutingGeoData.prepare(app, policy), { true },
                        engine = ActiveVpnEngine.Hev, routingPolicy = policy)
                    assertEquals(core.lastError.value, TunnelCoreState.Connected, core.state.value)
                    val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(loopback, requireNotNull(core.activeSocksPort())))
                    val responder = async {
                        allowed.accept().use { peer ->
                            peer.soTimeout = 3_000
                            assertEquals(81, peer.getInputStream().read())
                            peer.getOutputStream().write(90)
                        }
                    }
                    Socket(proxy).use { client ->
                        client.soTimeout = 3_000
                        client.connect(InetSocketAddress(loopback, allowed.localPort), 3_000)
                        client.getOutputStream().write(81)
                        assertEquals(90, client.getInputStream().read())
                    }
                    responder.await()
                    Socket(proxy).use { client ->
                        client.soTimeout = 1_000
                        try {
                            client.connect(InetSocketAddress(loopback, blocked.localPort), 1_000)
                            client.getOutputStream().write(81)
                        } catch (_: IOException) {
                            // The block route may close the SOCKS connection immediately.
                        }
                    }
                    assertThrows(SocketTimeoutException::class.java) { blocked.accept().close() }
                } finally {
                    core.stop()
                    assertEquals(previous, prefs.getRoutingPolicy())
                }
            }
        }
    }
}
