package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.signOutUser
import com.example.data.ApplicationRepository
import com.example.data.AtsBoardClient
import com.example.data.DiscoverPreferences
import com.example.data.GeminiAiRepository
import com.example.data.ProfileRepository
import com.example.data.TargetCompanyRepository
import com.example.model.ThemeStyle
import com.example.ui.viewmodel.DiscoverViewModel
import com.example.ui.viewmodel.ProfileViewModel
import com.example.ui.viewmodel.TailorViewModel
import com.example.ui.viewmodel.TrackerViewModel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

object Routes {
    const val DISCOVER = "discover"
    const val TAILOR = "tailor"
    const val TRACKER = "tracker"
    const val PROFILE = "profile"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val Destinations = listOf(
    NavDestination(Routes.DISCOVER, "Discover", Icons.Filled.Explore, Icons.Outlined.Explore),
    NavDestination(Routes.TAILOR, "Tailor", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavDestination(Routes.TRACKER, "Tracker", Icons.Filled.FactCheck, Icons.Outlined.FactCheck),
    NavDestination(Routes.PROFILE, "Profile", Icons.Filled.Person, Icons.Outlined.Person)
)

@Composable
fun ApplyPilotShell(
    currentUserId: String,
    currentTheme: ThemeStyle,
    onThemeSelected: (ThemeStyle) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.DISCOVER

    // Keyed ViewModels by currentUserId so account switches never leak state or Firestore listeners
    val discoverViewModel: DiscoverViewModel = viewModel(
        key = "discover_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val prefs = DiscoverPreferences(app.applicationContext)
                DiscoverViewModel(
                    companyRepo = TargetCompanyRepository(db),
                    profileRepo = ProfileRepository(db),
                    atsClient = AtsBoardClient(),
                    aiRepo = GeminiAiRepository(prefs),
                    discoverPrefs = prefs,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val tailorViewModel: TailorViewModel = viewModel(
        key = "tailor_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val prefs = DiscoverPreferences(app.applicationContext)
                TailorViewModel(
                    appRepo = ApplicationRepository(db),
                    profileRepo = ProfileRepository(db),
                    atsClient = AtsBoardClient(),
                    aiRepo = GeminiAiRepository(prefs),
                    discoverPrefs = prefs,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val trackerViewModel: TrackerViewModel = viewModel(
        key = "tracker_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                TrackerViewModel(
                    appRepo = ApplicationRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileViewModel: ProfileViewModel = viewModel(
        key = "profile_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val prefs = DiscoverPreferences(app.applicationContext)
                ProfileViewModel(
                    profileRepo = ProfileRepository(db),
                    aiRepo = GeminiAiRepository(prefs),
                    discoverPrefs = prefs,
                    currentUserId = currentUserId
                )
            }
        }
    )

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        Destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.DISCOVER
                    ) {
                        composable(Routes.DISCOVER) {
                            DiscoverScreen(
                                viewModel = discoverViewModel,
                                onTailorJob = { job ->
                                    tailorViewModel.prepareFromDiscoveredJob(job, context.applicationContext)
                                    navigateTo(Routes.TAILOR)
                                },
                                onOpenQuickTailor = {
                                    tailorViewModel.resetToInput()
                                    navigateTo(Routes.TAILOR)
                                },
                                onOpenProfile = { navigateTo(Routes.PROFILE) }
                            )
                        }
                        composable(Routes.TAILOR) {
                            TailorScreen(
                                viewModel = tailorViewModel,
                                onGoToProfile = { navigateTo(Routes.PROFILE) },
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }
                        composable(Routes.TRACKER) {
                            TrackerScreen(
                                viewModel = trackerViewModel,
                                onOpenApplicationInStudio = { app ->
                                    tailorViewModel.openExistingApplication(app, context.applicationContext)
                                    navigateTo(Routes.TAILOR)
                                },
                                onGoToTailor = {
                                    tailorViewModel.resetToInput()
                                    navigateTo(Routes.TAILOR)
                                }
                            )
                        }
                        composable(Routes.PROFILE) {
                            ProfileScreen(
                                viewModel = profileViewModel,
                                currentTheme = currentTheme,
                                onThemeSelected = onThemeSelected,
                                onSignOut = {
                                    signOutUser(credentialManager, scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
