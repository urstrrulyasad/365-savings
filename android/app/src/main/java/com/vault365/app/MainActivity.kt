package com.vault365.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.ui.analytics.AnalyticsScreen
import com.vault365.app.ui.board.NumberBoardScreen
import com.vault365.app.ui.components.CashMatcherSheet
import com.vault365.app.ui.components.ChallengeManagerSheet
import com.vault365.app.ui.history.HistoryScreen
import com.vault365.app.ui.home.HomeScreen
import com.vault365.app.ui.settings.SettingsScreen
import com.vault365.app.ui.theme.Vault365Theme
import com.vault365.app.ui.viewmodel.VaultMainViewModel
import com.vault365.app.ui.viewmodel.VaultUiEvent
import com.vault365.app.worker.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

enum class VaultRoute(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Default.Home),
    BOARD("board", "Board", Icons.Default.GridView),
    ANALYTICS("analytics", "Analytics", Icons.Default.Analytics),
    HISTORY("history", "History", Icons.Default.History),
    SETTINGS("settings", "Settings", Icons.Default.Settings),
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var initialRoute by mutableStateOf(VaultRoute.HOME.route)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntentDestination(intent)
        setContent {
            Vault365App(initialRoute = initialRoute)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentDestination(intent)
    }

    private fun handleIntentDestination(intent: Intent?) {
        if (intent?.getStringExtra(NotificationHelper.EXTRA_DESTINATION) == NotificationHelper.DEST_NUMBER_BOARD) {
            initialRoute = VaultRoute.BOARD.route
        }
    }
}

@Composable
fun Vault365App(
    initialRoute: String,
    viewModel: VaultMainViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    var showCashMatcherSheet by remember { mutableStateOf(false) }
    var showChallengeManagerSheet by remember { mutableStateOf(false) }

    val darkTheme = when (state.userPreferences.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // SAF launchers for JSON backup, JSON restore, and CSV export
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (val res = viewModel.buildJsonBackup()) {
                    is DomainResult.Success -> {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(res.data.toByteArray(Charsets.UTF_8))
                        }
                        snackbarHostState.showSnackbar("Backup exported.")
                    }
                    is DomainResult.Error -> snackbarHostState.showSnackbar(res.message)
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (val res = viewModel.buildActiveCsv()) {
                    is DomainResult.Success -> {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(res.data.toByteArray(Charsets.UTF_8))
                        }
                        snackbarHostState.showSnackbar("CSV exported.")
                    }
                    is DomainResult.Error -> snackbarHostState.showSnackbar(res.message)
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader().readText()
            }
            if (content != null) {
                viewModel.inspectBackupJson(content)
            }
        }
    }

    LaunchedEffect(initialRoute) {
        if (initialRoute == VaultRoute.BOARD.route) {
            navController.navigate(VaultRoute.BOARD.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is VaultUiEvent.Message -> snackbarHostState.showSnackbar(event.text)
                is VaultUiEvent.NavigateToBoard -> {
                    navController.navigate(VaultRoute.BOARD.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    fun navigateTab(route: VaultRoute) {
        navController.navigate(route.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Vault365Theme(darkTheme = darkTheme) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination
                NavigationBar {
                    VaultRoute.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(destination) },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = VaultRoute.HOME.route,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(VaultRoute.HOME.route) {
                    HomeScreen(
                        state = state,
                        onOpenBoard = { navigateTab(VaultRoute.BOARD) },
                        onOpenHistory = { navigateTab(VaultRoute.HISTORY) },
                        onOpenSettings = { navigateTab(VaultRoute.SETTINGS) },
                        onOpenCashMatcher = { showCashMatcherSheet = true },
                        onOpenChallengeSwitcher = { showChallengeManagerSheet = true },
                        onQuickPayNumbers = { nums, note -> viewModel.quickPayNumbers(nums, note) },
                    )
                }
                composable(VaultRoute.BOARD.route) {
                    NumberBoardScreen(
                        state = state,
                        onToggleSelect = viewModel::toggleNumberSelection,
                        onClearSelection = viewModel::clearSelection,
                        onConfirmPayment = viewModel::confirmSelectedPayment,
                        onReverseSingleNumber = { txId, num, reason ->
                            viewModel.reversePayment(txId, listOf(num), reason)
                        },
                        onFilterStatusChange = viewModel::setFilterStatus,
                        onSearchQueryChange = viewModel::setSearchQuery,
                        onRangeChange = viewModel::setRangeFilter,
                        onToggleSort = viewModel::toggleSortOrder,
                        onOpenCashMatcher = { showCashMatcherSheet = true },
                    )
                }
                composable(VaultRoute.ANALYTICS.route) {
                    AnalyticsScreen(state = state)
                }
                composable(VaultRoute.HISTORY.route) {
                    HistoryScreen(
                        state = state,
                        onReverseTransaction = viewModel::reversePayment,
                        onUpdateNote = viewModel::updateTransactionNote,
                        onExportCsv = { exportCsvLauncher.launch("365-vault-ledger.csv") },
                    )
                }
                composable(VaultRoute.SETTINGS.route) {
                    SettingsScreen(
                        state = state,
                        currencies = remember { viewModel.availableCurrencies() },
                        onChangeUnlockedCurrency = viewModel::changeChallengeCurrency,
                        onCreateNewCurrencyChallenge = viewModel::createChallenge,
                        onUpdateReminder = viewModel::updateReminder,
                        onTestNotification = viewModel::sendTestNotification,
                        onSetThemeMode = viewModel::setThemeMode,
                        onExportJsonBackup = { exportJsonLauncher.launch("365-vault-backup.json") },
                        onPickRestoreJson = { openBackupLauncher.launch(arrayOf("application/json")) },
                        onExportCsv = { exportCsvLauncher.launch("365-vault-ledger.csv") },
                        onConfirmRestore = viewModel::confirmRestoreBackup,
                        onCancelRestore = viewModel::cancelPendingRestore,
                    )
                }
            }
        }

        if (showCashMatcherSheet) {
            CashMatcherSheet(
                currencyCode = state.activeChallenge?.currencyCode ?: "INR",
                remainingTargetUnits = state.summary?.remainingUnits ?: 66_795L,
                inputAmount = state.matcherInput,
                isSearching = state.isMatcherSearching,
                result = state.matcherResult,
                onInputChange = viewModel::updateMatcherInput,
                onSearch = viewModel::runCashMatcher,
                onSelectCombination = { nums ->
                    showCashMatcherSheet = false
                    viewModel.applyMatcherOptionToBoard(nums)
                },
                onPayImmediately = { nums ->
                    showCashMatcherSheet = false
                    viewModel.quickPayNumbers(nums, "Cash Matcher exact pay")
                },
                onDismiss = { showCashMatcherSheet = false },
            )
        }

        if (showChallengeManagerSheet) {
            ChallengeManagerSheet(
                summaries = state.allChallengeSummaries,
                activeChallengeId = state.activeChallenge?.id,
                availableCurrencies = remember { viewModel.availableCurrencies() },
                onSwitchChallenge = viewModel::switchChallenge,
                onCreateChallenge = viewModel::createChallenge,
                onArchiveChallenge = viewModel::archiveChallenge,
                onReopenChallenge = viewModel::reopenChallenge,
                onDeleteChallenge = viewModel::deleteChallengePermanently,
                onDismiss = { showChallengeManagerSheet = false },
            )
        }
    }
}
