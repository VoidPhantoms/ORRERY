package io.orrery.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.orrery.android.data.*
import io.orrery.android.data.entity.*
import io.orrery.android.ui.OrreryTheme
import io.orrery.android.ui.OrreryViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = LibraryRepository(OrreryDatabase.get(this))
        setContent {
            val vm: OrreryViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    OrreryViewModel(repository) as T
            })
            val settings by vm.settings.collectAsState()
            LaunchedEffect(settings["notifications_enabled"]) {
                if (settings.isNotEmpty()) {
                    io.orrery.android.notifications.LocalAlertScheduler.sync(
                        this@MainActivity,
                        settings["notifications_enabled"] == "true"
                    )
                }
            }
            OrreryTheme(settings["theme"] ?: "dark", settings["accent"] ?: "crimson") {
                OrreryApp(vm)
            }
        }
    }
}
