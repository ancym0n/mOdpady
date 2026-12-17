package pl.modpady.app.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import pl.modpady.app.R
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pl.modpady.app.data.remote.AppUpdateInfo
import pl.modpady.app.data.remote.DownloadedUpdateResult
import pl.modpady.app.data.remote.GitHubUpdateChecker
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.LocationNearestPickup
import pl.modpady.app.domain.model.NearestPickupSorter
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.pdf.GeneratedPdfResult
import pl.modpady.app.pdf.PdfExportOptions
import pl.modpady.app.ui.components.CompactPillAction
import pl.modpady.app.ui.components.FractionGuideSheet
import pl.modpady.app.ui.components.FractionTag
import pl.modpady.app.ui.components.LocationEditorSheet
import pl.modpady.app.ui.components.LocationMapCard
import pl.modpady.app.ui.components.MOdpadyWordmark
import pl.modpady.app.ui.components.MultiAddressBar
import pl.modpady.app.ui.components.MultiAddressPillItem
import pl.modpady.app.ui.components.PrimaryActionButton
import pl.modpady.app.ui.components.SquircleIconTile
import pl.modpady.app.ui.components.SubtleOutlineButton
import pl.modpady.app.ui.components.PdfCreatorSheet
import pl.modpady.app.ui.components.PolishCalendarGrid
import pl.modpady.app.ui.components.ScheduleSkeletonList
import pl.modpady.app.ui.components.SegmentItem
import pl.modpady.app.ui.components.SpringSegmentedControl
import pl.modpady.app.i18n.fmt
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.bouncyPress
import pl.modpady.app.ui.theme.rememberAppHaptics
import pl.modpady.app.ui.theme.staggeredEntrance
import pl.modpady.app.ui.viewmodel.MainUiState
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil

@Immutable
private data class DayPickupGroup(
    val date: LocalDate,
    val locationId: String,
    val locationName: String,
    val fractions: List<WasteFraction>,
    val weekdayShortUpper: String,
    val dayNumberText: String,
    val compactDateText: String,
    val fullDateText: String,
    val countdownText: String,
    val isUrgent: Boolean,
)

@Immutable
private data class MonthSection(
    val yearMonth: YearMonth,
    val headerTitle: String,
    val items: List<DayPickupGroup>,
)

