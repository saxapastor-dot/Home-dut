package com.saxa.domoticahub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saxa.domoticahub.ui.AddDeviceScreen
import com.saxa.domoticahub.ui.Background
import com.saxa.domoticahub.ui.DashboardScreen
import com.saxa.domoticahub.ui.HubTheme
import com.saxa.domoticahub.ui.HubViewModel
import com.saxa.domoticahub.ui.ScenesScreen
import com.saxa.domoticahub.ui.SettingsScreen
import com.saxa.domoticahub.ui.Violet

class MainActivity : ComponentActivity() {
    private val viewModel: HubViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HubTheme { HubScreen(viewModel) } }
    }

    override fun onStart() {
        super.onStart()
        viewModel.refresh()
    }
}

@Composable
private fun HubScreen(viewModel: HubViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    val tabs = listOf(
        "Inicio" to Icons.Rounded.Home,
        "Escenas" to Icons.Rounded.AutoAwesome,
        "Añadir" to Icons.Rounded.AddCircle,
        "Ajustes" to Icons.Rounded.Settings
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Violet.copy(alpha = 0.16f), Color.Transparent, Color.Transparent)))
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(containerColor = Background) {
                    tabs.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    0 -> DashboardScreen(state, viewModel)
                    1 -> ScenesScreen(state, viewModel)
                    2 -> AddDeviceScreen(state.rooms)
                    else -> SettingsScreen(state, viewModel)
                }
            }
        }
    }
}
