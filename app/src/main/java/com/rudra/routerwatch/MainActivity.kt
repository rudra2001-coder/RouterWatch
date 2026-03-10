package com.rudra.routerwatch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rudra.routerwatch.data.model.ConnectionResult
import com.rudra.routerwatch.ui.screens.DashboardScreen
import com.rudra.routerwatch.ui.screens.LoginScreen
import com.rudra.routerwatch.ui.theme.RouterWatchTheme
import com.rudra.routerwatch.ui.viewmodel.RouterViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RouterWatchTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RouterApp()
                }
            }
        }
    }
}

sealed class Screen {
    data object Login : Screen()
    data class Dashboard(val connectionResult: ConnectionResult) : Screen()
}

@Composable
fun RouterApp(
    viewModel: RouterViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Login) }
    var connectionResult by remember { mutableStateOf<ConnectionResult?>(null) }

    when (val screen = currentScreen) {
        is Screen.Login -> {
            LoginScreen(
                uiState = uiState,
                onHostChange = viewModel::updateHost,
                onPortChange = viewModel::updatePort,
                onUsernameChange = viewModel::updateUsername,
                onPasswordChange = viewModel::updatePassword,
                onConnect = viewModel::connect,
                onConnectionSuccess = { result ->
                    connectionResult = result
                    currentScreen = Screen.Dashboard(result)
                },
                onCheckPorts = viewModel::checkAvailablePorts,
                onUseSslChange = viewModel::updateUseSsl
            )
        }
        is Screen.Dashboard -> {
            connectionResult?.let { result ->
                DashboardScreen(
                    connectionResult = result,
                    onDisconnect = {
                        viewModel.disconnect()
                        currentScreen = Screen.Login
                    }
                )
            }
        }
    }
}
