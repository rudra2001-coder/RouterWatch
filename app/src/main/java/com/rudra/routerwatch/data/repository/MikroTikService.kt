package com.rudra.routerwatch.data.repository

import com.rudra.routerwatch.data.model.ActiveUser
import com.rudra.routerwatch.data.model.ConnectionResult
import com.rudra.routerwatch.data.model.ConnectionType
import com.rudra.routerwatch.data.model.IpAddress
import com.rudra.routerwatch.data.model.RouterInfo
import com.rudra.routerwatch.data.model.RouterInterface
import com.rudra.routerwatch.data.model.RouterService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.legrange.mikrotik.ApiConnection
import java.net.InetAddress
import java.net.Socket
import java.security.cert.X509Certificate
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class MikroTikService {

    companion object {
        const val DEFAULT_API_PORT = 8728
        const val DEFAULT_API_SSL_PORT = 8729
    }

    suspend fun pingRouter(ip: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val address = InetAddress.getByName(ip)
            address.isReachable(5000)
        } catch (e: Exception) {
            false
        }
    }

    suspend fun checkPort(ip: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val socket = Socket(ip, port)
            socket.close()
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun checkBothPorts(host: String): Map<ConnectionType, Boolean> = withContext(Dispatchers.IO) {
        val apiOpen = checkPort(host, DEFAULT_API_PORT)
        val apiSslOpen = checkPort(host, DEFAULT_API_SSL_PORT)
        mapOf(
            ConnectionType.API to apiOpen,
            ConnectionType.API_SSL to apiSslOpen
        )
    }

    suspend fun detectAvailableApiPort(host: String): ConnectionType? = withContext(Dispatchers.IO) {
        val apiPort = checkPort(host, DEFAULT_API_PORT)
        val apiSslPort = checkPort(host, DEFAULT_API_SSL_PORT)

        when {
            apiSslPort -> ConnectionType.API_SSL
            apiPort -> ConnectionType.API
            else -> null
        }
    }

    suspend fun connectAndFetch(
        host: String,
        port: Int,
        username: String,
        password: String,
        useSsl: Boolean = false
    ): ConnectionResult = withContext(Dispatchers.IO) {
        var connection: ApiConnection? = null
        try {
            connection = if (useSsl) {
                ApiConnection.connect(SocketFactory.getDefault(), host, port, 5000)
            } else {
                ApiConnection.connect(SocketFactory.getDefault(), host, port, 5000)
            }

            connection.login(username, password)

            val routerInfo = getSystemInfo(connection)
            val interfaces = getInterfaces(connection)
            val ipAddresses = getIpAddresses(connection)
            val services = getServices(connection)
            val activeUsers = getActiveUsers(connection)

            connection.close()

            ConnectionResult(
                isSuccess = true,
                message = "Connected successfully via ${if (useSsl) "SSL" else "API"} on port $port",
                routerInfo = routerInfo,
                interfaces = interfaces,
                ipAddresses = ipAddresses,
                services = services,
                activeUsers = activeUsers
            )
        } catch (e: Exception) {
            try { connection?.close() } catch (_: Exception) { }
            val errorMessage = parseError(e)
            ConnectionResult(isSuccess = false, message = errorMessage)
        }
    }

    private fun createSslConnection(host: String, port: Int): ApiConnection {
        val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        })

        val sslContext = SSLContext.getInstance("SSL")
        sslContext.init(null, trustAllCerts, java.security.SecureRandom())

        val sslSocketFactory = sslContext.socketFactory
        val connection = ApiConnection.connect(sslSocketFactory, host, port, 10000)
        
        return connection
    }

    private fun parseError(e: Exception): String {
        val message = e.message ?: "Unknown error"
        
        return when {
            message.contains("Connection refused", ignoreCase = true) -> 
                "Connection refused. Make sure API service is enabled on router.\nCommand: /ip service enable api"
            
            message.contains("timeout", ignoreCase = true) || 
            message.contains("timed out", ignoreCase = true) -> 
                "Connection timeout. Check IP address and try different port (8728 or 8729)"
            
            message.contains("authentication", ignoreCase = true) ||
            message.contains("login", ignoreCase = true) ||
            message.contains("invalid", ignoreCase = true) ||
            message.contains("password", ignoreCase = true) -> 
                "Login failed. Check username and password"
            
            message.contains("SSL", ignoreCase = true) || 
            message.contains("ssl", ignoreCase = true) ||
            message.contains("TLS", ignoreCase = true) -> 
                "SSL connection failed. Try non-SSL option (port 8728)"
            
            message.contains("certificate", ignoreCase = true) -> 
                "SSL Certificate error. Try non-SSL connection or check router SSL settings"
            
            message.contains("host unreachable", ignoreCase = true) ||
            message.contains("unreachable", ignoreCase = true) -> 
                "Router not reachable. Check IP address"
            
            message.contains("port", ignoreCase = true) ||
            message.contains("closed", ignoreCase = true) -> 
                "API port not open. Enable API on router:\n/ip service enable api"
            
            else -> "Connection error: $message"
        }
    }

    suspend fun connectWithRetry(
        host: String,
        username: String,
        password: String,
        preferredType: ConnectionType = ConnectionType.API
    ): ConnectionResult = withContext(Dispatchers.IO) {
        val ports = when (preferredType) {
            ConnectionType.API -> listOf(Pair(DEFAULT_API_PORT, false), Pair(DEFAULT_API_SSL_PORT, true))
            ConnectionType.API_SSL -> listOf(Pair(DEFAULT_API_SSL_PORT, true), Pair(DEFAULT_API_PORT, false))
        }

        for ((port, ssl) in ports) {
            val portOpen = checkPort(host, port)
            if (portOpen) {
                val result = connectAndFetch(host, port, username, password, ssl)
                if (result.isSuccess) {
                    return@withContext result
                }
            }
        }

        ConnectionResult(
            isSuccess = false,
            message = "Could not connect. Make sure API service is enabled on router:\n/ip service enable api\n/ip service enable api-ssl"
        )
    }

    private fun getSystemInfo(connection: ApiConnection): RouterInfo {
        return try {
            val result = connection.execute("/system/resource/print")
            if (result.isEmpty()) return RouterInfo()

            val r = result[0]
            RouterInfo(
                identity = r["board-name"]?.toString() ?: "",
                version = r["version"]?.toString() ?: "",
                uptime = r["uptime"]?.toString() ?: "",
                cpuLoad = r["cpu-load"]?.toString() ?: "",
                freeMemory = r["free-memory"]?.toString()?.toLongOrNull() ?: 0,
                totalMemory = r["total-memory"]?.toString()?.toLongOrNull() ?: 0,
                cpuCount = r["cpu-count"]?.toString()?.toIntOrNull() ?: 0,
                architectureName = r["architecture-name"]?.toString() ?: "",
                boardName = r["board-name"]?.toString() ?: ""
            )
        } catch (e: Exception) {
            RouterInfo()
        }
    }

    private fun getInterfaces(connection: ApiConnection): List<RouterInterface> {
        return try {
            val result = connection.execute("/interface/print")
            result.map { r ->
                RouterInterface(
                    name = r["name"]?.toString() ?: "",
                    type = r["type"]?.toString() ?: "",
                    running = r["running"]?.toString() == "true",
                    disabled = r["disabled"]?.toString() == "true",
                    macAddress = r["mac-address"]?.toString() ?: "",
                    speed = r["speed"]?.toString() ?: "",
                    bytesIn = r["bytes-in"]?.toString()?.toLongOrNull() ?: 0,
                    bytesOut = r["bytes-out"]?.toString()?.toLongOrNull() ?: 0
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun getIpAddresses(connection: ApiConnection): List<IpAddress> {
        return try {
            val result = connection.execute("/ip/address/print")
            result.map { r ->
                IpAddress(
                    address = r["address"]?.toString()?.split("/")?.firstOrNull() ?: "",
                    network = r["network"]?.toString() ?: "",
                    interface_ = r["interface"]?.toString() ?: "",
                    disabled = r["disabled"]?.toString() == "true"
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun getServices(connection: ApiConnection): List<RouterService> {
        return try {
            val result = connection.execute("/ip/service/print")
            result.map { r ->
                RouterService(
                    name = r["name"]?.toString() ?: "",
                    port = r["port"]?.toString() ?: "",
                    disabled = r["disabled"]?.toString() == "true",
                    available = r["disabled"]?.toString() != "true"
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun getActiveUsers(connection: ApiConnection): List<ActiveUser> {
        return try {
            val result = connection.execute("/ip/active/print")
            result.map { r ->
                ActiveUser(
                    name = r["name"]?.toString() ?: "",
                    service = r["service"]?.toString() ?: "",
                    address = r["address"]?.toString() ?: "",
                    uptime = r["uptime"]?.toString() ?: ""
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
