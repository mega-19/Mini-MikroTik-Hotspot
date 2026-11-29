package com.minimikrotik.portal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class PortalStatus(
    val running: Boolean = false,
    val root: Boolean = false,
    val hotspot: Boolean = false,
    val iface: String = "",
    val gateway: String = "",
    val upstream: String = "",
    val clients: Int = 0,
    val message: String = "جاهز",
) {
    val portalUrl: String get() = if (gateway.isNotBlank()) "http://$gateway/" else ""
    val adminUrl: String get() = if (gateway.isNotBlank()) "http://$gateway/admin?token=${PortalConfig.adminToken}" else ""
}

object PortalController {
    private val _status = MutableStateFlow(PortalStatus())
    val status: StateFlow<PortalStatus> = _status

    fun update(block: (PortalStatus) -> PortalStatus) {
        _status.value = block(_status.value)
    }

    fun refresh(running: Boolean? = null) {
        val net = NetworkInfo.detect()
        update { old ->
            old.copy(
                root = RootShell.isRoot(),
                hotspot = NetworkInfo.hotspotRunning(),
                iface = net.iface,
                gateway = net.gateway,
                upstream = net.upstream,
                clients = PortalStore.db.all().size,
                running = running ?: old.running,
            )
        }
    }
}
