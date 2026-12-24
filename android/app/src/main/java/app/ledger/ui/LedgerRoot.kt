package app.ledger.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import app.ledger.LedgerApp
import app.ledger.R
import app.ledger.auth.AuthState
import app.ledger.ui.components.Avatar
import app.ledger.ui.components.LoadingState
import app.ledger.ui.components.LocalMessenger
import app.ledger.ui.components.Messenger
import app.ledger.ui.screens.AccountsScreen
import app.ledger.ui.screens.AdvisorScreen
import app.ledger.ui.screens.AnalyticsScreen
import app.ledger.ui.screens.AuditScreen
import app.ledger.ui.screens.BudgetsScreen
import app.ledger.ui.screens.CreditScreen
import app.ledger.ui.screens.DashboardScreen
import app.ledger.ui.screens.ExportScreen
import app.ledger.ui.screens.GoalsScreen
import app.ledger.ui.screens.ImportsScreen
import app.ledger.ui.screens.InvestmentsScreen
import app.ledger.ui.screens.ProfileScreen
import app.ledger.ui.screens.QuickAddSheet
import app.ledger.ui.screens.SignInScreen
import app.ledger.ui.screens.SmsScreen
import app.ledger.ui.screens.TransactionsScreen
import app.ledger.ui.theme.LedgerColors

enum class Screen(val route: String, val title: String, val icon: ImageVector) {
    Dashboard("dashboard", "Home", Icons.Outlined.Home),
    Transactions("transactions", "Activity", Icons.AutoMirrored.Outlined.List),
    Advisor("advisor", "Advisor", Icons.Outlined.ChatBubbleOutline),
    Budgets("budgets", "Budgets", Icons.Outlined.PieChart),
    Goals("goals", "Goals", Icons.Outlined.Flag),
    Accounts("accounts", "Accounts", Icons.Outlined.AccountBalanceWallet),
    Investments("investments", "Investments", Icons.Outlined.WorkOutline),
    Analytics("analytics", "Analytics", Icons.Outlined.BarChart),
    Credit("credit", "Credit health", Icons.Outlined.Speed),
    Imports("imports", "Statement imports", Icons.Outlined.UploadFile),
    Sms("sms", "SMS import", Icons.Outlined.Sms),
    Export("export", "Export and GST", Icons.Outlined.Download),
    Audit("audit", "Audit log", Icons.Outlined.Shield),
    Profile("profile", "Profile", Icons.Outlined.Home);

    companion object {
        val tabs = listOf(Dashboard, Transactions, Advisor)
        val more = listOf(Budgets, Goals, Accounts, Investments, Analytics, Credit, Imports, Sms, Export, Audit)
        fun of(route: String?): Screen? = entries.firstOrNull { route?.substringBefore('?') == it.route }
    }
}

@Composable
fun LedgerRoot(authState: AuthState, launchTarget: String?, onTargetHandled: () -> Unit) {
    val app = LedgerApp.instance
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, scope) }
    CompositionLocalProvider(LocalMessenger provides messenger) {
        when (authState) {
            AuthState.Checking -> Box(Modifier.fillMaxSize().background(LedgerColors.Bg))
            AuthState.SignedOut -> Scaffold(
                containerColor = LedgerColors.Bg,
                snackbarHost = { LedgerSnackbar(snackbar) },
            ) { padding -> Box(Modifier.padding(padding)) { SignInScreen() } }
            is AuthState.SignedIn -> {
                val session = remember(authState.userId) { LedgerSession(app.api) }
                LaunchedEffect(session) { session.load() }
                CompositionLocalProvider(LocalSession provides session) {
                    Shell(snackbar, launchTarget, onTargetHandled)
                }
            }
        }
    }
}

