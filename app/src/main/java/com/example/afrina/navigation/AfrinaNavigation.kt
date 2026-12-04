package com.example.afrina.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.afrina.core.designsystem.AfrinaGoldCrest
import com.example.afrina.core.designsystem.AfrinaPalette
import com.example.afrina.core.designsystem.AfrinaSurfaceCard
import com.example.afrina.core.designsystem.StatusPill
import com.example.afrina.core.i18n.LocalAfrinaStrings
import com.example.afrina.core.i18n.LocalAppLanguage
import com.example.afrina.core.model.AppLanguage
import com.example.afrina.core.model.CloudNotification
import com.example.afrina.core.model.NotificationSeverity
import com.example.afrina.facecard.ui.FaceCardViewModel
import com.example.afrina.facecard.ui.dashboard.FaceCardDashboardScreen
import com.example.afrina.facecard.ui.directory.DirectoryScreen
import com.example.afrina.facecard.ui.operations.SalonOperationsScreen
import com.example.afrina.facecard.ui.settings.FaceCardEcosystemSettingsScreen
import com.example.afrina.facecard.ui.visitor.VisitorWorkspaceScreen
import com.example.afrina.feature.agents.AgentsScreen
import com.example.afrina.feature.agents.AgentsViewModel
import com.example.afrina.feature.dashboard.DashboardScreen
import com.example.afrina.feature.dashboard.DashboardViewModel
import com.example.afrina.feature.pipelines.PipelinesScreen
import com.example.afrina.feature.pipelines.PipelinesViewModel
import com.example.afrina.feature.projects.ProjectsScreen
import com.example.afrina.feature.projects.ProjectsViewModel
import com.example.afrina.feature.settings.SettingsScreen
import com.example.afrina.feature.settings.SettingsViewModel

enum class FaceCardDestination(val route: String, val icon: ImageVector) {
    Dashboard("fc_dashboard", Icons.Outlined.Dashboard),
    Directory("fc_directory", Icons.Outlined.TravelExplore),
    Visitor("fc_visitor", Icons.Outlined.Badge),
    Operations("fc_operations", Icons.Outlined.Storefront),
    Settings("fc_settings", Icons.Outlined.Settings),
}

