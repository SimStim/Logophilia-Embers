package eu.logophilia.embers.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.logophilia.embers.EmbersApplication
import eu.logophilia.embers.R
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.net.ConnectivityManagerGate
import eu.logophilia.embers.data.net.NetworkStatus
import eu.logophilia.embers.data.settings.DefaultView
import eu.logophilia.embers.data.settings.SettingsStore
import eu.logophilia.embers.data.settings.ThemeMode
import eu.logophilia.embers.data.sync.SyncEngine
import eu.logophilia.embers.data.sync.nextSyncAt
import eu.logophilia.embers.ui.day.DayScreen
import eu.logophilia.embers.ui.day.DayViewModel
import eu.logophilia.embers.ui.ever.EverScreen
import eu.logophilia.embers.ui.ever.EverViewModel
import eu.logophilia.embers.ui.home.HomeScreen
import eu.logophilia.embers.ui.home.HomeViewModel
import eu.logophilia.embers.ui.login.LoginCheck
import eu.logophilia.embers.ui.login.LoginScreen
import eu.logophilia.embers.ui.log.LogScreen
import eu.logophilia.embers.ui.log.LogViewModel
import eu.logophilia.embers.ui.settings.SettingsScreen
import eu.logophilia.embers.ui.sync.SyncExitDialog
import eu.logophilia.embers.ui.sync.SyncIndicatorState
import eu.logophilia.embers.ui.sync.SyncScreen
import eu.logophilia.embers.ui.sync.SyncScreenViewModel
import eu.logophilia.embers.ui.sync.SyncViewModel
import eu.logophilia.embers.ui.sync.cooldownActive
import eu.logophilia.embers.ui.sync.syncIndicatorState
import eu.logophilia.embers.ui.theme.LocalEmbersTheme
import kotlinx.coroutines.withTimeoutOrNull

private const val RESET_HOLD_MS = 5_000L

private enum class EmbersSection(val labelRes: Int, val iconRes: Int) {
    Day(R.string.tab_day, R.drawable.ic_tab_day),
    Month(R.string.tab_month, R.drawable.ic_tab_month),
    Ever(R.string.tab_ever, R.drawable.ic_tab_ever),
    Logs(R.string.tab_logs, R.drawable.ic_tab_logs),
    Sync(R.string.tab_sync, R.drawable.ic_tab_sync),
    Settings(R.string.settings_title, R.drawable.ic_settings),
}

private fun DefaultView.section(): EmbersSection = when (this) {
    DefaultView.DAY -> EmbersSection.Day
    DefaultView.MONTH_DETAIL, DefaultView.MONTH_VISUAL -> EmbersSection.Month
    DefaultView.EVER_DETAIL, DefaultView.EVER_VISUAL -> EmbersSection.Ever
    DefaultView.LOGS -> EmbersSection.Logs
}