@Composable
private fun LedgerSnackbar(host: SnackbarHostState) {
    SnackbarHost(host) { data ->
        Snackbar(data, containerColor = LedgerColors.Surface2, contentColor = LedgerColors.Text,
            dismissActionContentColor = LedgerColors.TextSecondary, shape = RoundedCornerShape(12.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(snackbar: SnackbarHostState, launchTarget: String?, onTargetHandled: () -> Unit) {
    val session = LocalSession.current
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = Screen.of(entry?.destination?.route) ?: Screen.Dashboard
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    val profile = session.profile
    val scope = rememberCoroutineScope()

    // The navigation graph only exists once the profile has loaded, so wait for it.
    LaunchedEffect(launchTarget, profile != null) {
        if (profile == null) return@LaunchedEffect
        when (launchTarget) {
            null -> return@LaunchedEffect
            "add" -> addOpen = true
            else -> Screen.of(launchTarget)?.let { nav.open(it) }
        }
        onTargetHandled()
    }

    if (profile == null) {
        Scaffold(containerColor = LedgerColors.Bg) { padding ->
            Box(Modifier.padding(padding)) {
                if (session.loadError != null) {
                    app.ledger.ui.components.ErrorState(
                        session.loadError!!,
                        onRetry = { scope.launch { session.load() } },
                        modifier = Modifier.padding(16.dp),
                    )
                } else LoadingState(label = "Loading your ledger")
            }
        }
        return
    }

    val isTab = current in Screen.tabs
    Scaffold(
        containerColor = LedgerColors.Bg,
        snackbarHost = { LedgerSnackbar(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LedgerColors.Bg, scrolledContainerColor = LedgerColors.Bg),
                navigationIcon = {
                    if (isTab) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(22.dp))
                        }
                    } else {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = { if (isTab) Text("Ledger", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton(onClick = { nav.open(Screen.Transactions, search = true) }) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search transactions")
                    }
                    Box(Modifier.padding(end = 12.dp).clip(CircleShape).clickable { nav.open(Screen.Profile) }
                        .semantics { contentDescription = "Profile" }) {
                        Avatar(profile.display_name ?: profile.email, profile.avatar_url, 32.dp)
                    }
                },
            )
        },
        bottomBar = {
            BottomBar(current, onTab = { nav.open(it) }, onAdd = { addOpen = true }, onMore = { moreOpen = true })
        },
    ) { padding ->
        NavHost(
            nav,
            startDestination = Screen.Dashboard.route,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable(Screen.Dashboard.route) {
                DashboardScreen(onNavigate = { screen, filter -> nav.open(screen, filter = filter) }, onAdd = { addOpen = true })
            }
            composable(
                "${Screen.Transactions.route}?filter={filter}&search={search}",
                arguments = listOf(
                    navArgument("filter") { type = NavType.StringType; nullable = true },
                    navArgument("search") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { backStack ->
                TransactionsScreen(
                    initialFilter = backStack.arguments?.getString("filter"),
                    startSearch = backStack.arguments?.getBoolean("search") == true,
                )
            }
            composable(Screen.Advisor.route) { AdvisorScreen(onNavigate = { nav.open(it) }, onAdd = { addOpen = true }) }
            composable(Screen.Budgets.route) { BudgetsScreen() }
            composable(Screen.Goals.route) { GoalsScreen() }
            composable(Screen.Accounts.route) { AccountsScreen() }
            composable(Screen.Investments.route) { InvestmentsScreen() }
            composable(Screen.Analytics.route) { AnalyticsScreen(onNavigate = { nav.open(it) }) }
            composable(Screen.Credit.route) { CreditScreen() }
            composable(Screen.Imports.route) { ImportsScreen(onAdd = { addOpen = true }) }
            composable(Screen.Sms.route) { SmsScreen() }
            composable(Screen.Export.route) { ExportScreen() }
            composable(Screen.Audit.route) { AuditScreen() }
            composable(Screen.Profile.route) { ProfileScreen(onNavigate = { nav.open(it) }) }
        }
    }

    if (addOpen) QuickAddSheet(onDismiss = { addOpen = false }, onOpenImports = { addOpen = false; nav.open(Screen.Imports) })
    if (moreOpen) MoreSheet(onDismiss = { moreOpen = false }, onOpen = { moreOpen = false; nav.open(it) })
}

private fun NavHostController.open(screen: Screen, filter: String? = null, search: Boolean = false) {
    val route = if (screen == Screen.Transactions) {
        buildString {
            append(screen.route)
            append("?search=$search")
            if (filter != null) append("&filter=$filter")
        }
    } else screen.route
    navigate(route) {
        if (screen in Screen.tabs) {
            popUpTo(Screen.Dashboard.route) { saveState = screen != Screen.Transactions }
            restoreState = screen != Screen.Transactions
        }
        launchSingleTop = true
    }
}

@Composable
private fun BottomBar(current: Screen, onTab: (Screen) -> Unit, onAdd: () -> Unit, onMore: () -> Unit) {
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = LedgerColors.Primary,
        selectedTextColor = LedgerColors.Text,
        indicatorColor = LedgerColors.PrimarySoft,
        unselectedIconColor = LedgerColors.TextSecondary,
        unselectedTextColor = LedgerColors.TextSecondary,
    )
    NavigationBar(containerColor = LedgerColors.Bg, tonalElevation = 0.dp) {
        listOf(Screen.Dashboard, Screen.Transactions).forEach { screen ->
            NavigationBarItem(
                selected = current == screen, onClick = { onTab(screen) },
                icon = { Icon(screen.icon, contentDescription = null) }, label = { Text(screen.title) }, colors = itemColors,
            )
        }
        NavigationBarItem(
            selected = false, onClick = onAdd,
            icon = {
                Box(Modifier.size(44.dp, 32.dp).clip(RoundedCornerShape(12.dp)).background(LedgerColors.Primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = LedgerColors.PrimaryInk)
                }
            },
            label = { Text("Add") },
            colors = itemColors.copy(selectedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
        )
        NavigationBarItem(
            selected = current == Screen.Advisor, onClick = { onTab(Screen.Advisor) },
            icon = { Icon(Screen.Advisor.icon, contentDescription = null) }, label = { Text("Advisor") }, colors = itemColors,
        )
        NavigationBarItem(
            selected = current in Screen.more, onClick = onMore,
            icon = { Icon(Icons.Outlined.Apps, contentDescription = null) }, label = { Text("More") }, colors = itemColors,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(onDismiss: () -> Unit, onOpen: (Screen) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LedgerColors.Surface,
    ) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text("All pages", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(Screen.more) { screen ->
                    Column(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(LedgerColors.Surface2)
                            .border(1.dp, LedgerColors.Border, RoundedCornerShape(14.dp))
                            .clickable { onOpen(screen) }.aspectRatio(1.05f).padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(screen.icon, contentDescription = null, tint = LedgerColors.Primary)
                        Spacer(Modifier.height(8.dp))
                        Text(screen.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