enum class AfrinaDestination(val route: String, val icon: ImageVector) {
    Dashboard("dashboard", Icons.Outlined.Dashboard),
    Projects("projects", Icons.Outlined.FolderCopy),
    Agents("agents", Icons.Outlined.SmartToy),
    Pipelines("pipelines", Icons.Outlined.BuildCircle),
    Settings("settings", Icons.Outlined.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AfrinaRootShell(
    faceCardViewModel: FaceCardViewModel,
    dashboardViewModel: DashboardViewModel,
    projectsViewModel: ProjectsViewModel,
    agentsViewModel: AgentsViewModel,
    pipelinesViewModel: PipelinesViewModel,
    settingsViewModel: SettingsViewModel,
) {
    val strings = LocalAfrinaStrings.current
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN

    var inAfrinaStudio by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val faceCardState by faceCardViewModel.uiState.collectAsStateWithLifecycle()
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val projectsState by projectsViewModel.uiState.collectAsStateWithLifecycle()
    val agentsState by agentsViewModel.uiState.collectAsStateWithLifecycle()
    val pipelinesState by pipelinesViewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(faceCardState.feedbackMessage) {
        val message = faceCardState.feedbackMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            faceCardViewModel.clearFeedback()
        }
    }

    if (inAfrinaStudio) {
        BackHandler {
            inAfrinaStudio = false
        }
    }

    val fcNavController = rememberNavController()
    val fcBackStackEntry by fcNavController.currentBackStackEntryAsState()
    val fcCurrentRoute = fcBackStackEntry?.destination?.route ?: FaceCardDestination.Dashboard.route

    val afrinaNavController = rememberNavController()
    val afrinaBackStackEntry by afrinaNavController.currentBackStackEntryAsState()
    val afrinaCurrentRoute = afrinaBackStackEntry?.destination?.route ?: AfrinaDestination.Dashboard.route

    val navigateFaceCard: (FaceCardDestination) -> Unit = { dest ->
        fcNavController.navigate(dest.route) {
            popUpTo(fcNavController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateAfrina: (AfrinaDestination) -> Unit = { dest ->
        afrinaNavController.navigate(dest.route) {
            popUpTo(afrinaNavController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun fcLabelFor(dest: FaceCardDestination): String = when (dest) {
        FaceCardDestination.Dashboard -> if (isFa) "خانه" else "Home"
        FaceCardDestination.Directory -> if (isFa) "دایرکتوری" else "Directory"
        FaceCardDestination.Visitor -> if (isFa) "ویزیتور" else "Visitor"
        FaceCardDestination.Operations -> if (isFa) "عملیات" else "Salon"
        FaceCardDestination.Settings -> if (isFa) "تنظیمات" else "Settings"
    }

    fun afrinaLabelFor(dest: AfrinaDestination): String = when (dest) {
        AfrinaDestination.Dashboard -> strings.navDashboard
        AfrinaDestination.Projects -> strings.navProjects
        AfrinaDestination.Agents -> strings.navAgents
        AfrinaDestination.Pipelines -> strings.navPipelines
        AfrinaDestination.Settings -> strings.navSettings
    }

    val bgPrimary = MaterialTheme.colorScheme.background
    val goldGlow = MaterialTheme.colorScheme.primary
    val champagneGlow = MaterialTheme.colorScheme.secondary

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPrimary)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            goldGlow.copy(alpha = 0.14f),
                            champagneGlow.copy(alpha = 0.04f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.06f),
                        radius = size.maxDimension * 0.55f,
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.85f, size.height * 0.06f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            goldGlow.copy(alpha = 0.09f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.12f, size.height * 0.88f),
                        radius = size.maxDimension * 0.48f,
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(size.width * 0.12f, size.height * 0.88f),
                )
            }
    ) {
        val useRail = maxWidth >= 600.dp
        val goldHairlineBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                goldGlow.copy(alpha = 0.65f),
                champagneGlow,
                goldGlow.copy(alpha = 0.65f),
                Color.Transparent,
            )
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = bgPrimary.copy(alpha = 0.94f),
                            titleContentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                        navigationIcon = {
                            if (inAfrinaStudio) {
                                IconButton(
                                    onClick = { inAfrinaStudio = false },
                                    modifier = Modifier.testTag("back_to_facecard_btn"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = if (isFa) "بازگشت به FaceCard" else "Back to FaceCard",
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (inAfrinaStudio) {
                                    AfrinaGoldCrest(size = 34.dp)
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_facecard_brand),
                                        contentDescription = "FaceCard FC Logo",
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f),
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .testTag("header_facecard_logo"),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (inAfrinaStudio) strings.appTitle else "FaceCard",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (inAfrinaStudio) {
                                            strings.appSubtitle
                                        } else if (isFa) {
                                            "FB New Meta • تواناسیتی (ABLE CITY) • آفرینا"
                                        } else {
                                            "FB New Meta • ABLE CITY • AFRINA"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showNotifications = true },
                                modifier = Modifier.testTag("notifications_button"),
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (dashboardState.unreadNotificationsCount > 0) {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            ) {
                                                Text(dashboardState.unreadNotificationsCount.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Notifications,
                                        contentDescription = strings.notificationsTitle,
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(goldHairlineBrush),
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(goldHairlineBrush),
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            tonalElevation = 0.dp,
                        ) {
                            val navItemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.secondary,
                                selectedTextColor = MaterialTheme.colorScheme.secondary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (inAfrinaStudio) {
                                AfrinaDestination.entries.forEach { dest ->
                                    val selected = afrinaCurrentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateAfrina(dest) },
                                        colors = navItemColors,
                                        icon = { Icon(dest.icon, contentDescription = afrinaLabelFor(dest)) },
                                        label = {
                                            Text(
                                                text = afrinaLabelFor(dest),
                                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${dest.route}"),
                                    )
                                }
                            } else {
                                FaceCardDestination.entries.forEach { dest ->
                                    val selected = fcCurrentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateFaceCard(dest) },
                                        colors = navItemColors,
                                        icon = { Icon(dest.icon, contentDescription = fcLabelFor(dest)) },
                                        label = {
                                            Text(
                                                text = fcLabelFor(dest),
                                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${dest.route}"),
                                    )
                                }
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        val railColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (inAfrinaStudio) {
                            AfrinaDestination.entries.forEach { dest ->
                                val selected = afrinaCurrentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateAfrina(dest) },
                                    colors = railColors,
                                    icon = { Icon(dest.icon, contentDescription = afrinaLabelFor(dest)) },
                                    label = { Text(afrinaLabelFor(dest)) },
                                    modifier = Modifier.testTag("rail_${dest.route}"),
                                )
                            }
                        } else {
                            FaceCardDestination.entries.forEach { dest ->
                                val selected = fcCurrentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateFaceCard(dest) },
                                    colors = railColors,
                                    icon = { Icon(dest.icon, contentDescription = fcLabelFor(dest)) },
                                    label = { Text(fcLabelFor(dest)) },
                                    modifier = Modifier.testTag("rail_${dest.route}"),
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (inAfrinaStudio) {
                        NavHost(
                            navController = afrinaNavController,
                            startDestination = AfrinaDestination.Dashboard.route,
                        ) {
                            composable(AfrinaDestination.Dashboard.route) {
                                DashboardScreen(
                                    uiState = dashboardState,
                                    onToggleTask = dashboardViewModel::toggleTaskCompletion,
                                    onNavigateProjects = { navigateAfrina(AfrinaDestination.Projects) },
                                    onNavigateAgents = { navigateAfrina(AfrinaDestination.Agents) },
                                    onNavigatePipelines = { navigateAfrina(AfrinaDestination.Pipelines) },
                                )
                            }
                            composable(AfrinaDestination.Projects.route) {
                                ProjectsScreen(
                                    uiState = projectsState,
                                    onSearchChange = projectsViewModel::onSearchQueryChanged,
                                    onCreateProject = projectsViewModel::createProject,
                                    onCreateTask = projectsViewModel::createTask,
                                    onToggleTask = projectsViewModel::toggleTask,
                                )
                            }
                            composable(AfrinaDestination.Agents.route) {
                                AgentsScreen(
                                    uiState = agentsState,
                                    onResolveApproval = agentsViewModel::resolveApproval,
                                    onSimulateAgent = agentsViewModel::triggerSimulatedRun,
                                    onSelectPersona = agentsViewModel::selectPersona,
                                    onSelectComplexity = agentsViewModel::selectComplexity,
                                    onSelectClassification = agentsViewModel::selectClassification,
                                    onToggleVideoModality = agentsViewModel::toggleVideoModality,
                                    onToggleLocalOpenWeight = agentsViewModel::toggleLocalOpenWeight,
                                    onRunRouterTask = agentsViewModel::runSimulatedRouterTask,
                                    onExhaustPrimaryQuota = agentsViewModel::simulateExhaustPrimaryQuota,
                                    onResetQuotas = agentsViewModel::resetSimulatedQuotas,
                                    onApprovePaidInference = agentsViewModel::approvePaidInference,
                                    onRejectPaidInference = agentsViewModel::rejectPaidInference,
                                    onExecuteApprovedPaidTask = agentsViewModel::executeApprovedPaidTask,
                                    onToggleAffectiveFreeze = agentsViewModel::toggleAffectiveFreeze,
                                    onResetAffectiveState = agentsViewModel::resetAffectiveState,
                                )
                            }
                            composable(AfrinaDestination.Pipelines.route) {
                                PipelinesScreen(
                                    uiState = pipelinesState,
                                    onSimulateBuild = pipelinesViewModel::simulateBuild,
                                    onSimulateDeploy = pipelinesViewModel::simulateDryRunDeploy,
                                )
                            }
                            composable(AfrinaDestination.Settings.route) {
                                SettingsScreen(
                                    uiState = settingsState,
                                    onLanguageSelected = settingsViewModel::setLanguage,
                                    onThemeSelected = settingsViewModel::setTheme,
                                    onSaveCredential = settingsViewModel::saveCredential,
                                    onClearCredential = settingsViewModel::clearCredential,
                                )
                            }
                        }
                    } else {
                        NavHost(
                            navController = fcNavController,
                            startDestination = FaceCardDestination.Dashboard.route,
                        ) {
                            composable(FaceCardDestination.Dashboard.route) {
                                FaceCardDashboardScreen(
                                    uiState = faceCardState,
                                    onSelectCategory = faceCardViewModel::selectCategory,
                                    onOpenDirectory = { navigateFaceCard(FaceCardDestination.Directory) },
                                    onOpenVisitorWorkspace = { navigateFaceCard(FaceCardDestination.Visitor) },
                                    onOpenOperations = { navigateFaceCard(FaceCardDestination.Operations) },
                                )
                            }
                            composable(FaceCardDestination.Directory.route) {
                                DirectoryScreen(
                                    uiState = faceCardState,
                                    onSearchQueryChange = faceCardViewModel::onSearchQueryChanged,
                                    onNeighborhoodQueryChange = faceCardViewModel::onNeighborhoodQueryChanged,
                                    onFilterCategoryChange = faceCardViewModel::onFilterCategoryChanged,
                                    onSelectBusiness = { biz -> faceCardViewModel.selectBusiness(biz.id) },
                                    onCreateBusiness = faceCardViewModel::createBusiness,
                                    onImportCsv = faceCardViewModel::importCsv,
                                    onImportJson = faceCardViewModel::importJson,
                                    onExportCsv = faceCardViewModel::exportCsv,
                                    onExportJson = faceCardViewModel::exportJson,
                                    onClearExport = faceCardViewModel::clearExportedDirectory,
                                    onOpenVisitorForSelected = { navigateFaceCard(FaceCardDestination.Visitor) },
                                )
                            }
                            composable(FaceCardDestination.Visitor.route) {
                                VisitorWorkspaceScreen(
                                    uiState = faceCardState,
                                    onSelectBusiness = { biz -> faceCardViewModel.selectBusiness(biz.id) },
                                    onOpenDirectory = { navigateFaceCard(FaceCardDestination.Directory) },
                                    onUpdateBusiness = faceCardViewModel::updateBusinessProfile,
                                    createCameraCaptureTarget = faceCardViewModel::createCameraCaptureTarget,
                                    onSaveCapturedPhoto = faceCardViewModel::saveCapturedPhotoFile,
                                    onSavePickedPhoto = faceCardViewModel::savePickedPhotoUri,
                                    onDeletePhoto = faceCardViewModel::deletePhoto,
                                    onSetPhotoRole = faceCardViewModel::setBusinessPhotoRole,
                                    onRecordVisit = faceCardViewModel::recordVisit,
                                )
                            }
                            composable(FaceCardDestination.Operations.route) {
                                SalonOperationsScreen(
                                    uiState = faceCardState,
                                    onOpenDirectory = { navigateFaceCard(FaceCardDestination.Directory) },
                                    onAddCustomer = faceCardViewModel::addCustomer,
                                    onAddService = faceCardViewModel::addService,
                                    onAddStaff = faceCardViewModel::addStaff,
                                    onScheduleAppointment = faceCardViewModel::scheduleAppointment,
                                    onCompleteAppointment = faceCardViewModel::completeAppointment,
                                    onCancelAppointment = faceCardViewModel::cancelAppointment,
                                    onMarkSettlementPaid = faceCardViewModel::markSettlementPaid,
                                    onAddCrmInteraction = faceCardViewModel::addCrmInteraction,
                                    onSubmitOwnership = faceCardViewModel::submitOwnershipRequest,
                                    onResolveOwnership = faceCardViewModel::resolveOwnershipRequest,
                                    onSelectPlan = faceCardViewModel::updateSubscriptionPlan,
                                    onUpdateBranding = faceCardViewModel::updateBusinessProfile,
                                )
                            }
                            composable(FaceCardDestination.Settings.route) {
                                FaceCardEcosystemSettingsScreen(
                                    settingsState = settingsState,
                                    credentialInventory = faceCardState.credentialInventory,
                                    onLanguageSelected = settingsViewModel::setLanguage,
                                    onThemeSelected = settingsViewModel::setTheme,
                                    onSaveCredential = settingsViewModel::saveCredential,
                                    onClearCredential = settingsViewModel::clearCredential,
                                    onOpenAfrinaStudio = { inAfrinaStudio = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNotifications) {
        NotificationsSheet(
            notifications = dashboardState.notifications,
            isFa = isFa,
            onMarkAllRead = dashboardViewModel::markNotificationsRead,
            onDismiss = { showNotifications = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsSheet(
    notifications: List<CloudNotification>,
    isFa: Boolean,
    onMarkAllRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAfrinaStrings.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.notificationsTitle,
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onMarkAllRead) {
                    Text(strings.markAllRead)
                }
            }
            if (notifications.isEmpty()) {
                Text(
                    text = strings.noNotifications,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(notifications, key = { it.id }) { item ->
                        val sevColor = when (item.severity) {
                            NotificationSeverity.SUCCESS -> AfrinaPalette.SageHealthy
                            NotificationSeverity.WARNING -> AfrinaPalette.OchreWarning
                            NotificationSeverity.CRITICAL -> AfrinaPalette.RustAlert
                            NotificationSeverity.INFO -> AfrinaPalette.TerracottaCopper
                        }
                        AfrinaSurfaceCard(highlightColor = sevColor) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isFa) item.titleFa else item.titleEn,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(label = item.timestampLabel, color = sevColor, mono = true)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (isFa) item.bodyFa else item.bodyEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
