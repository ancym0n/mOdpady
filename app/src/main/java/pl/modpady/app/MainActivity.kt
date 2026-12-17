package pl.modpady.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import pl.modpady.app.ui.components.LaunchSplashOverlay
import pl.modpady.app.ui.screens.home.HomeScreen
import pl.modpady.app.ui.screens.onboarding.OnboardingScreen
import pl.modpady.app.ui.screens.settings.SettingsScreen
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.MOdpadyTheme
import pl.modpady.app.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        configureOptimalDisplayRefreshRate()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        setContent {
            MOdpadyTheme {
                MOdpadyRoot()
            }
        }
    }

    /** Prefers the highest native refresh rate supported by the active display for smooth scrolling. */
    private fun configureOptimalDisplayRefreshRate() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return

            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }

            if (bestMode != null && bestMode.refreshRate > 61f) {
                val params = window.attributes
                if (params.preferredDisplayModeId != bestMode.modeId) {
                    params.preferredDisplayModeId = bestMode.modeId
                    window.attributes = params
                }
            }
        }
    }
}

@Composable
private fun MOdpadyRoot(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onboardingSync by viewModel.lastOnboardingSync.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    var splashDismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short,
            )
        }
    }

    val baseDensity = LocalDensity.current
    val textScaleFactor = when (state.preferences.textScaleMode) {
        "large" -> 1.15f
        "extra_large" -> 1.30f
        else -> 1.0f
    }
    val scaledDensity = remember(baseDensity, textScaleFactor) {
        Density(
            density = baseDensity.density,
            fontScale = (baseDensity.fontScale * textScaleFactor).coerceAtMost(1.85f),
        )
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        Box(modifier = Modifier.fillMaxSize()) {
        if (state.isLoaded) {
            val startDest = if (state.preferences.onboardingCompleted) "home" else "onboarding"
            NavHost(
                navController = navController,
                startDestination = startDest,
                enterTransition = {
                    slideInHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { it / 5 } +
                        fadeIn(AppMotion.gentleFade(reduceMotion))
                },
                exitTransition = { fadeOut(AppMotion.gentleFade(reduceMotion, 140)) },
                popEnterTransition = { fadeIn(AppMotion.gentleFade(reduceMotion)) },
                popExitTransition = {
                    slideOutHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { it / 5 } +
                        fadeOut(AppMotion.gentleFade(reduceMotion, 140))
                },
            ) {
                composable("onboarding") {
                    OnboardingScreen(
                        state = state,
                        onboardingSyncSummary = onboardingSync,
                        onSearchCities = viewModel::searchSupportedCities,
                        onRetryLoadCities = viewModel::preloadCityCatalog,
                        onPrepareCity = viewModel::prepareCity,
                        onSearchAddressesInCity = viewModel::searchAddressesInCity,
                        onInferCityForLocation = viewModel::inferCityForLocation,
                        onResolveSuggestion = viewModel::resolveAddressSuggestion,
                        onResolveTypedAddressInCity = viewModel::resolveTypedAddressInCity,
                        onResolveTypedAddress = viewModel::resolveTypedAddress,
                        onAddLocation = viewModel::addLocation,
                        onUpdateLocation = viewModel::updateLocation,
                        onDeleteLocation = viewModel::deleteLocation,
                        onToggleEveningReminder = { enabled ->
                            viewModel.updatePreferences { it.copy(eveningReminderEnabled = enabled) }
                        },
                        onToggleSyncNotifications = { enabled ->
                            viewModel.updatePreferences { it.copy(syncNotificationsEnabled = enabled) }
                        },
                        onRefreshDeviceCalendars = viewModel::refreshDeviceCalendars,
                        onConfirmCalendarSelection = viewModel::confirmOnboardingCalendarSelection,
                        onRunInitialSync = { viewModel.syncNow(trigger = "onboarding", showSystemNotifications = false) },
                        onComplete = {
                            viewModel.completeOnboarding()
                            navController.navigate("home") {
                                popUpTo("onboarding") { inclusive = true }
                            }
                        },
                    )
                }

                composable("home") {
                    HomeScreen(
                        state = state,
                        onSelectLocation = viewModel::selectLocationFilter,
                        onSyncNow = { viewModel.syncNow(trigger = "manual", showSystemNotifications = true) },
                        onDismissBanner = viewModel::dismissBannerChanges,
                        onDismissCalendarPrompt = viewModel::dismissCalendarPrompt,
                        onDownloadUpdate = viewModel::downloadAvailableUpdate,
                        onDismissUpdate = viewModel::dismissUpdateBanner,
                        onSearchCities = viewModel::searchSupportedCities,
                        onRetryLoadCities = viewModel::preloadCityCatalog,
                        onPrepareCity = viewModel::prepareCity,
                        onSearchAddressesInCity = viewModel::searchAddressesInCity,
                        onInferCityForLocation = viewModel::inferCityForLocation,
                        onResolveSuggestion = viewModel::resolveAddressSuggestion,
                        onResolveTypedAddressInCity = viewModel::resolveTypedAddressInCity,
                        onResolveTypedAddress = viewModel::resolveTypedAddress,
                        onAddLocation = viewModel::addLocation,
                        onUpdateLocation = viewModel::updateLocation,
                        onGeneratePdf = viewModel::generateSchedulePdf,
                        onNotify = viewModel::showMessage,
                        onOpenSettings = {
                            viewModel.refreshDeviceCalendars()
                            navController.navigate("settings")
                        },
                    )
                }

                composable("settings") {
                    val strings = LocalAppStrings.current
                    SettingsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSearchCities = viewModel::searchSupportedCities,
                        onRetryLoadCities = viewModel::preloadCityCatalog,
                        onPrepareCity = viewModel::prepareCity,
                        onSearchAddressesInCity = viewModel::searchAddressesInCity,
                        onInferCityForLocation = viewModel::inferCityForLocation,
                        onResolveSuggestion = viewModel::resolveAddressSuggestion,
                        onResolveTypedAddressInCity = viewModel::resolveTypedAddressInCity,
                        onResolveTypedAddress = viewModel::resolveTypedAddress,
                        onAddLocation = viewModel::addLocation,
                        onUpdateLocation = viewModel::updateLocation,
                        onDeleteLocation = viewModel::deleteLocation,
                        onUpdatePrefs = viewModel::updatePreferences,
                        onRefreshDeviceCalendars = viewModel::refreshDeviceCalendars,
                        onSelectCalendarManually = viewModel::selectCalendarManually,
                        onDisconnectCalendar = viewModel::disconnectCalendar,
                        onForceCalendarResync = viewModel::forceCalendarResync,
                        onPurgeAllCalendarEvents = viewModel::purgeAllAppCalendarEvents,
                        onGeneratePdf = viewModel::generateSchedulePdf,
                        onNotify = viewModel::showMessage,
                        onExportIcs = {
                            viewModel.buildIcsShareIntent()?.let { intent ->
                                context.startActivity(
                                    Intent.createChooser(intent, strings.settings.icsShareChooserTitle)
                                )
                            }
                        },
                        onSyncNow = { viewModel.syncNow(trigger = "manual", showSystemNotifications = true) },
                        onSendTestNotification = viewModel::sendTestNotification,
                        onCheckForUpdate = { viewModel.checkForAppUpdate(silent = false) },
                        onDownloadUpdate = viewModel::downloadAvailableUpdate,
                        onExportBackup = viewModel::exportBackupToDownloads,
                        onExportBackupToUri = viewModel::exportBackupToUri,
                        onImportBackupFromUri = viewModel::importBackupFromUri,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) { data ->
            FloatingIosSnackbarPill(data = data)
        }

        if (!splashDismissed) {
            LaunchSplashOverlay(
                isAppReady = state.isLoaded,
                onFinished = { splashDismissed = true },
            )
        }
        }
    }
}

/** Floating iOS-style graphite pill snackbar with smooth bottom spring entry and swipe-to-dismiss. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloatingIosSnackbarPill(data: SnackbarData) {
    val reduceMotion = LocalReduceMotion.current
    var visible by remember(data) { mutableStateOf(false) }
    LaunchedEffect(data) { visible = true }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled) {
                data.dismiss()
                true
            } else {
                false
            }
        },
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(AppMotion.smoothIntOffset(reduceMotion)) { it } +
            fadeIn(AppMotion.gentleFade(reduceMotion)),
        exit = slideOutVertically(AppMotion.smoothIntOffset(reduceMotion)) { it } +
            fadeOut(AppMotion.gentleFade(reduceMotion, 120)),
    ) {
        SwipeToDismissBox(
            state = dismissState,
            backgroundContent = {},
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 0.75.dp,
                        color = AppColors.BorderStrong,
                        shape = RoundedCornerShape(16.dp),
                    ),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 6.dp,
                color = AppColors.Surface,
                contentColor = AppColors.InkPrimary,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = data.visuals.message,
                        color = AppColors.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 19.sp,
                        modifier = Modifier.weight(1f),
                    )
                    data.visuals.actionLabel?.let { label ->
                        TextButton(onClick = { data.performAction() }) {
                            Text(
                                text = label,
                                color = AppColors.BrandRed,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
