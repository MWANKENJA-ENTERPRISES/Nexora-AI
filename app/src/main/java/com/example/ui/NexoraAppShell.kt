package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.localization.AppLanguage
import com.example.localization.LocalStrings
import com.example.localization.stringsFor
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.screens.AuthLandingScreen
import com.example.ui.screens.BillingScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.OwnerAdminScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.NexoraGold
import com.example.ui.theme.NexoraTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

const val ROUTE_STUDIO = "studio"
const val ROUTE_HISTORY = "history"
const val ROUTE_BILLING = "billing"
const val ROUTE_OWNER_ADMIN = "owner_admin"
const val ROUTE_SETTINGS = "settings"

private data class NavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String,
)

@Composable
fun NexoraAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var landingLang by remember { mutableStateOf(AppLanguage.EN) }
    var landingDark by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        NexoraTheme(darkTheme = landingDark) {
            CompositionLocalProvider(LocalStrings provides stringsFor(landingLang)) {
                AuthLandingScreen(
                    language = landingLang,
                    darkTheme = landingDark,
                    onToggleLanguage = {
                        landingLang = if (landingLang == AppLanguage.EN) AppLanguage.SW else AppLanguage.EN
                    },
                    onToggleTheme = { landingDark = !landingDark },
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                )
            }
        }
    } else {
        key(user.uid) {
            NexoraAuthenticatedShell(
                currentUserId = user.uid,
                onSignedOut = { currentUser = null },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NexoraAuthenticatedShell(
    currentUserId: String,
    onSignedOut: () -> Unit,
) {
    val viewModel: NexoraViewModel = viewModel(
        key = currentUserId,
        factory = NexoraViewModel.provideFactory(currentUserId),
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val generationsState by viewModel.generationsState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val packages by viewModel.packagesState.collectAsStateWithLifecycle()
    val models by viewModel.modelsState.collectAsStateWithLifecycle()
    val config by viewModel.platformConfigState.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val workerState by viewModel.workerState.collectAsStateWithLifecycle()
    val workerBearerToken by viewModel.workerBearerToken.collectAsStateWithLifecycle()
    val enhancingPrompt by viewModel.enhancingPrompt.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val pendingPayments by viewModel.pendingPayments.collectAsStateWithLifecycle()
    val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()

    val activeProfile = (profileState as? UiState.Success)?.data ?: UserProfile(
        userId = currentUserId,
        email = Firebase.auth.currentUser?.email ?: "",
        displayName = Firebase.auth.currentUser?.displayName ?: "Creator",
    )

    LaunchedEffect(activeProfile.role, activeProfile.email) {
        if (activeProfile.ownerOrAdmin()) {
            viewModel.startOwnerStreams()
        }
    }

    val appLang = if (activeProfile.preferredLanguage == "sw") AppLanguage.SW else AppLanguage.EN
    val strings = stringsFor(appLang)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_STUDIO

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val destinations = buildList {
        add(NavDestination(ROUTE_STUDIO, strings.navStudio, Icons.Default.AutoAwesome, "nav_studio"))
        add(NavDestination(ROUTE_HISTORY, strings.navHistory, Icons.Default.History, "nav_history"))
        add(NavDestination(ROUTE_BILLING, strings.navCredits, Icons.Default.AccountBalanceWallet, "nav_billing"))
        if (activeProfile.ownerOrAdmin()) {
            add(NavDestination(ROUTE_OWNER_ADMIN, strings.navOwnerAdmin, Icons.Default.AdminPanelSettings, "nav_owner"))
        }
        add(NavDestination(ROUTE_SETTINGS, strings.navSettings, Icons.Default.Settings, "nav_settings"))
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(ROUTE_STUDIO) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    NexoraTheme(darkTheme = activeProfile.darkTheme) {
        CompositionLocalProvider(LocalStrings provides strings) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth >= 720.dp
                var sidebarExpanded by remember { mutableStateOf(true) }
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()

                val scaffoldContent: @Composable () -> Unit = {
                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                navigationIcon = {
                                    IconButton(
                                        onClick = {
                                            if (isWideScreen) {
                                                sidebarExpanded = !sidebarExpanded
                                            } else {
                                                scope.launch { drawerState.open() }
                                            }
                                        },
                                        modifier = Modifier.testTag("sidebar_toggle_button"),
                                    ) {
                                        Icon(Icons.Default.Menu, contentDescription = "Toggle Navigation")
                                    }
                                },
                                title = {
                                    Column {
                                        Text(strings.brandTitle, style = MaterialTheme.typography.titleLarge)
                                        Text(strings.ownerOrg, style = MaterialTheme.typography.labelSmall, color = NexoraGold)
                                    }
                                },
                                actions = {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.padding(end = 12.dp),
                                    ) {
                                        Text(
                                            text = if (activeProfile.ownerOrAdmin()) "OWNER"
                                            else "${activeProfile.creditsBalance} CR",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = NexoraGold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                },
                            )
                        },
                        bottomBar = {
                            if (!isWideScreen) {
                                NavigationBar {
                                    destinations.forEach { dest ->
                                        NavigationBarItem(
                                            selected = currentRoute == dest.route,
                                            onClick = { navigateTo(dest.route) },
                                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                                            label = { Text(dest.label, maxLines = 1) },
                                            modifier = Modifier.testTag(dest.testTag),
                                        )
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            if (isWideScreen && sidebarExpanded) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.width(88.dp),
                                ) {
                                    Spacer(Modifier.size(12.dp))
                                    destinations.forEach { dest ->
                                        NavigationRailItem(
                                            selected = currentRoute == dest.route,
                                            onClick = { navigateTo(dest.route) },
                                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                                            label = { Text(dest.label, maxLines = 1) },
                                            modifier = Modifier.testTag(dest.testTag),
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                if (profileState is UiState.Loading) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                } else {
                                    NavHost(
                                        navController = navController,
                                        startDestination = ROUTE_STUDIO,
                                    ) {
                                        composable(ROUTE_STUDIO) {
                                            StudioScreen(
                                                profile = activeProfile,
                                                config = config,
                                                models = models,
                                                studioState = studioState,
                                                workerState = workerState,
                                                enhancingPrompt = enhancingPrompt,
                                                viewModel = viewModel,
                                            )
                                        }
                                        composable(ROUTE_HISTORY) {
                                            HistoryScreen(
                                                generationsState = generationsState,
                                                viewModel = viewModel,
                                            )
                                        }
                                        composable(ROUTE_BILLING) {
                                            BillingScreen(
                                                profile = activeProfile,
                                                config = config,
                                                packages = packages,
                                                transactionsState = transactionsState,
                                                viewModel = viewModel,
                                            )
                                        }
                                        composable(ROUTE_OWNER_ADMIN) {
                                            OwnerAdminScreen(
                                                config = config,
                                                models = models,
                                                allUsers = allUsers,
                                                pendingPayments = pendingPayments,
                                                systemLogs = systemLogs,
                                                workerState = workerState,
                                                workerBearerToken = workerBearerToken,
                                                viewModel = viewModel,
                                            )
                                        }
                                        composable(ROUTE_SETTINGS) {
                                            ProfileSettingsScreen(
                                                profile = activeProfile,
                                                viewModel = viewModel,
                                                onSignedOut = onSignedOut,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWideScreen) {
                    scaffoldContent()
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(strings.brandTitle, style = MaterialTheme.typography.headlineSmall)
                                    Text(strings.ownerOrg, style = MaterialTheme.typography.labelMedium, color = NexoraGold)
                                    Text(activeProfile.email, style = MaterialTheme.typography.bodyMedium)
                                }
                                destinations.forEach { dest ->
                                    NavigationDrawerItem(
                                        label = { Text(dest.label) },
                                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                                        selected = currentRoute == dest.route,
                                        onClick = {
                                            scope.launch { drawerState.close() }
                                            navigateTo(dest.route)
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        },
                        content = scaffoldContent,
                    )
                }
            }
        }
    }
}