@Composable
fun EmbersApp(
    repository: EmbersRepository,
    cookieStore: CookieStore,
    syncEngine: SyncEngine,
    networkGate: ConnectivityManagerGate,
    database: EmbersDatabase,
    settingsStore: SettingsStore,
) {
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val darkTheme = LocalEmbersTheme.current.isDarkBackground
    val context = LocalContext.current

    var showLogin by rememberSaveable { mutableStateOf(false) }
    var autoRefreshLogin by rememberSaveable { mutableStateOf(false) }
    var hiddenRefresh by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showExitSyncDialog by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var resetInProgress by rememberSaveable { mutableStateOf(false) }
    var resetFailed by rememberSaveable { mutableStateOf(false) }
    var showDemoDialog by rememberSaveable { mutableStateOf(false) }
    var demoInProgress by rememberSaveable { mutableStateOf(false) }
    var demoFailed by rememberSaveable { mutableStateOf(false) }
    var section by rememberSaveable {
        mutableStateOf(settings.defaultView.section())
    }
    // The Log legend popover is hoisted here so a press on any app chrome (top
    // bar, bottom bar) dismisses it while still reaching the control tapped.
    var logLegendOpen by remember { mutableStateOf(false) }
    var logLegendAnchorBounds by remember { mutableStateOf<IntRect?>(null) }
    val appCoordinates = remember { AppWindowCoordinates() }
    LaunchedEffect(section) {
        if (section != EmbersSection.Logs) logLegendOpen = false
    }
    // Hoisted out of HomeScreen so switching tabs does not reset the view.
    var homeVisual by rememberSaveable {
        mutableStateOf(settings.monthVisual)
    }
    var homeProjected by rememberSaveable { mutableStateOf(false) }
    var everVisual by rememberSaveable {
        mutableStateOf(settings.everVisual)
    }

    val logViewModel: LogViewModel = viewModel(
        factory = LogViewModel.factory(repository),
    )
    val logState by logViewModel.state.collectAsStateWithLifecycle()

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.factory(repository),
    )
    val homeState by homeViewModel.state.collectAsStateWithLifecycle()

    val dayViewModel: DayViewModel = viewModel(
        factory = DayViewModel.factory(repository),
    )
    val dayState by dayViewModel.state.collectAsStateWithLifecycle()

    val everViewModel: EverViewModel = viewModel(
        factory = EverViewModel.factory(repository),
    )
    val everState by everViewModel.state.collectAsStateWithLifecycle()

    // Reload the date-windowed views once on resume so the system date selects
    // the current day/month even when the app is opened on a later calendar day
    // before syncing. Ever and Log have no relative date window.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        homeViewModel.refresh()
        dayViewModel.refresh()
    }

    val syncViewModel: SyncViewModel = viewModel(
        factory = SyncViewModel.factory(syncEngine, cookieStore, networkGate, database, repository),
    )

    // Opt-in automatic sync when the app starts or returns to the foreground.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        syncViewModel.autoSyncIfAllowed(settingsStore.settings.value.autoSyncOnStart)
    }
    val connected by syncViewModel.connected.collectAsStateWithLifecycle()
    val progress by syncViewModel.progress.collectAsStateWithLifecycle()
    val message by syncViewModel.message.collectAsStateWithLifecycle()
    val syncState by syncViewModel.syncState.collectAsStateWithLifecycle()
    val networkStatus by syncViewModel.networkStatus.collectAsStateWithLifecycle()

    val syncScreenViewModel: SyncScreenViewModel = viewModel(
        factory = SyncScreenViewModel.factory(repository, cookieStore, settingsStore),
    )
    val syncScreenState by syncScreenViewModel.state.collectAsStateWithLifecycle()

    val syncing by syncViewModel.syncing.collectAsStateWithLifecycle()
    val needsReconnect by syncViewModel.needsReconnect.collectAsStateWithLifecycle()
    val autoRefreshRequested by syncViewModel.autoRefreshRequested
        .collectAsStateWithLifecycle()
    val nextSync = nextSyncAt(syncState)
    val coolingDown = cooldownActive(nextSync)
    val syncIndicator = syncIndicatorState(
        connected = connected,
        needsReconnect = needsReconnect,
        syncing = syncing,
        hasProgress = progress != null,
        coolingDown = coolingDown,
        unmetered = networkStatus == NetworkStatus.UNMETERED,
    )

    val validateSession: suspend (Map<String, String>) -> LoginCheck = { headers ->
        when (val error = syncViewModel.saveSession(headers)) {
            null -> LoginCheck.Valid
            KdpException.SessionExpired, KdpException.ClaimRequired,
            KdpException.NotConnected ->
                LoginCheck.Expired
            KdpException.NotAuthorized -> LoginCheck.Refused
            else -> LoginCheck.Unavailable
        }
    }

    LaunchedEffect(autoRefreshRequested) {
        if (autoRefreshRequested) {
            syncViewModel.consumeAutoRefreshRequest()
            hiddenRefresh = true
        }
    }

    if (showLogin) {
        LoginScreen(
            onValidate = validateSession,
            onCaptured = {
                // The capture was already validated. Nothing syncs on its own:
                // the first run starts when the user asks for it. An automatic
                // refresh resumes the manual sync that hit the claim hop.
                showLogin = false
                if (autoRefreshLogin) {
                    autoRefreshLogin = false
                    syncViewModel.resumeAfterAutoRefresh()
                }
            },
            onClose = {
                showLogin = false
                if (autoRefreshLogin) {
                    autoRefreshLogin = false
                    syncViewModel.cancelAutoRefresh()
                }
            },
        )
    } else {
        // While a sync is running, the system back gesture opens an explanation
        // instead of finishing the activity. Once the dialog is visible its own
        // back/scrim handling closes the dialog first.
        BackHandler(enabled = syncing && !showExitSyncDialog) {
            showExitSyncDialog = true
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { appCoordinates.value = it }
                // Observe every press before children handle it, but never
                // consume: tapping any app chrome or content outside the
                // legend line closes its popover and still performs the tap's
                // own action. Taps on the popover itself are handled by the
                // popup's own surface.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type != PointerEventType.Press) continue
                            if (!logLegendOpen) continue
                            val position = event.changes.firstOrNull()?.position ?: continue
                            val windowPosition =
                                appCoordinates.value?.localToWindow(position) ?: continue
                            val bounds = logLegendAnchorBounds
                            val onAnchor = bounds != null &&
                                windowPosition.x >= bounds.left &&
                                windowPosition.x <= bounds.right &&
                                windowPosition.y >= bounds.top &&
                                windowPosition.y <= bounds.bottom
                            if (!onAnchor) logLegendOpen = false
                        }
                    }
                },
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    EmbersTopBar(
                        darkTheme = darkTheme,
                        syncIndicator = syncIndicator,
                        onSync = {
                            // The control replaces the bottom-bar Sync destination:
                            // every tap only opens the Sync page. Starting a run is
                            // the explicit Sync now button on that page.
                            section = EmbersSection.Sync
                        },
                        onToggleTheme = {
                            settingsStore.setTheme(
                                if (darkTheme) ThemeMode.LIGHT else ThemeMode.DARK,
                            )
                        },
                        onOpenAbout = { showAbout = true },
                        onOpenSettings = { section = EmbersSection.Settings },
                        onResetRequest = {
                            if (!resetInProgress) {
                                resetFailed = false
                                showResetDialog = true
                            }
                        },
                    )
                },
                bottomBar = {
                    EmbersNavigationBar(
                        selected = section,
                        onSelect = { section = it },
                    )
                },
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    when (section) {
                        EmbersSection.Day -> DayScreen(state = dayState)

                        EmbersSection.Ever -> EverScreen(
                            state = everState,
                            visualSelected = everVisual,
                            onVisualSelectedChange = { everVisual = it },
                            order = settings.everOrder,
                            onOrderChange = settingsStore::setEverOrder,
                        )

                        EmbersSection.Month -> HomeScreen(
                            state = homeState,
                            connected = connected,
                            visualSelected = homeVisual,
                            onVisualSelectedChange = { homeVisual = it },
                            projectedSelected = homeProjected,
                            onProjectedSelectedChange = { homeProjected = it },
                            visualOrder = settings.visualOrder,
                            onVisualOrderChange = settingsStore::setVisualOrder,
                        )

                        EmbersSection.Logs -> LogScreen(
                            state = logState,
                            connected = connected,
                            legendOpen = logLegendOpen,
                            onLegendOpenChange = { logLegendOpen = it },
                            onLegendBounds = { logLegendAnchorBounds = it },
                            onOpenSync = { section = EmbersSection.Sync },
                            onSelectMonth = logViewModel::selectMonth,
                            onLoadOlder = logViewModel::loadOlder,
                        )

                        EmbersSection.Sync -> SyncScreen(
                            state = syncScreenState,
                            progress = progress,
                            syncing = syncing,
                            message = message,
                            networkStatus = networkStatus,
                            lastSyncAt = syncState?.lastSyncAt,
                            nextSyncAt = nextSync,
                            sessionExpired = needsReconnect,
                            onConnect = { showLogin = true },
                            onSync = syncViewModel::sync,
                            onSignOut = syncViewModel::signOut,
                            onInvalidateData = syncScreenViewModel::invalidateUnconsolidatedData,
                            onLoadDemo = {
                                if (!demoInProgress) {
                                    demoFailed = false
                                    showDemoDialog = true
                                }
                            },
                        )

                        EmbersSection.Settings -> SettingsScreen(
                            settings = settings,
                            onThemeChange = settingsStore::setTheme,
                            onDefaultViewChange = settingsStore::setDefaultView,
                            onAutoSyncChange = settingsStore::setAutoSyncOnStart,
                        )
                    }
                }
            }
            if (hiddenRefresh) {
                LoginScreen(
                    hidden = true,
                    onValidate = validateSession,
                    onCaptured = {
                        hiddenRefresh = false
                        syncViewModel.resumeAfterAutoRefresh()
                    },
                    onNeedsUserInput = {
                        hiddenRefresh = false
                        autoRefreshLogin = true
                        showLogin = true
                    },
                    onClose = {
                        hiddenRefresh = false
                        syncViewModel.cancelAutoRefresh()
                    },
                )
            }
        }

        if (showAbout) {
            AboutDialog(onDismiss = { showAbout = false })
        }
        if (showResetDialog) {
            ResetDialog(
                inProgress = resetInProgress,
                failed = resetFailed,
                onDismiss = {
                    if (!resetInProgress) {
                        showResetDialog = false
                        resetFailed = false
                    }
                },
                onConfirm = {
                    resetInProgress = true
                    resetFailed = false
                    (context.applicationContext as EmbersApplication).requestFactoryReset(
                        waitForIdle = { syncViewModel.awaitIdleForReset() },
                        onFailure = {
                            resetInProgress = false
                            resetFailed = true
                        },
                    )
                },
            )
        }
        if (showDemoDialog) {
            DemoLoadDialog(
                inProgress = demoInProgress,
                failed = demoFailed,
                onDismiss = {
                    if (!demoInProgress) {
                        showDemoDialog = false
                        demoFailed = false
                    }
                },
                onConfirm = {
                    demoInProgress = true
                    demoFailed = false
                    (context.applicationContext as EmbersApplication).requestDemoLoad(
                        waitForIdle = { syncViewModel.awaitIdleForReset() },
                        onFailure = {
                            demoInProgress = false
                            demoFailed = true
                        },
                    )
                },
            )
        }
        if (showExitSyncDialog) {
            SyncExitDialog(
                syncing = syncing,
                onDismiss = { showExitSyncDialog = false },
                onExit = {
                    showExitSyncDialog = false
                    context.findActivity()?.finish()
                },
            )
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Plain holder so the root's layout coordinates never trigger recomposition. */
private class AppWindowCoordinates {
    var value: LayoutCoordinates? = null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmbersTopBar(
    darkTheme: Boolean,
    syncIndicator: SyncIndicatorState,
    onSync: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSettings: () -> Unit,
    onResetRequest: () -> Unit,
) {
    val tagline = stringResource(R.string.app_tagline)
    val aboutLabel = stringResource(R.string.settings_about)
    TopAppBar(
        title = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .semantics {
                        role = Role.Button
                        onClick(label = aboutLabel) {
                            onOpenAbout()
                            true
                        }
                    }
                    .pointerInput(onOpenAbout, onResetRequest) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            var released = false
                            var cancelled = false
                            val finished = withTimeoutOrNull(RESET_HOLD_MS) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        cancelled = true
                                        break
                                    }
                                    val moved = (change.position - down.position)
                                        .getDistance() > viewConfiguration.touchSlop
                                    if (moved) {
                                        cancelled = true
                                        break
                                    }
                                    if (!change.pressed) {
                                        released = true
                                        change.consume()
                                        break
                                    }
                                }
                            }
                            if (finished == null) {
                                // Held for five seconds: open the modal while
                                // the finger is still down, then drain the
                                // remaining pointer events so releasing does not
                                // open About or fall through to the dialog.
                                onResetRequest()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                }
                            } else if (released && !cancelled) {
                                onOpenAbout()
                            }
                        }
                    }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo_ink),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.app_name_short),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    // A blank tagline means "no subtitle"; do not reserve a line.
                    if (tagline.isNotBlank()) {
                        Text(
                            text = tagline,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        actions = {
            // The sun/moon shows the theme tapping will switch to: moon in
            // light mode, sun in dark mode. System remains a Settings-only choice.
            IconButton(onClick = onToggleTheme) {
                Icon(
                    painter = painterResource(
                        if (darkTheme) {
                            R.drawable.ic_light_mode
                        } else {
                            R.drawable.ic_dark_mode
                        },
                    ),
                    contentDescription = stringResource(
                        if (darkTheme) {
                            R.string.settings_theme_switch_to_light
                        } else {
                            R.string.settings_theme_switch_to_dark
                        },
                    ),
                )
            }
            SyncIndicator(state = syncIndicator, onClick = onSync)
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings_title),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

/**
 * The top-bar sync control, in place of the bottom-bar Sync destination. Every
 * tap only opens the Sync page; starting a run is the Sync now button there.
 * Active ink still shows that a run could be started from that page.
 */
@Composable
private fun SyncIndicator(
    state: SyncIndicatorState,
    onClick: () -> Unit,
) {
    val active = state != SyncIndicatorState.UNAVAILABLE
    val tint = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    val description = stringResource(
        when (state) {
            SyncIndicatorState.AVAILABLE, SyncIndicatorState.UNAVAILABLE ->
                R.string.empty_action_sync

            SyncIndicatorState.SYNCING -> R.string.sync_spinner_running
        },
    )
    val angle = if (state == SyncIndicatorState.SYNCING) {
        val transition = rememberInfiniteTransition(label = "sync-spinner")
        val value by transition.animateFloat(
            initialValue = 0f,
            // Negative so the icon turns with its arrows (anti-clockwise).
            targetValue = -360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
            ),
            label = "sync-spinner-angle",
        )
        value
    } else {
        0f
    }

    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_sync),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.rotate(angle),
        )
    }
}

@Composable
private fun EmbersNavigationBar(
    selected: EmbersSection,
    onSelect: (EmbersSection) -> Unit,
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        EmbersSection.entries
            // Enum order is the bar order: Day, Month, Ever, Log. Settings
            // lives behind the gear, and Sync behind the top-bar control, so
            // neither needs a bottom-bar destination.
            .filter { it != EmbersSection.Settings && it != EmbersSection.Sync }
            .forEach { section ->
                NavigationBarItem(
                    selected = selected == section,
                    onClick = { onSelect(section) },
                    icon = {
                        Icon(
                            painter = painterResource(section.iconRes),
                            contentDescription = stringResource(section.labelRes),
                        )
                    },
                    label = { Text(stringResource(section.labelRes)) },
                    // Keep the selected label on the same ink as its icon. In
                    // dark mode that is Rich Gold, not the default onSurface.
                    colors = NavigationBarItemDefaults.colors(
                        selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                )
            }
    }
}
