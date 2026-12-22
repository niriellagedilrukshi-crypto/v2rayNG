package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.IPAPIInfo
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException

object SpeedtestManager {

    data class RemoteEndpointInfo(
        val country: String?,
        val ipAddress: String?,
    )

    /**
     * Measures the time taken to establish a TCP connection to a given URL and port.
     *
     * @param url The URL to connect to.
     * @param port The port to connect to.
     * @return The connection time in milliseconds, or -1 if the connection failed.
     */
    fun socketConnectTime(url: String, port: Int, timeoutMs: Int = 1500): Long {
        var socket: Socket? = null
        val start = System.currentTimeMillis()

        try {
            socket = Socket()
            socket.connect(InetSocketAddress(url, port), timeoutMs)

            return System.currentTimeMillis() - start
        } catch (e: UnknownHostException) {
            LogUtil.e(AppConfig.TAG, "Unknown host: $url", e)
        } catch (e: IOException) {
            LogUtil.e(AppConfig.TAG, "socketConnectTime IOException: ${e.message}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to establish socket connection to $url:$port", e)
        } finally {
            socket?.let { s ->
                try {
                    if (!s.isClosed) {
                        s.close()
                    }
                } catch (closeEx: IOException) {
                }
            }
        }
        return -1
    }

    fun getRemoteIPInfo(): RemoteEndpointInfo? {
        // HTTPS only: a cleartext endpoint would leak the exit IP lookup
        // (and could be spoofed) on the tunnel path.
        val configured = MmkvManager.decodeSettingsString(AppConfig.PREF_IP_API_URL)
            .takeIf { !it.isNullOrBlank() && it.startsWith("https://") }
        // Try the configured/default endpoint first, then free no-key fallbacks.
        // A single endpoint (e.g. ipapi.co) can be rate-limited or blocked
        // through some tunnels, which left Home showing "IP: \u2014" forever.
        val urls = listOfNotNull(
            configured ?: AppConfig.IP_API_URL,
            "https://api.ip.sb/geoip",
            "https://ipapi.co/json/",
            "https://api.ipify.org?format=json"
        ).distinct()
        val proxyUsername = SettingsManager.getSocksUsername()
        val proxyPassword = SettingsManager.getSocksPassword()
        val httpPort = SettingsManager.getHttpPort()
        if (httpPort == 0) {
            LogUtil.w(AppConfig.TAG, "IP info: local proxy port is 0, cannot fetch through tunnel")
            return null
        }
        for (url in urls) {
            val content = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = url,
                    timeout = 6000,
                    httpPort = httpPort,
                    proxyUsername = proxyUsername,
                    proxyPassword = proxyPassword
                )
            )
            if (content.isNullOrBlank()) {
                LogUtil.w(AppConfig.TAG, "IP info: no response from $url via proxy port $httpPort")
                continue
            }
            val ipInfo = JsonUtil.fromJsonSafe(content, IPAPIInfo::class.java)
            if (ipInfo == null) {
                LogUtil.w(AppConfig.TAG, "IP info: unparseable response from $url")
                continue
            }
            val ip = listOf(ipInfo.ip, ipInfo.clientIp, ipInfo.ip_addr, ipInfo.query)
                .firstOrNull { !it.isNullOrBlank() }
            if (ip.isNullOrBlank()) {
                LogUtil.w(AppConfig.TAG, "IP info: response from $url had no IP field")
                continue
            }
            val country = listOf(
                ipInfo.country_name, ipInfo.country, ipInfo.country_code,
                ipInfo.countryCode, ipInfo.location?.country_code
            ).firstOrNull { !it.isNullOrBlank() }
            return RemoteEndpointInfo(country = country, ipAddress = ip)
        }
        LogUtil.w(AppConfig.TAG, "IP info: all endpoints failed via proxy port $httpPort")
        return null
    }
}
