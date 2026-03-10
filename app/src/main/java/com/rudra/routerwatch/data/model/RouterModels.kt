package com.rudra.routerwatch.data.model

data class RouterInfo(
    val identity: String = "",
    val version: String = "",
    val uptime: String = "",
    val cpuLoad: String = "",
    val freeMemory: Long = 0,
    val totalMemory: Long = 0,
    val cpuCount: Int = 0,
    val architectureName: String = "",
    val boardName: String = ""
)

data class RouterInterface(
    val name: String = "",
    val type: String = "",
    val running: Boolean = false,
    val disabled: Boolean = false,
    val macAddress: String = "",
    val speed: String = "",
    val bytesIn: Long = 0,
    val bytesOut: Long = 0
)

data class IpAddress(
    val address: String = "",
    val network: String = "",
    val interface_: String = "",
    val disabled: Boolean = false
)

data class RouterService(
    val name: String = "",
    val port: String = "",
    val disabled: Boolean = false,
    val available: Boolean = true
)

data class ActiveUser(
    val name: String = "",
    val service: String = "",
    val address: String = "",
    val uptime: String = ""
)

enum class ConnectionType {
    API,    
    API_SSL 
}

data class ConnectionResult(
    val isSuccess: Boolean = false,
    val message: String = "",
    val routerInfo: RouterInfo? = null,
    val interfaces: List<RouterInterface> = emptyList(),
    val ipAddresses: List<IpAddress> = emptyList(),
    val services: List<RouterService> = emptyList(),
    val activeUsers: List<ActiveUser> = emptyList()
)