private val CardShape20 = RoundedCornerShape(20.dp)
private val CardShape16 = RoundedCornerShape(16.dp)
private val TopRowCardShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
private val BottomRowCardShape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
private val DateBadgeShape = RoundedCornerShape(12.dp)
private val TitleScaleOrigin = TransformOrigin(0f, 0.5f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    state: MainUiState,
    onSelectLocation: (String) -> Unit,
    onSyncNow: () -> Unit,
    onDismissBanner: () -> Unit,
    onDismissCalendarPrompt: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    onSearchCities: suspend (String) -> pl.modpady.app.domain.model.CitySearchResult,
    onRetryLoadCities: suspend () -> Boolean,
    onPrepareCity: suspend (pl.modpady.app.domain.model.SupportedCity) -> Unit,
    onSearchAddressesInCity: suspend (pl.modpady.app.domain.model.SupportedCity, String) -> List<AddressSuggestion>,
    onInferCityForLocation: suspend (LocationModel) -> pl.modpady.app.domain.model.SupportedCity?,
    onResolveSuggestion: suspend (AddressSuggestion) -> ResolvedLocationDraft,
    onResolveTypedAddressInCity: suspend (pl.modpady.app.domain.model.SupportedCity, String, String) -> ResolvedLocationDraft,
    onResolveTypedAddress: suspend (String, String, String) -> ResolvedLocationDraft,
    onAddLocation: (String, String, String, String, String?, String?, Double?, Double?) -> Unit,
    onUpdateLocation: (String, String, String, String, String, String?, String?, Double?, Double?) -> Unit,
    onGeneratePdf: suspend (PdfExportOptions) -> GeneratedPdfResult?,
    onNotify: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val hs = strings.home
    val today = remember(state.latestSyncLog?.finishedAtEpochMs) { LocalDate.now(POLAND_ZONE) }
    val tomorrow = remember(today) { today.plusDays(1) }
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    var viewMode by rememberSaveable { mutableStateOf("list") }
    var guideFraction by remember { mutableStateOf<WasteFraction?>(null) }
    var showPdfCreator by remember { mutableStateOf(false) }
    var showAddAddressSheet by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf<LocationModel?>(null) }
    var entrancePlayed by rememberSaveable { mutableStateOf(false) }

    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()

    val onFractionClickStable = remember { { fraction: WasteFraction -> guideFraction = fraction } }

    // Crisp confirmation haptic when sync finishes cleanly
    var wasSyncing by remember { mutableStateOf(state.syncProgress.isSyncing) }
    LaunchedEffect(state.syncProgress.isSyncing) {
        if (wasSyncing && !state.syncProgress.isSyncing && state.locations.none { it.lastSyncError != null }) {
            haptics.confirm()
        }
        wasSyncing = state.syncProgress.isSyncing
    }

    val locations = remember(state.locations) { state.locations.filter { it.enabled } }
    val locationsById = remember(locations) { locations.associateBy { it.id } }

    // Sorted strictly by soonest upcoming pickup date first so the nearest pickup is always on top
    val nearestByLocation = remember(state.pickups, locations, today) {
        NearestPickupSorter.sortNearestByLocation(
            locations = locations,
            pickups = state.pickups,
            today = today,
        )
    }

    val urgentLocationIds = remember(nearestByLocation) {
        nearestByLocation.filter { it.isUrgent }.map { it.location.id }.toSet()
    }

    val addressPills = remember(locations, urgentLocationIds, strings.common.all) {
        buildList {
            if (locations.size >= 2) {
                add(
                    MultiAddressPillItem(
                        id = "all",
                        label = strings.common.all,
                        countBadge = locations.size,
                        isUrgent = false,
                    )
                )
            }
            locations.forEach { loc ->
                add(
                    MultiAddressPillItem(
                        id = loc.id,
                        label = loc.name,
                        isUrgent = loc.id in urgentLocationIds,
                    )
                )
            }
        }
    }

    val activeFilter = remember(state.preferences.selectedLocationFilter, addressPills) {
        val pref = state.preferences.selectedLocationFilter
        if (addressPills.any { it.id == pref }) pref else addressPills.firstOrNull()?.id ?: "all"
    }
    val isAllMode = activeFilter == "all" && locations.size >= 2
    val selectedLocation = if (isAllMode) null else locationsById[activeFilter] ?: locations.firstOrNull()

    val filteredPickups = remember(state.pickups, selectedLocation?.id, isAllMode) {
        if (isAllMode) state.pickups
        else state.pickups.filter { it.locationId == selectedLocation?.id }
    }

    val upcomingGroups = remember(filteredPickups, locationsById, today, tomorrow, strings) {
        filteredPickups
            .asSequence()
            .filter { it.status == "active" && !it.pickupDate.isBefore(today) }
            .groupBy { it.pickupDate to it.locationId }
            .map { (key, list) ->
                val date = key.first
                val locId = key.second
                DayPickupGroup(
                    date = date,
                    locationId = locId,
                    locationName = locationsById[locId]?.name ?: strings.app.fallbackAddressName,
                    fractions = list.map { it.fraction }.distinct().sortedBy { it.sortRank },
                    weekdayShortUpper = PolishDateFormatter.weekdayShort(date.dayOfWeek).uppercase(),
                    dayNumberText = date.dayOfMonth.toString(),
                    compactDateText = PolishDateFormatter.compactWeekdayDate(date),
                    fullDateText = PolishDateFormatter.fullWeekdayAndDate(date),
                    countdownText = PolishDateFormatter.relativeCountdown(date, today),
                    isUrgent = date == today || date == tomorrow,
                )
            }
            .sortedWith(compareBy<DayPickupGroup> { it.date }.thenBy { locationsById[it.locationId]?.sortOrder ?: 0 })
    }

    val heroByLocationId = remember(nearestByLocation) {
        nearestByLocation.mapNotNull { item ->
            val date = item.nextDate ?: return@mapNotNull null
            item.location.id to DayPickupGroup(
                date = date,
                locationId = item.location.id,
                locationName = item.location.name,
                fractions = item.fractions,
                weekdayShortUpper = PolishDateFormatter.weekdayShort(date.dayOfWeek).uppercase(),
                dayNumberText = date.dayOfMonth.toString(),
                compactDateText = item.compactDateText,
                fullDateText = PolishDateFormatter.fullWeekdayAndDate(date),
                countdownText = item.countdownText,
                isUrgent = item.isUrgent,
            )
        }.toMap()
    }

    val listItems = remember(upcomingGroups, isAllMode) {
        if (isAllMode) upcomingGroups else upcomingGroups.drop(1)
    }

    val monthSections = remember(listItems) {
        listItems
            .groupBy { YearMonth.from(it.date) }
            .entries
            .sortedBy { it.key }
            .map { (ym, items) ->
                MonthSection(
                    yearMonth = ym,
                    headerTitle = PolishDateFormatter.monthYearHeader(ym.year, ym.monthValue),
                    items = items,
                )
            }
    }

    val latestSyncedMs = remember(state.locations, state.latestSyncLog) {
        state.latestSyncLog?.finishedAtEpochMs
            ?: state.locations.mapNotNull { it.lastSyncedAtEpochMs }.maxOrNull()
    }

    val locationSubtitle = remember(isAllMode, selectedLocation, locations, strings.app) {
        val brand = strings.app
        if (locations.isEmpty()) {
            brand.defaultCountry
        } else if (isAllMode) {
            val cities = locations.map { it.cityDisplayName }.distinct()
            if (cities.size == 1) cities.first() else brand.defaultCountry
        } else {
            val loc = selectedLocation
            if (loc == null) {
                brand.defaultCountry
            } else if (loc.isWarsawProvider) {
                val dist = loc.district.trim()
                if (dist.isNotBlank() && !dist.equals(brand.warsawCity, ignoreCase = true)) {
                    "${brand.warsawCity}, $dist"
                } else {
                    brand.warsawCity
                }
            } else {
                loc.cityDisplayName
            }
        }
    }

    val headerSubtitle = remember(
        state.syncProgress.isSyncing,
        state.syncProgress.statusText,
        locations.isEmpty(),
        latestSyncedMs,
        locationSubtitle,
        hs.refreshingFallback,
        strings.app.splashSubtitle,
    ) {
        when {
            state.syncProgress.isSyncing -> state.syncProgress.statusText.ifBlank { hs.refreshingFallback }
            locations.isEmpty() -> strings.app.splashSubtitle
            latestSyncedMs == null -> locationSubtitle
            else -> "$locationSubtitle · ${PolishDateFormatter.formatCompactSyncTime(latestSyncedMs, locationSubtitle)}"
        }
    }

    val showCalendarPrompt = state.isLoaded &&
        !state.preferences.calendarSyncEnabled &&
        !state.preferences.calendarBannerDismissed &&
        state.pickups.isNotEmpty()

    val visibleError = if (isAllMode) {
        locations.firstNotNullOfOrNull { it.lastSyncError }
    } else {
        selectedLocation?.lastSyncError
    }
    var lastErrorText by remember { mutableStateOf("") }
    if (visibleError != null) lastErrorText = visibleError

    var lastBannerChanges by remember { mutableStateOf<List<ScheduleChangeModel>>(emptyList()) }
    if (state.bannerChanges.isNotEmpty()) lastBannerChanges = state.bannerChanges

    val contentPhase = when {
        !state.isLoaded || (state.syncProgress.isSyncing && state.pickups.isEmpty()) -> "loading"
        upcomingGroups.isEmpty() -> "empty"
        else -> "ready"
    }

    val animateInitialEntrance = !entrancePlayed && contentPhase == "ready"
    LaunchedEffect(contentPhase) {
        if (contentPhase == "ready" && !entrancePlayed) {
            delay(420)
            entrancePlayed = true
        }
    }

    val viewModeSegments = remember(hs.viewList, hs.viewCalendar) {
        listOf(
            SegmentItem("list", hs.viewList),
            SegmentItem("calendar", hs.viewCalendar),
        )
    }

    val itemFade = remember(reduceMotion) { AppMotion.gentleFade<Float>(reduceMotion) }
    val itemPlacement = remember(reduceMotion) { AppMotion.spatialIntOffset(reduceMotion) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background),
    ) {
        // Reads listState strictly in draw/graphicsLayer phases -> 0 HomeScreen recompositions during scroll
        AppCollapsibleHeader(
            listState = listState,
            isSyncing = state.syncProgress.isSyncing,
            subtitle = headerSubtitle,
            onSyncNow = onSyncNow,
            onOpenSettings = onOpenSettings,
        )

        PullToRefreshBox(
            isRefreshing = state.syncProgress.isSyncing,
            onRefresh = onSyncNow,
            state = pullState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = state.syncProgress.isSyncing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = AppColors.Surface,
                    color = AppColors.BrandRed,
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // 1. Unified Multi-Address Capsule Rail (always accessible for 1 or many locations)
                if (addressPills.isNotEmpty()) {
                    item(key = "location_switcher", contentType = "switcher") {
                        Box(
                            modifier = Modifier
                                .animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade)
                                .padding(bottom = 14.dp),
                        ) {
                            MultiAddressBar(
                                items = addressPills,
                                selectedId = activeFilter,
                                onSelect = onSelectLocation,
                                onAdd = { showAddAddressSheet = true },
                            )
                        }
                    }
                }

                // 1b. Permanent animated slot for GitHub Release update banner (checked on launch)
                item(key = "app_update_banner_slot", contentType = "update_banner") {
                    var lastUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
                    if (state.availableUpdate != null) {
                        lastUpdate = state.availableUpdate
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.availableUpdate != null,
                        enter = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeIn(AppMotion.gentleFade(reduceMotion)),
                        exit = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeOut(AppMotion.gentleFade(reduceMotion)),
                        modifier = Modifier.animateItem(
                            fadeInSpec = itemFade,
                            placementSpec = itemPlacement,
                            fadeOutSpec = itemFade,
                        ),
                    ) {
                        val upd = state.availableUpdate ?: lastUpdate
                        if (upd != null) {
                            Box(modifier = Modifier.padding(bottom = 14.dp)) {
                                AppUpdateBannerCard(
                                    update = upd,
                                    downloadProgress = state.updateDownloadProgress,
                                    downloaded = state.downloadedUpdate,
                                    onDownload = onDownloadUpdate,
                                    onOpenDownloads = {
                                        runCatching {
                                            context.startActivity(GitHubUpdateChecker.createOpenDownloadsIntent())
                                        }.onFailure {
                                            onNotify(strings.snackbar.openDownloadsForApkHint)
                                        }
                                    },
                                    onOpenGitHub = {
                                        runCatching {
                                            context.startActivity(GitHubUpdateChecker.createOpenReleasePageIntent(upd.releasePageUrl))
                                        }
                                    },
                                    onDismiss = onDismissUpdate,
                                )
                            }
                        }
                    }
                }

                // 2. Permanent animated slot for dismissible schedule change banner
                item(key = "changes_banner_slot", contentType = "banner") {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.bannerChanges.isNotEmpty(),
                        enter = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeIn(AppMotion.gentleFade(reduceMotion)),
                        exit = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeOut(AppMotion.gentleFade(reduceMotion)),
                        modifier = Modifier.animateItem(
                            fadeInSpec = itemFade,
                            placementSpec = itemPlacement,
                            fadeOutSpec = itemFade,
                        ),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 14.dp)) {
                            ScheduleChangesBanner(
                                changes = state.bannerChanges.ifEmpty { lastBannerChanges },
                                onDismiss = onDismissBanner,
                            )
                        }
                    }
                }

                // 3. Permanent animated slot for offline/error notice
                item(key = "sync_error_slot", contentType = "error") {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = visibleError != null && !state.syncProgress.isSyncing,
                        enter = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeIn(AppMotion.gentleFade(reduceMotion)),
                        exit = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
                            fadeOut(AppMotion.gentleFade(reduceMotion)),
                        modifier = Modifier.animateItem(
                            fadeInSpec = itemFade,
                            placementSpec = itemPlacement,
                            fadeOutSpec = itemFade,
                        ),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 14.dp)) {
                            OfflineNoticeRow(
                                message = visibleError ?: lastErrorText,
                                onRetry = onSyncNow,
                            )
                        }
                    }
                }

                // 4. Phase-specific virtualized content
                when (contentPhase) {
                    "loading" -> {
                        item(key = "loading_skeleton", contentType = "skeleton") {
                            ScheduleSkeletonList()
                        }
                    }
                    "empty" -> {
                        item(key = "empty_schedule", contentType = "empty") {
                            EmptyScheduleCard(
                                hasLocations = locations.isNotEmpty(),
                                onAddLocation = { showAddAddressSheet = true },
                                onSyncNow = onSyncNow,
                            )
                        }
                    }
                    else -> {
                        // Top summary card(s) with smooth SharedTransitionLayout morph
                        item(key = "top_summary_block", contentType = "top_summary") {
                            SharedTransitionLayout(
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                AnimatedContent(
                                    targetState = activeFilter,
                                    transitionSpec = {
                                        fadeIn(AppMotion.gentleFade(reduceMotion, 200)) togetherWith
                                            fadeOut(AppMotion.gentleFade(reduceMotion, 130))
                                    },
                                    label = "topSummaryShared",
                                ) { filter ->
                                    val summaryAnimScope = this
                                    val inAll = filter == "all" && locations.size >= 2
                                    val heroGroup = if (!inAll) {
                                        val locId = locationsById[filter]?.id ?: locations.firstOrNull()?.id
                                        locId?.let { heroByLocationId[it] } ?: upcomingGroups.firstOrNull()
                                    } else null

                                    if (inAll) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp)
                                                    .staggeredEntrance(0, animateInitialEntrance),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = hs.nearestSectionTitle,
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = AppColors.InkPrimary,
                                                )
                                                Text(
                                                    text = hs.nearestSortLabel,
                                                    style = AppTextStyle(
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = AppColors.InkTertiary,
                                                    ),
                                                )
                                            }
                                            nearestByLocation.forEachIndexed { idx, item ->
                                                OverviewLocationCard(
                                                    item = item,
                                                    showClosestBadge = nearestByLocation.size >= 2 && item.isClosestOverall,
                                                    sharedTransitionScope = this@SharedTransitionLayout,
                                                    animatedVisibilityScope = summaryAnimScope,
                                                    modifier = Modifier.staggeredEntrance(idx + 1, animateInitialEntrance),
                                                    onFractionClick = onFractionClickStable,
                                                    onEditClick = { editingLocation = item.location },
                                                    onClick = { onSelectLocation(item.location.id) },
                                                )
                                            }
                                        }
                                    } else if (heroGroup != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 16.dp),
                                        ) {
                                            val heroLoc = locationsById[heroGroup.locationId]
                                            SingleLocationHeroCard(
                                                group = heroGroup,
                                                location = heroLoc,
                                                sharedTransitionScope = this@SharedTransitionLayout,
                                                animatedVisibilityScope = summaryAnimScope,
                                                onFractionClick = onFractionClickStable,
                                                onEditLocation = heroLoc?.let { loc -> { editingLocation = loc } },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // One-time dismissible Google Calendar prompt
                        item(key = "calendar_prompt_slot", contentType = "calendar_prompt") {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showCalendarPrompt,
                                enter = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
                                    fadeIn(AppMotion.gentleFade(reduceMotion)),
                                exit = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
                                    fadeOut(AppMotion.gentleFade(reduceMotion)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(bottom = 16.dp)
                                        .staggeredEntrance(3, animateInitialEntrance),
                                ) {
                                    GoogleCalendarQuickConnectCard(
                                        onOpenCalendarSettings = onOpenSettings,
                                        onDismiss = onDismissCalendarPrompt,
                                    )
                                }
                            }
                        }

                        // HARMONOGRAM header + Lista/Kalendarz switcher + Quick PDF row
                        item(key = "schedule_controls", contentType = "schedule_controls") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 4.dp, bottom = 10.dp)
                                        .staggeredEntrance(3, animateInitialEntrance),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = hs.scheduleSectionTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = AppColors.InkPrimary,
                                    )
                                    SpringSegmentedControl(
                                        items = viewModeSegments,
                                        selectedId = viewMode,
                                        onSelect = { viewMode = it },
                                        modifier = Modifier.width(172.dp),
                                        height = 34.dp,
                                    )
                                }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 14.dp)
                                        .staggeredEntrance(3, animateInitialEntrance)
                                        .clip(CardShape16)
                                        .bouncyClickable(pressedScale = 0.985f, hapticTick = true) {
                                            showPdfCreator = true
                                        }
                                        .border(0.5.dp, AppColors.Hairline, CardShape16),
                                    shape = CardShape16,
                                    color = AppColors.Surface,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        SquircleIconTile(
                                            painter = painterResource(R.drawable.ic_print_sleek),
                                            tileSize = 36.dp,
                                            tint = AppColors.BrandRed,
                                            background = AppColors.BrandRedSoft,
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp),
                                        ) {
                                            Text(
                                                text = hs.pdfCardTitle,
                                                style = AppTextStyle(
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = AppColors.InkPrimary,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = hs.pdfCardSubtitle,
                                                style = AppTextStyle(
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    color = AppColors.InkSecondary,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(AppColors.SurfaceSoft)
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        ) {
                                            Text(
                                                text = hs.pdfCardBadge,
                                                style = AppTextStyle(
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AppColors.InkPrimary,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = AppColors.InkTertiary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // True virtualized schedule items (Calendar grid OR flattened iOS Inset Grouped Month cards)
                        if (viewMode == "calendar") {
                            item(key = "calendar_grid", contentType = "calendar_grid") {
                                PolishCalendarGrid(
                                    pickups = filteredPickups,
                                    locationsById = locationsById,
                                    showLocationTag = isAllMode,
                                    onFractionClick = onFractionClickStable,
                                )
                            }
                        } else {
                            monthSections.forEachIndexed { sectionIdx, section ->
                                item(
                                    key = "mh_${section.yearMonth}",
                                    contentType = "month_header",
                                ) {
                                    MonthHeaderRow(
                                        title = section.headerTitle,
                                        topPadding = if (sectionIdx == 0) 0.dp else 16.dp,
                                    )
                                }
                                itemsIndexed(
                                    items = section.items,
                                    key = { _, g -> "${g.locationId}_${g.date}" },
                                    contentType = { _, _ -> "pickup_row" },
                                ) { rowIdx, dayGroup ->
                                    GroupedPickupRow(
                                        group = dayGroup,
                                        isFirstInMonth = rowIdx == 0,
                                        isLastInMonth = rowIdx == section.items.lastIndex,
                                        showLocationName = isAllMode,
                                        onFractionClick = onFractionClickStable,
                                        onSelectLocation = onSelectLocation,
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Map Card + quiet on-demand footnote ONLY in single-address view
                if (!isAllMode && selectedLocation != null) {
                    item(key = "single_address_map_${selectedLocation.id}", contentType = "map") {
                        Column(
                            modifier = Modifier.padding(top = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = hs.addressSectionTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = AppColors.InkPrimary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CompactPillAction(
                                        icon = Icons.Rounded.Edit,
                                        label = strings.common.edit,
                                        onClick = { editingLocation = selectedLocation },
                                    )
                                    CompactPillAction(
                                        icon = Icons.Rounded.Add,
                                        label = strings.common.add,
                                        onClick = { showAddAddressSheet = true },
                                    )
                                }
                            }
                            LocationMapCard(
                                location = selectedLocation,
                                onEdit = { editingLocation = selectedLocation },
                            )

                            val onDemand = selectedLocation.onDemandFractions
                            if (onDemand.isNotEmpty()) {
                                val names = remember(onDemand, strings) {
                                    onDemand.joinToString(", ") { it.displayName.lowercase() }
                                }
                                Text(
                                    text = hs.onDemandFootnote.fmt("fractions" to names),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 13.sp,
                                    color = AppColors.InkTertiary,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                            }
                        }
                    }
                }

                item(key = "bottom_spacer", contentType = "spacer") {
                    Spacer(Modifier.navigationBarsPadding().height(24.dp))
                }
            }
        }
    }

    // Quick Warsaw Segregation Guide Bottom Sheet
    guideFraction?.let { frac ->
        FractionGuideSheet(
            fraction = frac,
            onDismiss = { guideFraction = null },
        )
    }

    // Apple-style PDF Schedule Creator Sheet
    if (showPdfCreator) {
        PdfCreatorSheet(
            locations = state.locations,
            pickups = state.pickups,
            onGeneratePdf = onGeneratePdf,
            onNotify = onNotify,
            onDismiss = { showPdfCreator = false },
        )
    }

    // Add / Edit Address Sheet (directly accessible from Home cards & map)
    if (showAddAddressSheet || editingLocation != null) {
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
                showAddAddressSheet = false
                editingLocation = null
            },
            onSave = { name, street, pc, dist, official, apid, lat, lon ->
                val ed = editingLocation
                if (ed != null) {
                    onUpdateLocation(ed.id, name, street, pc, dist, official, apid, lat, lon)
                } else {
                    onAddLocation(name, street, pc, dist, official, apid, lat, lon)
                }
                showAddAddressSheet = false
                editingLocation = null
            },
        )
    }
}

/**
 * Draw-phase & graphicsLayer-only collapsible header.
 * Zero recompositions, zero relayouts, and zero text re-shaping while scrolling at high refresh rates.
 */
@Composable
private fun AppCollapsibleHeader(
    listState: LazyListState,
    isSyncing: Boolean,
    subtitle: String,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current

    val collapseFractionState = remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    // Controlled rotation Animatable so refresh finishes its full 360-deg cycle gracefully
    val refreshRotation = remember { Animatable(0f) }
    LaunchedEffect(isSyncing, reduceMotion) {
        if (reduceMotion) {
            refreshRotation.snapTo(0f)
            return@LaunchedEffect
        }
        if (isSyncing) {
            while (true) {
                refreshRotation.animateTo(
                    targetValue = refreshRotation.value + 360f,
                    animationSpec = tween(durationMillis = 850, easing = LinearEasing),
                )
            }
        } else {
            val current = refreshRotation.value
            val remainder = current % 360f
            if (remainder > 1f) {
                val target = ceil(current / 360f) * 360f
                val remainingFraction = (target - current) / 360f
                refreshRotation.animateTo(
                    targetValue = target,
                    animationSpec = tween(
                        durationMillis = (remainingFraction * 520f).toInt().coerceIn(140, 520),
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
            refreshRotation.snapTo(0f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val f = collapseFractionState.value
                drawRect(lerpColor(AppColors.Background, AppColors.Surface, f))
            },
    ) {
        Spacer(Modifier.statusBarsPadding())

        // Subtle crimson sync shimmer bar (clean porcelain when idle)
        SyncStatusRibbon(isSyncing = isSyncing)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 16.dp, top = 11.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MOdpadyWordmark(
                    fontSize = 29.sp,
                    modifier = Modifier.graphicsLayer {
                        val f = collapseFractionState.value
                        val s = 1f - 0.17f * f
                        scaleX = s
                        scaleY = s
                        transformOrigin = TitleScaleOrigin
                    },
                )
                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = {
                        (slideInVertically(AppMotion.smoothIntOffset(reduceMotion)) { it / 2 } +
                            fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                            (slideOutVertically(AppMotion.smoothIntOffset(reduceMotion)) { -it / 2 } +
                                fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
                    },
                    label = "headerSubtitleRoll",
                ) { text ->
                    Text(
                        text = text,
                        style = AppTextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            color = AppColors.InkSecondary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val common = LocalAppStrings.current.common
                val refreshTint by animateColorAsState(
                    targetValue = if (isSyncing) AppColors.BrandRed else AppColors.InkPrimary,
                    animationSpec = AppMotion.gentleFade(reduceMotion),
                    label = "refreshTint",
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .bouncyClickable(enabled = !isSyncing, hapticTick = true, onClick = onSyncNow)
                        .drawBehind {
                            val f = collapseFractionState.value
                            drawCircle(lerpColor(AppColors.Surface, AppColors.Background, f))
                        }
                        .border(0.5.dp, AppColors.Hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh_sleek),
                        contentDescription = common.refresh,
                        tint = refreshTint,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = refreshRotation.value },
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .bouncyClickable(hapticTick = true, onClick = onOpenSettings)
                        .drawBehind {
                            val f = collapseFractionState.value
                            drawCircle(lerpColor(AppColors.Surface, AppColors.Background, f))
                        }
                        .border(0.5.dp, AppColors.Hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_sleek),
                        contentDescription = common.settings,
                        tint = AppColors.InkPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Permanent 0.5dp hairline slot rendered strictly in draw phase (zero relayout on scroll)
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .drawBehind {
                    val f = collapseFractionState.value
                    if (f > 0.01f) {
                        drawRect(AppColors.Hairline.copy(alpha = f))
                    }
                },
        )
    }
}

/** Subtle 2dp crimson sync shimmer bar rendered strictly in draw phase (clean when idle). */
@Composable
private fun SyncStatusRibbon(isSyncing: Boolean) {
    val reduceMotion = LocalReduceMotion.current
    val activeAlphaState = animateFloatAsState(
        targetValue = if (isSyncing) 1f else 0f,
        animationSpec = AppMotion.gentleFade(reduceMotion, 240),
        label = "ribbonActiveAlpha",
    )

    val sheenProgressState: State<Float>? = if (isSyncing && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "ribbonShimmer")
        transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ribbonPos",
        )
    } else {
        null
    }

    Canvas(modifier = Modifier.fillMaxWidth().height(2.dp)) {
        val activeAlpha = activeAlphaState.value
        if (activeAlpha <= 0.01f) return@Canvas

        drawRect(
            color = AppColors.BrandRed.copy(alpha = 0.85f * activeAlpha),
            topLeft = Offset.Zero,
            size = size,
        )

        val sheenProgress = sheenProgressState?.value
        if (sheenProgress != null) {
            val bandW = size.width * 0.30f
            val center = sheenProgress * size.width
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.72f * activeAlpha),
                        Color.Transparent,
                    ),
                    startX = center - bandW / 2f,
                    endX = center + bandW / 2f,
                ),
                size = size,
            )
        }
    }
}

/** Crisp Apple-style card for each address in the default "Wszystkie" overview, sorted nearest-first. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun OverviewLocationCard(
    item: LocationNearestPickup,
    showClosestBadge: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onFractionClick: (WasteFraction) -> Unit,
    onEditClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val hs = LocalAppStrings.current.home
    val location = item.location
    val isUrgent = item.isUrgent

    with(sharedTransitionScope) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "location_card_${location.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> AppMotion.smoothSpring(reduceMotion) },
                )
                .clip(CardShape20)
                .bouncyClickable(hapticTick = true, onClick = onClick)
                .border(
                    width = 0.5.dp,
                    color = AppColors.Hairline,
                    shape = CardShape20,
                ),
            shape = CardShape20,
            color = AppColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = location.name,
                            style = AppTextStyle(
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppColors.InkPrimary,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = location.shortStreet,
                            style = AppTextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                color = AppColors.InkSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showClosestBadge) {
                            Text(
                                text = hs.closestBadge,
                                style = AppTextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isUrgent) AppColors.BrandRed else AppColors.WarningAmber,
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isUrgent) AppColors.BrandRedSoft else AppColors.WarningAmberBg)
                                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(AppColors.Background)
                                .border(0.5.dp, AppColors.Hairline, CircleShape)
                                .bouncyClickable(pressedScale = 0.92f, hapticTick = true, onClick = onEditClick),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = hs.editNamedContentDesc.fmt("name" to location.name),
                                tint = AppColors.InkSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = hs.detailsNamedContentDesc.fmt("name" to location.name),
                            tint = AppColors.InkTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (item.nextDate == null) {
                    Text(
                        text = hs.noPlannedDates,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.InkSecondary,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AnimatedContent(
                            targetState = item.countdownText,
                            transitionSpec = {
                                (slideInVertically(AppMotion.smoothIntOffset(reduceMotion)) { it / 2 } +
                                    fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                                    (slideOutVertically(AppMotion.smoothIntOffset(reduceMotion)) { -it / 2 } +
                                        fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
                            },
                            modifier = Modifier.alignByBaseline(),
                            label = "overviewCountdown",
                        ) { labelText ->
                            Text(
                                text = labelText,
                                style = AppTextStyle(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp,
                                    color = if (isUrgent) AppColors.BrandRed else AppColors.InkPrimary,
                                ),
                            )
                        }
                        Text(
                            text = item.compactDateText,
                            modifier = Modifier.alignByBaseline(),
                            style = AppTextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.InkSecondary,
                            ),
                        )
                    }

                    FastWrapRow(horizontalGap = 7.dp, verticalGap = 6.dp) {
                        item.fractions.forEach { f ->
                            FractionTag(
                                fraction = f,
                                onClick = { onFractionClick(f) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Serene, spacious Hero Card for single-address detail view with shared bounds transform. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SingleLocationHeroCard(
    group: DayPickupGroup,
    location: LocationModel?,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onFractionClick: (WasteFraction) -> Unit,
    onEditLocation: (() -> Unit)? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val hs = LocalAppStrings.current.home
    val isUrgent = group.isUrgent
    with(sharedTransitionScope) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "location_card_${group.locationId}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> AppMotion.smoothSpring(reduceMotion) },
                )
                .border(
                    width = 0.5.dp,
                    color = AppColors.Hairline,
                    shape = CardShape20,
                ),
            shape = CardShape20,
            color = AppColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = hs.singleHeroEyebrow,
                        style = AppTextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkSecondary,
                        ),
                    )
                    if (location != null && location.streetAddress.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 10.dp),
                        ) {
                            Text(
                                text = location.shortStreet,
                                style = AppTextStyle(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.InkTertiary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (onEditLocation != null) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.Background)
                                        .border(0.5.dp, AppColors.Hairline, CircleShape)
                                        .bouncyClickable(pressedScale = 0.92f, hapticTick = true, onClick = onEditLocation),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = hs.editNamedContentDesc.fmt("name" to location.name),
                                        tint = AppColors.InkSecondary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AnimatedContent(
                        targetState = group.countdownText,
                        transitionSpec = {
                            (slideInVertically(AppMotion.smoothIntOffset(reduceMotion)) { it / 2 } +
                                fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                                (slideOutVertically(AppMotion.smoothIntOffset(reduceMotion)) { -it / 2 } +
                                    fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
                        },
                        label = "heroCountdownRoll",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.displaySmall,
                            color = if (isUrgent) AppColors.BrandRed else AppColors.InkPrimary,
                        )
                    }
                    Text(
                        text = group.fullDateText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Normal,
                        color = AppColors.InkSecondary,
                    )
                }

                FastWrapRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalGap = 8.dp,
                    verticalGap = 8.dp,
                ) {
                    group.fractions.forEach { fraction ->
                        FractionTag(
                            fraction = fraction,
                            prominent = true,
                            onClick = { onFractionClick(fraction) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthHeaderRow(
    title: String,
    topPadding: Dp,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            fontFeatureSettings = "tnum",
        ),
        color = AppColors.InkSecondary,
        modifier = Modifier.padding(start = 6.dp, top = topPadding, bottom = 8.dp),
    )
}

/**
 * True virtualized iOS Inset Grouped row: renders exact 20dp rounded month-card borders and
 * 0.5dp inset hairlines (start = 74dp) in drawWithContent so every date row virtualizes independently.
 */
@Composable
private fun GroupedPickupRow(
    group: DayPickupGroup,
    isFirstInMonth: Boolean,
    isLastInMonth: Boolean,
    showLocationName: Boolean,
    onFractionClick: (WasteFraction) -> Unit,
    onSelectLocation: (String) -> Unit,
) {
    val isUrgent = group.isUrgent
    val rowShape = when {
        isFirstInMonth && isLastInMonth -> CardShape20
        isFirstInMonth -> TopRowCardShape
        isLastInMonth -> BottomRowCardShape
        else -> RectangleShape
    }

    val clickHandler = remember(showLocationName, group.locationId, onSelectLocation) {
        if (showLocationName) {
            { onSelectLocation(group.locationId) }
        } else {
            null
        }
    }

    val baseMod = Modifier
        .fillMaxWidth()
        .clip(rowShape)
        .background(AppColors.Surface)
        .drawWithContent {
            drawContent()
            val strokePx = 0.5.dp.toPx()
            val half = strokePx / 2f
            val r = 20.dp.toPx()
            val hairline = AppColors.Hairline

            if (isFirstInMonth && isLastInMonth) {
                drawRoundRect(
                    color = hairline,
                    topLeft = Offset(half, half),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = strokePx),
                )
            } else {
                val topY = if (isFirstInMonth) r else 0f
                val bottomY = if (isLastInMonth) size.height - r else size.height
                drawLine(hairline, Offset(half, topY), Offset(half, bottomY), strokeWidth = strokePx)
                drawLine(
                    hairline,
                    Offset(size.width - half, topY),
                    Offset(size.width - half, bottomY),
                    strokeWidth = strokePx,
                )

                if (isFirstInMonth) {
                    drawLine(hairline, Offset(r, half), Offset(size.width - r, half), strokeWidth = strokePx)
                    drawArc(
                        color = hairline,
                        startAngle = 180f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(half, half),
                        size = Size(r * 2f - strokePx, r * 2f - strokePx),
                        style = Stroke(width = strokePx),
                    )
                    drawArc(
                        color = hairline,
                        startAngle = 270f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(size.width - r * 2f + half, half),
                        size = Size(r * 2f - strokePx, r * 2f - strokePx),
                        style = Stroke(width = strokePx),
                    )
                } else {
                    val insetPx = 74.dp.toPx()
                    drawLine(
                        color = hairline,
                        start = Offset(insetPx, half),
                        end = Offset(size.width - half, half),
                        strokeWidth = strokePx,
                    )
                }

                if (isLastInMonth) {
                    drawLine(
                        hairline,
                        Offset(r, size.height - half),
                        Offset(size.width - r, size.height - half),
                        strokeWidth = strokePx,
                    )
                    drawArc(
                        color = hairline,
                        startAngle = 90f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(half, size.height - r * 2f + half),
                        size = Size(r * 2f - strokePx, r * 2f - strokePx),
                        style = Stroke(width = strokePx),
                    )
                    drawArc(
                        color = hairline,
                        startAngle = 0f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(size.width - r * 2f + half, size.height - r * 2f + half),
                        size = Size(r * 2f - strokePx, r * 2f - strokePx),
                        style = Stroke(width = strokePx),
                    )
                }
            }
        }

    val interactiveMod = if (clickHandler != null) {
        baseMod.bouncyClickable(pressedScale = 0.985f, hapticTick = true, onClick = clickHandler)
    } else {
        baseMod
    }

    Row(
        modifier = interactiveMod.padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier
                .width(46.dp)
                .clip(DateBadgeShape)
                .background(if (isUrgent) AppColors.BrandRedSoft else AppColors.Background)
                .padding(vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = group.weekdayShortUpper,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isUrgent) AppColors.BrandRed else AppColors.InkTertiary,
                maxLines = 1,
            )
            Text(
                text = group.dayNumberText,
                style = AppTextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isUrgent) AppColors.BrandRed else AppColors.InkPrimary,
                ),
                maxLines = 1,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showLocationName) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = group.locationName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = group.compactDateText,
                            style = AppTextStyle(
                                fontSize = 13.sp,
                                color = AppColors.InkSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = group.fullDateText,
                        modifier = Modifier.weight(1f),
                        style = AppTextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.InkPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = group.countdownText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isUrgent) AppColors.BrandRed else AppColors.InkTertiary,
                    maxLines = 1,
                )
            }

            FastWrapRow(horizontalGap = 6.dp, verticalGap = 6.dp) {
                group.fractions.forEach { f ->
                    FractionTag(
                        fraction = f,
                        onClick = { onFractionClick(f) },
                    )
                }
            }
        }
    }
}

