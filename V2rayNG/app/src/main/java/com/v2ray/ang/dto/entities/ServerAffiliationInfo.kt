package com.v2ray.ang.dto.entities

data class ServerAffiliationInfo(
    var testDelayMillis: Long = 0L,
    /** When the delay was measured, so the UI can show its age instead
     * of presenting a stale ping as current. 0 = unknown (old data). */
    var testDelayTimeMillis: Long = 0L
)
