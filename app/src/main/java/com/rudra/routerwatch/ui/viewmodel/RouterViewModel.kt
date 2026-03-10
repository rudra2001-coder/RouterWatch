package com.rudra.routerwatch.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudra.routerwatch.data.model.ConnectionResult
import com.rudra.routerwatch.data.model.ConnectionType
import com.rudra.routerwatch.data.repository.MikroTikService
import com.rudra.routerwatch.data.repository.MikroTikService.Companion.DEFAULT_API_SSL_PORT
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RouterUiState(
    val isLoading: Boolean = false,
    val isConnected: Boolean = false,
    val connectionResult: ConnectionResult? = null,
    val host: String = "",
    val port: String = "8728",
    val username: String = "",
    val password: String = "",
    val useSsl: Boolean = false,
    val autoDetectPort: Boolean = true,
    val availablePorts: Map<ConnectionType, Boolean> = emptyMap(),
    val errorMessage: String? = null
)

class RouterViewModel : ViewModel() {
    private val service = MikroTikService()

    private val _uiState = MutableStateFlow(RouterUiState())
    val uiState: StateFlow<RouterUiState> = _uiState.asStateFlow()

    fun updateHost(host: String) {
        _uiState.value = _uiState.value.copy(host = host, availablePorts = emptyMap())
    }

    fun updatePort(port: String) {
        val portNum = port.toIntOrNull()
        val detectedSsl = portNum == DEFAULT_API_SSL_PORT
        _uiState.value = _uiState.value.copy(
            port = port, 
            autoDetectPort = false,
            useSsl = detectedSsl
        )
    }

    fun updateUsername(username: String) {
        _uiState.value = _uiState.value.copy(username = username)
    }

    fun updatePassword(password: String) {
        _uiState.value = _uiState.value.copy(password = password)
    }

    fun updateUseSsl(useSsl: Boolean) {
        _uiState.value = _uiState.value.copy(
            useSsl = useSsl,
            port = if (useSsl) "8729" else "8728"
        )
    }

    fun updateAutoDetectPort(autoDetect: Boolean) {
        _uiState.value = _uiState.value.copy(autoDetectPort = autoDetect)
    }

    fun checkAvailablePorts() {
        val host = _uiState.value.host
        if (host.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter IP address first")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)

            val isReachable = service.pingRouter(host)
            if (!isReachable) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "Router not reachable. Check IP address"
                )
                return@launch
            }

            val ports = service.checkBothPorts(host)
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                availablePorts = ports,
                port = when {
                    ports[ConnectionType.API_SSL] == true -> "8729"
                    ports[ConnectionType.API] == true -> "8728"
                    else -> "8728"
                },
                useSsl = ports[ConnectionType.API_SSL] == true,
                errorMessage = if (ports.values.none { it }) "No API ports open. Enable API on router" else null
            )
        }
    }

    fun connect() {
        val state = _uiState.value

        if (state.host.isBlank()) {
            _uiState.value = state.copy(errorMessage = "Please enter IP address")
            return
        }

        if (state.port.isBlank() && !state.autoDetectPort) {
            _uiState.value = state.copy(errorMessage = "Please enter port")
            return
        }

        if (!state.autoDetectPort) {
            val port = state.port.toIntOrNull()
            if (port == null || port <= 0 || port > 65535) {
                _uiState.value = state.copy(errorMessage = "Invalid port number")
                return
            }
        }

        if (state.username.isBlank()) {
            _uiState.value = state.copy(errorMessage = "Please enter username")
            return
        }

        if (state.password.isBlank()) {
            _uiState.value = state.copy(errorMessage = "Please enter password")
            return
        }

        viewModelScope.launch {
            _uiState.value = state.copy(isLoading = true, errorMessage = null)

            val isReachable = service.pingRouter(state.host)
            if (!isReachable) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "Router not reachable. Check IP address"
                )
                return@launch
            }

            val result = if (state.autoDetectPort) {
                val preferredType = if (state.useSsl) ConnectionType.API_SSL else ConnectionType.API
                service.connectWithRetry(
                    host = state.host,
                    username = state.username,
                    password = state.password,
                    preferredType = preferredType
                )
            } else {
                val port = state.port.toIntOrNull() ?: 8728
                service.connectAndFetch(
                    host = state.host,
                    port = port,
                    username = state.username,
                    password = state.password,
                    useSsl = state.useSsl
                )
            }

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isConnected = result.isSuccess,
                connectionResult = result,
                errorMessage = if (!result.isSuccess) result.message else null
            )
        }
    }

    fun disconnect() {
        _uiState.value = RouterUiState()
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
}