/**
 * Lightweight single-pass wrapping row for fraction tags inside virtualized scroll rows.
 * Avoids multi-pass FlowRow overflow machinery while preserving exact wrap geometry.
 */
@Composable
private fun FastWrapRow(
    modifier: Modifier = Modifier,
    horizontalGap: Dp = 6.dp,
    verticalGap: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        val hGap = horizontalGap.roundToPx()
        val vGap = verticalGap.roundToPx()
        val maxWidth = constraints.maxWidth
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val placeables = ArrayList<Placeable>(measurables.size)
        val xPositions = IntArray(measurables.size)
        val yPositions = IntArray(measurables.size)

        var x = 0
        var y = 0
        var lineHeight = 0
        var maxLineWidth = 0

        for (i in measurables.indices) {
            val p = measurables[i].measure(childConstraints)
            placeables.add(p)
            if (x > 0 && x + p.width > maxWidth) {
                maxLineWidth = maxOf(maxLineWidth, x - hGap)
                x = 0
                y += lineHeight + vGap
                lineHeight = 0
            }
            xPositions[i] = x
            yPositions[i] = y
            x += p.width + hGap
            if (p.height > lineHeight) lineHeight = p.height
        }
        if (x > 0) {
            maxLineWidth = maxOf(maxLineWidth, x - hGap)
        }
        val totalWidth = maxLineWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
        val totalHeight = (y + lineHeight).coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(totalWidth, totalHeight) {
            for (i in placeables.indices) {
                placeables[i].placeRelative(xPositions[i], yPositions[i])
            }
        }
    }
}

