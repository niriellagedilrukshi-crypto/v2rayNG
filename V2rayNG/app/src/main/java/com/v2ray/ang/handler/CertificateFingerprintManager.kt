package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.CertSha256Request
import com.v2ray.ang.dto.CertSha256Result
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import libv2ray.Libv2ray

object CertificateFingerprintManager {
    private const val TIMEOUT_MS = 5000L

    /**
     * True when [profile] should get its certificate fingerprint pinned
     * automatically before connecting: a TLS (or Hysteria2) profile with no
     * pinned fingerprint yet. Profiles imported with the removed
     * allowInsecure flag are sanitized on import/load (see
     * [ProfileItem.sanitizeInsecure]), so they are eligible here too.
     * REALITY and non-TLS profiles are skipped, and an existing pin is
     * never overwritten.
     */
    fun needsAutoPin(profile: ProfileItem): Boolean {
        return profile.pinnedCA256.isNullOrBlank() &&
                isFetchable(profile) &&
                !profile.server.isNullOrBlank()
    }

    /**
     * Trust-on-first-use pinning: fetch the server certificate SHA-256 and
     * store it in [profile]. Blocking (network I/O) — call off the main
     * thread. Returns true only when a fingerprint was fetched and set;
     * on any failure the profile is left unchanged.
     */
    fun ensurePinned(profile: ProfileItem): Boolean {
        if (!needsAutoPin(profile)) return false
        val sha256 = fetchForManualFill(profile)?.takeIf { it.isNotBlank() } ?: return false
        profile.pinnedCA256 = sha256
        LogUtil.i(AppConfig.TAG, "Auto-pinned certificate fingerprint for ${profile.remarks}")
        return true
    }

    /** True when a certificate fingerprint can be fetched for [profile],
     * whether or not one is already pinned. */
    fun canFetchPin(profile: ProfileItem): Boolean =
        isFetchable(profile) && !profile.server.isNullOrBlank()

    /**
     * Re-fetch the server certificate fingerprint and update the pin if
     * the certificate has changed (e.g. the server renewed it, which
     * otherwise leaves the tunnel connected with no traffic). Blocking
     * (network I/O) — call off the main thread. Returns true only when
     * the pin actually changed; a failed fetch or an unchanged
     * certificate leaves the profile as it was. Same trust-on-first-use
     * model as [ensurePinned].
     */
    fun refreshPinIfChanged(profile: ProfileItem): Boolean {
        if (!canFetchPin(profile)) return false
        val sha256 = fetchForManualFill(profile)?.takeIf { it.isNotBlank() } ?: return false
        if (sha256.equals(profile.pinnedCA256?.trim(), ignoreCase = true)) return false
        profile.pinnedCA256 = sha256
        LogUtil.i(AppConfig.TAG, "Updated changed certificate fingerprint for ${profile.remarks}")
        return true
    }

    fun fetchForManualFill(profile: ProfileItem): String? {
        val request = buildRequest(profile) ?: return null
        // alpn can be "h2,http/1.1" so need to split by parts
        val alpn = profile.alpn.orEmpty().split(",").map { it.trim() }
        val useQuic = profile.configType == EConfigType.HYSTERIA2 ||
                (profile.configType == EConfigType.MASQUE && ("h2" !in alpn || "h3" in alpn))
        val result = if (useQuic) {
            fetch("quic", request) { Libv2ray.fetchQuicCertSha256(it) }
        } else {
            fetch("tls", request) { Libv2ray.fetchTlsCertSha256(it) }
        }

        return result
            ?.takeIf { it.error.isBlank() }
            ?.sha256
            ?.takeIf { it.isNotBlank() }
    }

    internal fun buildRequest(
        profile: ProfileItem,
        resolveAddress: (String) -> String = ::resolveDialAddress,
    ): CertSha256Request? {
        if (!isFetchable(profile)) return null

        val server = profile.server?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val portText = profile.serverPort.orEmpty().trim()
        val port = if (portText.isEmpty()) {
            AppConfig.DEFAULT_PORT
        } else {
            portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        }

        return CertSha256Request(
            address = resolveAddress(server),
            port = port,
            serverName = inferServerName(profile) ?: server.takeUnless(Utils::isPureIpAddress),
            timeoutMs = TIMEOUT_MS,
        )
    }

    private fun isFetchable(profile: ProfileItem): Boolean {
        return profile.configType == EConfigType.HYSTERIA2 || profile.security == AppConfig.TLS
    }

    private fun fetch(
        type: String,
        request: CertSha256Request,
        fetcher: (String) -> String,
    ): CertSha256Result? {
        return try {
            JsonUtil.fromJsonSafe(fetcher(JsonUtil.toJson(request)), CertSha256Result::class.java)
        } catch (e: UnsatisfiedLinkError) {
            LogUtil.e(AppConfig.TAG, "Fetch $type cert SHA-256 API missing in libv2ray", e)
            null
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Fetch $type cert SHA-256 failed", e)
            null
        }
    }

    private fun resolveDialAddress(server: String): String {
        if (Utils.isPureIpAddress(server) || !Utils.isDomainName(server)) return server

        val preferIpv6 = MmkvManager.decodeSettingsBool(AppConfig.PREF_PREFER_IPV6, false)
        return HttpUtil.resolveHostToIP(server, preferIpv6)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: server
    }

    private fun inferServerName(profile: ProfileItem): String? {
        val sni = profile.sni?.trim()?.takeIf { it.isNotEmpty() }
        return sni?.takeUnless { Utils.isPureIpAddress(it) }
    }
}
