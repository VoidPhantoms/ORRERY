package io.orrery.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.orrery.android.ui.OrreryViewModel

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
    val useNavigationRail = LocalConfiguration.current.screenWidthDp >= 640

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
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("ORRERY", fontWeight = FontWeight.Bold)
                            Text(
                                "Library workspace · Offline ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (!useNavigationRail) {
                        IconButton(onClick = { nav.navigate("settings") { launchSingleTop = true } }) {
                            Icon(Icons.Default.Settings, contentDescription = "System settings")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    destinations.take(5).forEach { item ->
                        NavigationBarItem(
                            selected = currentEntry?.destination?.route == item.route,
                            onClick = { nav.navigate(item.route) {
                                popUpTo(nav.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            } },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    header = {
                        Column(
                            modifier = Modifier.padding(top = 12.dp, bottom = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(R.drawable.orrery_logo),
                                contentDescription = "ORRERY library logo",
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                ) {
                    destinations.forEach { item ->
                        NavigationRailItem(
                            selected = currentEntry?.destination?.route == item.route,
                            onClick = { nav.navigate(item.route) {
                                popUpTo(nav.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            } },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label, maxLines = 1) },
                            alwaysShowLabel = true
                        )
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                NavHost(
                    navController = nav,
                    startDestination = "dashboard",
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    composable("dashboard") { DashboardScreen(vm) }
                    composable("books") { BooksScreen(vm) }
                    composable("members") { MembersScreen(vm) }
                    composable("loans") { LoansScreen(vm) }
                    composable("reports") { ReportsScreen(vm) }
                    composable("settings") { SettingsScreen(vm) }
                }
                val message by vm.message.collectAsState()
                if (message.isNotEmpty()) {
                    Snackbar(
                        Modifier.padding(12.dp),
                        action = {
                            TextButton(onClick = { vm.message.value = "" }) { Text("Dismiss") }
                        }
                    ) { Text(message) }
                }
            }
        }
    }
}