@Composable
private fun GoogleCalendarQuickConnectCard(
    onOpenCalendarSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, CardShape20),
        shape = CardShape20,
        color = AppColors.Surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = AppColors.BrandRed,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.home.calendarPromptTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.InkPrimary,
                )
                Text(
                    text = strings.home.calendarPromptSubtitle,
                    fontSize = 13.sp,
                    color = AppColors.InkSecondary,
                )
            }
            TextButton(onClick = onOpenCalendarSettings) {
                Text(strings.common.choose, color = AppColors.BrandRed, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = strings.common.hide,
                    tint = AppColors.InkTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ScheduleChangesBanner(
    changes: List<ScheduleChangeModel>,
    onDismiss: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    var expanded by remember { mutableStateOf(changes.size == 1) }

    Surface(
        modifier = Modifier
            .fillMaxWidth(),
        shape = CardShape16,
        color = AppColors.WarningAmberBg,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = AppColors.WarningAmber,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (changes.size == 1) {
                            strings.home.scheduleChangeSingle
                        } else {
                            strings.home.scheduleChangeMany.fmt("count" to changes.size)
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF78350F),
                    )
                    if (!expanded && changes.isNotEmpty()) {
                        Text(
                            text = changes.first().summary,
                            fontSize = 13.sp,
                            color = Color(0xFF92400E),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = AppColors.WarningAmber,
                    modifier = Modifier.size(20.dp),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = strings.common.close,
                        tint = AppColors.WarningAmber,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
                    fadeIn(AppMotion.gentleFade(reduceMotion)),
                exit = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
                    fadeOut(AppMotion.gentleFade(reduceMotion)),
            ) {
                Column(
                    modifier = Modifier.padding(top = 8.dp, start = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    changes.take(5).forEach { ch ->
                        Text(
                            text = ch.summary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = Color(0xFF78350F),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineNoticeRow(message: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, CardShape16),
        shape = CardShape16,
        color = AppColors.Surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = AppColors.WarningAmber,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                color = AppColors.InkSecondary,
            )
            TextButton(onClick = onRetry) {
                Text(LocalAppStrings.current.common.retry, color = AppColors.BrandRed, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AppUpdateBannerCard(
    update: AppUpdateInfo,
    downloadProgress: Int?,
    downloaded: DownloadedUpdateResult?,
    onDownload: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenGitHub: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val hs = strings.home
    val primaryInteraction = remember { MutableInteractionSource() }
    val secondaryInteraction = remember { MutableInteractionSource() }
    val isDownloading = downloadProgress != null
    val hasDirectApk = !update.apkDownloadUrl.isNullOrBlank()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, CardShape20),
        shape = CardShape20,
        color = AppColors.Surface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.BrandRedSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = AppColors.BrandRed,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hs.updateAvailableTitle.fmt("version" to update.versionName),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            isDownloading -> hs.updateDownloadingSubtitle.fmt("percent" to (downloadProgress ?: 0))
                            downloaded != null -> hs.updateSavedSubtitle.fmt("file" to downloaded.displayName)
                            else -> hs.updateReadySubtitle
                        },
                        fontSize = 12.sp,
                        color = AppColors.InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isDownloading) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.common.close,
                            tint = AppColors.InkTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { (downloadProgress ?: 0).coerceIn(0, 100) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = AppColors.BrandRed,
                    trackColor = AppColors.BrandRedSoft,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            when {
                                downloaded != null -> onOpenDownloads()
                                hasDirectApk -> onDownload()
                                else -> onOpenGitHub()
                            }
                        },
                        interactionSource = primaryInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .bouncyPress(primaryInteraction),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppColors.BrandRed,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = when {
                                downloaded != null -> Icons.Rounded.FolderOpen
                                hasDirectApk -> Icons.Rounded.Download
                                else -> Icons.AutoMirrored.Rounded.OpenInNew
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                downloaded != null -> hs.openDownloadsButton
                                hasDirectApk -> hs.downloadUpdateButton
                                else -> hs.viewReleaseButton
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenGitHub,
                        interactionSource = secondaryInteraction,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .bouncyPress(secondaryInteraction),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                    ) {
                        Text(
                            text = strings.common.github,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyScheduleCard(
    hasLocations: Boolean,
    onAddLocation: () -> Unit,
    onSyncNow: () -> Unit,
) {
    val hs = LocalAppStrings.current.home
    val btnInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, CardShape20),
        shape = CardShape20,
        color = AppColors.Surface,
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (hasLocations) hs.emptyWithLocationsTitle else hs.emptyNoLocationsTitle,
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.InkPrimary,
            )
            Text(
                text = if (hasLocations) hs.emptyWithLocationsBody else hs.emptyNoLocationsBody,
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.InkSecondary,
            )
            Button(
                onClick = if (hasLocations) onSyncNow else onAddLocation,
                interactionSource = btnInteraction,
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .bouncyPress(btnInteraction),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.BrandRed,
                    contentColor = Color.White,
                ),
            ) {
                Icon(
                    imageVector = if (hasLocations) Icons.Rounded.Refresh else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasLocations) hs.emptyWithLocationsCta else hs.emptyNoLocationsCta,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
