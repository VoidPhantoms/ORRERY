package io.orrery.android

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.orrery.android.data.entity.*
import io.orrery.android.ui.OrreryViewModel
import java.time.LocalDate

private data class Destination(val label: String, val route: String, val icon: ImageVector)
private val destinations = listOf(
    Destination("Observatory", "dashboard", Icons.Default.Dashboard),
    Destination("Catalogue", "books", Icons.Default.MenuBook),
    Destination("Students", "members", Icons.Default.People),
    Destination("Circulation", "loans", Icons.Default.SwapHoriz),
    Destination("Reports", "reports", Icons.Default.Assessment),
    Destination("System", "settings", Icons.Default.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrreryApp(vm: OrreryViewModel) {
    val nav = rememberNavController()
    val currentEntry by nav.currentBackStackEntryAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.orrery_logo),
                            contentDescription = "ORRERY library logo",
                            modifier = Modifier.size(40.dp)
                        )
                        Text("ORRERY", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = { nav.navigate("settings") }) {
                        Icon(Icons.Default.Settings, contentDescription = "System settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar {
                destinations.take(5).forEach { item ->
                    NavigationBarItem(
                        selected = currentEntry?.destination?.route == item.route,
                        onClick = { nav.navigate(item.route) { launchSingleTop = true } },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            NavHost(navController = nav, startDestination = "dashboard", modifier = Modifier.weight(1f)) {
                composable("dashboard") { DashboardScreen(vm) }
                composable("books") { BooksScreen(vm) }
                composable("members") { MembersScreen(vm) }
                composable("loans") { LoansScreen(vm) }
                composable("reports") { ReportsScreen(vm) }
                composable("settings") { SettingsScreen(vm) }
            }
            val message by vm.message.collectAsState()
            if (message.isNotEmpty()) {
                Snackbar(Modifier.padding(12.dp), action = { TextButton(onClick = { vm.message.value = "" }) { Text("Dismiss") } }) { Text(message) }
            }
        }
    }
}
