package pl.modpady.app.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.SyncSummary
import pl.modpady.app.ui.components.CachedOsmTileMapPreview
import pl.modpady.app.ui.components.CalendarAccountRow
import pl.modpady.app.ui.components.CityAddressPicker
import pl.modpady.app.ui.components.LocationEditorSheet
import pl.modpady.app.ui.components.AppBrandMark
import pl.modpady.app.i18n.fmt
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.bouncyPress
import pl.modpady.app.ui.theme.rememberAppHaptics
import pl.modpady.app.ui.theme.staggeredEntrance
import pl.modpady.app.ui.viewmodel.MainUiState

@Composable
fun OnboardingScreen(
    state: MainUiState,
    onboardingSyncSummary: SyncSummary?,
    onSearchCities: suspend (String) -> CitySearchResult,
    onRetryLoadCities: suspend () -> Boolean,
    onPrepareCity: suspend (SupportedCity) -> Unit,
    onSearchAddressesInCity: suspend (SupportedCity, String) -> List<AddressSuggestion>,
    onInferCityForLocation: suspend (LocationModel) -> SupportedCity?,
    onResolveSuggestion: suspend (AddressSuggestion) -> ResolvedLocationDraft,
    onResolveTypedAddressInCity: suspend (SupportedCity, String, String) -> ResolvedLocationDraft,
    onResolveTypedAddress: suspend (String, String, String) -> ResolvedLocationDraft,
    onAddLocation: (String, String, String, String, String?, String?, Double?, Double?) -> Unit,
    onUpdateLocation: (String, String, String, String, String, String?, String?, Double?, Double?) -> Unit,
    onDeleteLocation: (String, String) -> Unit,
    onToggleEveningReminder: (Boolean) -> Unit,
    onToggleSyncNotifications: (Boolean) -> Unit,
    onRefreshDeviceCalendars: () -> Unit,
    onConfirmCalendarSelection: (DeviceCalendarInfo?) -> Unit,
    onRunInitialSync: () -> Unit,
    onComplete: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val ob = strings.onboarding
    val haptics = rememberAppHaptics()
    var step by remember { mutableIntStateOf(0) }
    var editingLocation by remember { mutableStateOf<LocationModel?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var syncStarted by remember { mutableStateOf(false) }

    // Explicitly starts UNSELECTED (null): ZERO auto-selection
    var pendingSelectedCalendar by remember { mutableStateOf<DeviceCalendarInfo?>(null) }

    val backInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.all { it }) {
            // Only load list so user can manually choose; never auto-select
            onRefreshDeviceCalendars()
        }
    }

    LaunchedEffect(step) {
        if (step == 2 && !syncStarted) {
            syncStarted = true
            onRunInitialSync()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background),
    ) {
        Spacer(Modifier.statusBarsPadding())

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppBrandMark(size = 28.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { idx ->
                        val barWidth by animateDpAsState(
                            targetValue = if (idx == step) 26.dp else 9.dp,
                            animationSpec = AppMotion.snappySpring(reduceMotion),
                            label = "stepPill",
                        )
                        Box(
                            modifier = Modifier
                                .height(5.dp)
                                .width(barWidth)
                                .clip(CircleShape)
                                .background(if (idx <= step) AppColors.BrandRed else AppColors.BorderStrong),
                        )
                    }
                }
            }
            if (step == 1 || (step == 0 && state.locations.isNotEmpty())) {
                TextButton(onClick = onComplete) {
                    Text(
                        text = strings.common.skip,
                        color = AppColors.InkSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { dir * it / 3 } +
                    fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                    (slideOutHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { -dir * it / 3 } +
                        fadeOut(AppMotion.gentleFade(reduceMotion, 140)))
            },
            modifier = Modifier.weight(1f),
            label = "onboardingStep",
        ) { currentStep ->
            when (currentStep) {
                0 -> StepOneAddresses(
                    locations = state.locations,
                    onSearchCities = onSearchCities,
                    onRetryLoadCities = onRetryLoadCities,
                    onPrepareCity = onPrepareCity,
                    onSearchAddressesInCity = onSearchAddressesInCity,
                    onResolveSuggestion = onResolveSuggestion,
                    onAddLocation = onAddLocation,
                    onEdit = { editingLocation = it },
                    onDelete = { onDeleteLocation(it.id, it.name) },
                )

                1 -> StepTwoNotificationsAndCalendar(
                    eveningEnabled = state.preferences.eveningReminderEnabled,
                    syncNotifEnabled = state.preferences.syncNotificationsEnabled,
                    hasCalendarPermission = state.hasCalendarPermission,
                    calendars = state.deviceCalendars,
                    selectedCalendar = pendingSelectedCalendar,
                    onRequestNotifPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onToggleEvening = onToggleEveningReminder,
                    onToggleSyncNotif = onToggleSyncNotifications,
                    onRequestCalendarPermission = {
                        calPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_CALENDAR,
                                Manifest.permission.WRITE_CALENDAR,
                            )
                        )
                    },
                    onToggleCalendar = { cal ->
                        pendingSelectedCalendar = if (pendingSelectedCalendar?.id == cal.id) null else cal
                    },
                )

                else -> StepThreeFirstSync(
                    isSyncing = state.syncProgress.isSyncing,
                    statusText = state.syncProgress.statusText,
                    progress = state.syncProgress.progressFraction,
                    summary = onboardingSyncSummary,
                    totalPickups = state.pickups.size,
                    onRetry = onRunInitialSync,
                )
            }
        }

        // Bottom CTA bar: high-contrast white text on red CTA, 52dp min height, single-line short label
        Column(modifier = Modifier.fillMaxWidth().background(AppColors.Surface)) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(AppColors.Hairline))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step == 1) {
                    OutlinedButton(
                        onClick = {
                            haptics.tick()
                            step = 0
                        },
                        interactionSource = backInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .bouncyPress(backInteraction),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                    ) {
                        Text(
                            text = strings.common.stepBack,
                            color = AppColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                val buttonLabel = when (step) {
                    0 -> strings.common.next
                    1 -> strings.common.next
                    else -> ob.finishCta
                }
                val buttonEnabled = when (step) {
                    0 -> state.locations.isNotEmpty()
                    2 -> !state.syncProgress.isSyncing
                    else -> true
                }

                Button(
                    onClick = {
                        when (step) {
                            0 -> {
                                if (state.locations.isNotEmpty()) {
                                    haptics.tick()
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    step = 1
                                }
                            }
                            1 -> {
                                haptics.tick()
                                onConfirmCalendarSelection(pendingSelectedCalendar)
                                step = 2
                            }
                            else -> {
                                haptics.confirm()
                                onComplete()
                            }
                        }
                    },
                    enabled = buttonEnabled,
                    interactionSource = nextInteraction,
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 52.dp)
                        .bouncyPress(nextInteraction, enabled = buttonEnabled),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.BrandRed,
                        contentColor = Color.White,
                        disabledContainerColor = AppColors.BrandRed.copy(alpha = 0.45f),
                        disabledContentColor = Color.White.copy(alpha = 0.9f),
                    ),
                ) {
                    Text(
                        text = buttonLabel,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showAddSheet || editingLocation != null) {
        LocationEditorSheet(
            editingLocation = editingLocation,
            onSearchCities = onSearchCities,
            onRetryLoadCities = onRetryLoadCities,
            onPrepareCity = onPrepareCity,
            onSearchAddressesInCity = onSearchAddressesInCity,
            onInferCityForLocation = onInferCityForLocation,
            onResolveSuggestion = onResolveSuggestion,
            onResolveTypedAddressInCity = onResolveTypedAddressInCity,
            onResolveTypedAddress = onResolveTypedAddress,
            onDismiss = {
                showAddSheet = false
                editingLocation = null
            },
            onSave = { name, street, pc, dist, official, apid, lat, lon ->
                val ed = editingLocation
                if (ed != null) {
                    onUpdateLocation(ed.id, name, street, pc, dist, official, apid, lat, lon)
                } else {
                    onAddLocation(name, street, pc, dist, official, apid, lat, lon)
                }
                showAddSheet = false
                editingLocation = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepOneAddresses(
    locations: List<LocationModel>,
    onSearchCities: suspend (String) -> CitySearchResult,
    onRetryLoadCities: suspend () -> Boolean,
    onPrepareCity: suspend (SupportedCity) -> Unit,
    onSearchAddressesInCity: suspend (SupportedCity, String) -> List<AddressSuggestion>,
    onResolveSuggestion: suspend (AddressSuggestion) -> ResolvedLocationDraft,
    onAddLocation: (String, String, String, String, String?, String?, Double?, Double?) -> Unit,
    onEdit: (LocationModel) -> Unit,
    onDelete: (LocationModel) -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val ob = strings.onboarding
    val le = strings.locationEditor
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()

    var selectedCity by remember { mutableStateOf<SupportedCity?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var activeDraft by remember { mutableStateOf<ResolvedLocationDraft?>(null) }
    var customLabel by remember { mutableStateOf("") }

    val confirmDraftInteraction = remember { MutableInteractionSource() }
    val expandSpec = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeIn(AppMotion.gentleFade(reduceMotion))
    val shrinkSpec = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeOut(AppMotion.gentleFade(reduceMotion))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .animateContentSize(AppMotion.smoothIntSize(reduceMotion))
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier.staggeredEntrance(0, shouldAnimate = true),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (locations.isEmpty()) ob.step1EmptyTitle else ob.step1ListTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = AppColors.InkPrimary,
            )
            Text(
                text = if (locations.isEmpty()) ob.step1EmptyBody else ob.step1ListBody,
                style = MaterialTheme.typography.bodyLarge,
                color = AppColors.InkSecondary,
            )
        }

        // Two-step City -> Address picker card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .staggeredEntrance(1, shouldAnimate = true)
                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(AppMotion.smoothIntSize(reduceMotion))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CityAddressPicker(
                    selectedCity = selectedCity,
                    onSelectCity = { nextCity ->
                        selectedCity = nextCity
                        activeDraft = null
                        customLabel = ""
                    },
                    onSearchCities = onSearchCities,
                    onRetryLoadCities = onRetryLoadCities,
                    onPrepareCity = onPrepareCity,
                    onSearchAddressesInCity = onSearchAddressesInCity,
                    resolving = resolving,
                    onSuggestionSelected = { s ->
                        resolving = true
                        scope.launch {
                            val draft = onResolveSuggestion(s)
                            activeDraft = draft
                            customLabel = draft.suggestedName
                            resolving = false
                        }
                    },
                )

                // Resolved draft preview + optional label presets
                AnimatedVisibility(
                    visible = activeDraft != null,
                    enter = expandSpec,
                    exit = shrinkSpec,
                ) {
                    activeDraft?.let { draft ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(14.dp)),
                            ) {
                                CachedOsmTileMapPreview(lat = draft.latitude, lon = draft.longitude)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = AppColors.SuccessGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = draft.streetAddress,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = AppColors.InkPrimary,
                                    )
                                    Text(
                                        text = listOf(draft.postalCode, draft.district.ifBlank { strings.app.warsawCity })
                                            .filter { it.isNotBlank() }
                                            .distinct()
                                            .joinToString(", "),
                                        fontSize = 12.sp,
                                        color = AppColors.InkSecondary,
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = customLabel,
                                onValueChange = { customLabel = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(le.labelFieldTitle) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AppColors.BrandRed,
                                    unfocusedBorderColor = AppColors.BorderStrong,
                                ),
                            )

                            val presets = remember(draft.suggestedName, le.presetLabels) {
                                buildList {
                                    le.presetLabels.forEach { add(it) }
                                    if (none { it.equals(draft.suggestedName, ignoreCase = true) }) {
                                        add(0, draft.suggestedName)
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                presets.forEach { preset ->
                                    val chosen = customLabel.trim().equals(preset, ignoreCase = true)
                                    Text(
                                        text = preset,
                                        fontSize = 12.sp,
                                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (chosen) Color.White else AppColors.InkSecondary,
                                        modifier = Modifier
                                            .bouncyClickable(hapticTick = true) { customLabel = preset }
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (chosen) AppColors.BrandRed else AppColors.SurfaceSoft)
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onAddLocation(
                                        customLabel.trim().ifEmpty { draft.suggestedName },
                                        draft.streetAddress,
                                        draft.postalCode,
                                        draft.district,
                                        draft.officialFullName,
                                        draft.addressPointId,
                                        draft.latitude,
                                        draft.longitude,
                                    )
                                    activeDraft = null
                                    customLabel = ""
                                },
                                interactionSource = confirmDraftInteraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .bouncyPress(confirmDraftInteraction),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.BrandRed,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = strings.common.addAddress,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Saved addresses list
        locations.forEachIndexed { idx, loc ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(idx + 2, shouldAnimate = true)
                    .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = AppColors.Surface,
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    ) {
                        CachedOsmTileMapPreview(
                            lat = loc.latitude ?: 52.2297,
                            lon = loc.longitude ?: 21.0122,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = AppColors.BrandRed,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(loc.name, style = MaterialTheme.typography.titleMedium, color = AppColors.InkPrimary)
                            Text(
                                "${loc.streetAddress}, ${loc.postalCode} ${loc.district}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppColors.InkSecondary,
                            )
                        }
                        IconButton(onClick = { onEdit(loc) }) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = strings.common.edit,
                                tint = AppColors.InkSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onDelete(loc) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = strings.common.delete,
                                tint = AppColors.BrandRed,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepTwoNotificationsAndCalendar(
    eveningEnabled: Boolean,
    syncNotifEnabled: Boolean,
    hasCalendarPermission: Boolean,
    calendars: List<DeviceCalendarInfo>,
    selectedCalendar: DeviceCalendarInfo?,
    onRequestNotifPermission: () -> Unit,
    onToggleEvening: (Boolean) -> Unit,
    onToggleSyncNotif: (Boolean) -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onToggleCalendar: (DeviceCalendarInfo) -> Unit,
) {
    val ob = LocalAppStrings.current.onboarding
    val multipleProviders = remember(calendars) {
        calendars.map { it.providerShort }.distinct().size > 1
    }
    val permInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier.staggeredEntrance(0, shouldAnimate = true),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = ob.step2Title,
                style = MaterialTheme.typography.headlineMedium,
                color = AppColors.InkPrimary,
            )
            Text(
                text = ob.step2Body,
                style = MaterialTheme.typography.bodyLarge,
                color = AppColors.InkSecondary,
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .staggeredEntrance(1, shouldAnimate = true)
                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Notifications, null, tint = AppColors.InkPrimary, modifier = Modifier.size(20.dp))
                    Text(ob.step2NotifCardTitle, style = MaterialTheme.typography.titleMedium, color = AppColors.InkPrimary)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(ob.step2EveningTitle, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = AppColors.InkPrimary)
                        Text(ob.step2EveningSubtitle, style = MaterialTheme.typography.bodyMedium, color = AppColors.InkSecondary)
                    }
                    Switch(
                        checked = eveningEnabled,
                        onCheckedChange = {
                            if (it) onRequestNotifPermission()
                            onToggleEvening(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppColors.BrandRed,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = AppColors.SurfaceSoft,
                            uncheckedBorderColor = AppColors.Hairline,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(ob.step2UpdatesTitle, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = AppColors.InkPrimary)
                        Text(ob.step2UpdatesSubtitle, style = MaterialTheme.typography.bodyMedium, color = AppColors.InkSecondary)
                    }
                    Switch(
                        checked = syncNotifEnabled,
                        onCheckedChange = {
                            if (it) onRequestNotifPermission()
                            onToggleSyncNotif(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppColors.BrandRed,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = AppColors.SurfaceSoft,
                            uncheckedBorderColor = AppColors.Hairline,
                        ),
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .staggeredEntrance(2, shouldAnimate = true)
                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, null, tint = AppColors.InkPrimary, modifier = Modifier.size(20.dp))
                    Column {
                        Text(ob.step2CalendarCardTitle, style = MaterialTheme.typography.titleMedium, color = AppColors.InkPrimary)
                        Text(
                            text = ob.step2CalendarSubtitle,
                            fontSize = 13.sp,
                            color = AppColors.InkSecondary,
                        )
                    }
                }

                if (!hasCalendarPermission) {
                    OutlinedButton(
                        onClick = onRequestCalendarPermission,
                        interactionSource = permInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .bouncyPress(permInteraction),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                    ) {
                        Text(
                            text = ob.step2ShowCalendarsButton,
                            color = AppColors.BrandRed,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                } else if (calendars.isEmpty()) {
                    Text(
                        text = ob.step2NoCalendars,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.InkSecondary,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        calendars.take(6).forEach { cal ->
                            CalendarAccountRow(
                                calendar = cal,
                                selected = selectedCalendar?.id == cal.id,
                                showProviderSubtitle = multipleProviders,
                                onClick = { onToggleCalendar(cal) },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepThreeFirstSync(
    isSyncing: Boolean,
    statusText: String,
    progress: Float,
    summary: SyncSummary?,
    totalPickups: Int,
    onRetry: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val ob = LocalAppStrings.current.onboarding
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.1f, 1f),
        animationSpec = AppMotion.smoothSpring(reduceMotion),
        label = "syncProgress",
    )

    AnimatedContent(
        targetState = isSyncing,
        transitionSpec = {
            (scaleIn(initialScale = 0.94f, animationSpec = AppMotion.smoothSpring(reduceMotion)) +
                fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                (scaleOut(targetScale = 0.96f, animationSpec = AppMotion.smoothSpring(reduceMotion)) +
                    fadeOut(AppMotion.gentleFade(reduceMotion, 140)))
        },
        modifier = Modifier.fillMaxSize(),
        label = "syncFinalState",
    ) { syncing ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (syncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    color = AppColors.BrandRed,
                    strokeWidth = 3.5.dp,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = ob.step3SyncingTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = AppColors.InkPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusText.ifBlank { ob.step3SyncingFallback },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.InkSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth(0.72f).height(5.dp).clip(CircleShape),
                    color = AppColors.BrandRed,
                    trackColor = AppColors.Hairline,
                )
            } else {
                val hadErrorOnly = summary != null && summary.locationsSynced == 0 && summary.errors.isNotEmpty()
                if (hadErrorOnly) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = AppColors.WarningAmber,
                        modifier = Modifier.size(56.dp),
                    )
                } else {
                    AnimatedSuccessCheckmark()
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (hadErrorOnly) ob.step3ErrorTitle else ob.step3ReadyTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = AppColors.InkPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.staggeredEntrance(1, shouldAnimate = true, stepDelayMs = 80L),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (hadErrorOnly) {
                        summary?.errors?.firstOrNull() ?: ob.step3ErrorFallback
                    } else {
                        ob.step3ReadyBody.fmt("count" to totalPickups)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppColors.InkSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.staggeredEntrance(2, shouldAnimate = true, stepDelayMs = 80L),
                )
                if (hadErrorOnly) {
                    Spacer(Modifier.height(18.dp))
                    val retryInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = onRetry,
                        interactionSource = retryInteraction,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .bouncyPress(retryInteraction),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                    ) {
                        Text(ob.step3RetryButton, color = AppColors.BrandRed, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Apple-style animated completion emblem:
 * 1. Circle springs in on snappySpring,
 * 2. 120ms later the checkmark strokes smoothly (0f -> 1f, 320ms) via PathMeasure,
 * 3. Triggers AppHaptics.confirm() when drawn.
 */
@Composable
private fun AnimatedSuccessCheckmark() {
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    val circleScale = remember { Animatable(if (reduceMotion) 1f else 0.55f) }
    val checkProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            circleScale.snapTo(1f)
            checkProgress.snapTo(1f)
            haptics.confirm()
            return@LaunchedEffect
        }
        circleScale.animateTo(1f, AppMotion.snappySpring(false))
        delay(120)
        checkProgress.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        haptics.confirm()
    }

    val fullCheckPath = remember { Path() }
    val partialCheckPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(
        modifier = Modifier
            .size(68.dp)
            .graphicsLayer {
                scaleX = circleScale.value
                scaleY = circleScale.value
            },
    ) {
        val w = size.width
        val h = size.height

        drawCircle(
            color = AppColors.SuccessGreenSoft,
            radius = w / 2f,
        )
        drawCircle(
            color = AppColors.SuccessGreen,
            radius = w / 2f - 2.dp.toPx(),
            style = Stroke(width = 3.dp.toPx()),
        )

        if (checkProgress.value > 0f) {
            fullCheckPath.reset()
            fullCheckPath.moveTo(w * 0.30f, h * 0.52f)
            fullCheckPath.lineTo(w * 0.44f, h * 0.66f)
            fullCheckPath.lineTo(w * 0.71f, h * 0.37f)

            pathMeasure.setPath(fullCheckPath, forceClosed = false)
            partialCheckPath.reset()
            pathMeasure.getSegment(
                startDistance = 0f,
                stopDistance = pathMeasure.length * checkProgress.value,
                destination = partialCheckPath,
                startWithMoveTo = true,
            )

            drawPath(
                path = partialCheckPath,
                color = AppColors.SuccessGreen,
                style = Stroke(
                    width = 4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
