package com.faresblur.core.model

/** Health of one protection layer. Never inferred from configuration — only from runtime. */
enum class ServiceState {
    HEALTHY,
    DEGRADED,
    STOPPED,
    PERMISSION_MISSING,
    ERROR;

    val isOperating: Boolean get() = this == HEALTHY || this == DEGRADED
}

/**
 * @param detail human-readable, already-localisable-free English diagnostic (services
 *   emit stable codes/KV pairs; the UI maps [reason] to a localised label).
 * @param reason stable machine code, e.g. "projection_revoked", "vpn_revoked".
 */
data class ServiceHealth(
    val module: ProtectionModule,
    val state: ServiceState,
    val detail: String? = null,
    val reason: String? = null,
    val updatedAtMillis: Long = 0L,
) {
    companion object {
        fun stopped(module: ProtectionModule, reason: String? = null) =
            ServiceHealth(module, ServiceState.STOPPED, reason = reason)

        fun healthy(module: ProtectionModule, detail: String? = null) =
            ServiceHealth(module, ServiceState.HEALTHY, detail = detail)

        fun permissionMissing(module: ProtectionModule, reason: String) =
            ServiceHealth(module, ServiceState.PERMISSION_MISSING, reason = reason)

        fun error(module: ProtectionModule, detail: String) =
            ServiceHealth(module, ServiceState.ERROR, detail = detail)
    }
}
