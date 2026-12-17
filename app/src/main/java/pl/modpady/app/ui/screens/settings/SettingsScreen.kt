package pl.modpady.app.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.BuildConfig
import pl.modpady.app.R
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.data.remote.GitHubUpdateChecker
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.pdf.GeneratedPdfResult
import pl.modpady.app.pdf.PdfExportOptions
import pl.modpady.app.ui.components.CalendarAccountRow
import pl.modpady.app.ui.components.LocationEditorSheet
import pl.modpady.app.ui.components.MOdpadyWordmark
import pl.modpady.app.ui.components.PdfCreatorSheet
import pl.modpady.app.ui.components.PrimaryActionButton
import pl.modpady.app.ui.components.SegmentItem
import pl.modpady.app.ui.components.SquircleIconTile
import pl.modpady.app.ui.components.SpringSegmentedControl
import pl.modpady.app.ui.components.SubtleOutlineButton
import pl.modpady.app.ui.components.TintedActionButton
import pl.modpady.app.ui.components.AppBrandMark
import pl.modpady.app.i18n.fmt
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.bouncyPress
import pl.modpady.app.ui.theme.rememberAppHaptics
import pl.modpady.app.ui.viewmodel.MainUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onBack: () -> Unit,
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
    onDeleteLocation: (String, String) -> Unit,
    onUpdatePrefs: ((AppPreferences) -> AppPreferences) -> Unit,
    onRefreshDeviceCalendars: () -> Unit,
    onSelectCalendarManually: (DeviceCalendarInfo, Boolean) -> Unit,
    onDisconnectCalendar: () -> Unit,
    onForceCalendarResync: () -> Unit,
    onPurgeAllCalendarEvents: (Boolean) -> Unit,
    onGeneratePdf: suspend (PdfExportOptions) -> GeneratedPdfResult?,
    onNotify: (String) -> Unit,
    onExportIcs: () -> Unit,
    onSyncNow: () -> Unit,
    onSendTestNotification: () -> Unit,
    onCheckForUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onExportBackup: ((String) -> Unit) -> Unit,
    onExportBackupToUri: (Uri) -> Unit,
    onImportBackupFromUri: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val ss = strings.settings
    val haptics = rememberAppHaptics()
    val prefs = state.preferences

    var editingLocation by remember { mutableStateOf<LocationModel?>(null) }
    var showAddLocation by remember { mutableStateOf(false) }
    var deletingLocation by remember { mutableStateOf<LocationModel?>(null) }
    var showPdfCreator by remember { mutableStateOf(false) }

    // Calendar switch and purge dialogs
    var switchingTargetCalendar by remember { mutableStateOf<DeviceCalendarInfo?>(null) }
    var showPurgeDialog by remember { mutableStateOf(false) }
    var purgeDisableSyncChecked by remember { mutableStateOf(true) }
    var pendingPurgeAfterPerm by remember { mutableStateOf(false) }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportBackupToUri(uri)
    }

    val backupOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportBackupFromUri(uri)
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onSendTestNotification()
    }

    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { res ->
        val granted = res.values.all { it }
        if (granted) {
            onRefreshDeviceCalendars()
            if (pendingPurgeAfterPerm) {
                pendingPurgeAfterPerm = false
                purgeDisableSyncChecked = true
                showPurgeDialog = true
            }
        } else {
            pendingPurgeAfterPerm = false
        }
    }

    val isCalendarConnected = state.hasCalendarPermission &&
        prefs.calendarSyncEnabled &&
        prefs.selectedCalendarId != null

    val multipleCalendarProviders = remember(state.deviceCalendars) {
        state.deviceCalendars.map { it.providerShort }.distinct().size > 1
    }

    val itemFade = AppMotion.gentleFade<Float>(reduceMotion)
    val itemPlacement = AppMotion.spatialIntOffset(reduceMotion)
    val expandSpec = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeIn(AppMotion.gentleFade(reduceMotion))
    val shrinkSpec = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeOut(AppMotion.gentleFade(reduceMotion))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background),
    ) {
        // Clean porcelain header bar
        Column(modifier = Modifier.fillMaxWidth().background(AppColors.Surface)) {
            Spacer(Modifier.statusBarsPadding())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AppColors.Background)
                        .border(0.5.dp, AppColors.Hairline, CircleShape)
                        .bouncyClickable(pressedScale = 0.93f, hapticTick = true, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.common.back,
                        tint = AppColors.InkPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Text(
                    text = ss.screenTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkPrimary,
                )
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(AppColors.Hairline))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. KALENDARZ GOOGLE (strict opt-in, safe account switch, bulletproof purge)
            item(key = "sec_calendar") {
                val statusSubtitle = if (isCalendarConnected) {
                    val account = prefs.selectedCalendarAccount.ifBlank { prefs.selectedCalendarName }
                    val syncedPart = if (prefs.lastCalendarSyncedCount > 0) {
                        ss.calendarSyncedCount.fmt("events" to PolishDateFormatter.formatPluralEvents(prefs.lastCalendarSyncedCount))
                    } else {
                        ss.calendarReadyToSync
                    }
                    "${ss.calendarConnectedAccount.fmt("account" to account)}\n$syncedPart"
                } else {
                    ss.calendarDisconnected
                }

                SettingsCard(
                    title = ss.calendarTitle,
                    icon = Icons.Rounded.CalendarMonth,
                    iconTint = AppColors.TileBlueFg,
                    iconBg = AppColors.TileBlueBg,
                    subtitle = statusSubtitle,
                    subtitleColor = if (isCalendarConnected) AppColors.SuccessGreen else AppColors.InkSecondary,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    if (!state.hasCalendarPermission) {
                        PrimaryActionButton(
                            text = ss.calendarChooseAccountButton,
                            icon = Icons.Rounded.CalendarMonth,
                            containerColor = AppColors.BrandRed,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                pendingPurgeAfterPerm = false
                                calPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_CALENDAR,
                                        Manifest.permission.WRITE_CALENDAR,
                                    )
                                )
                            },
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = AppColors.InkTertiary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = ss.calendarChangeAccountLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.InkSecondary,
                            )
                        }

                        if (state.deviceCalendars.isEmpty()) {
                            Text(
                                text = ss.calendarNoneFound,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppColors.InkSecondary,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.deviceCalendars.forEach { cal ->
                                    val isSelected = isCalendarConnected && prefs.selectedCalendarId == cal.id
                                    CalendarAccountRow(
                                        calendar = cal,
                                        selected = isSelected,
                                        showProviderSubtitle = multipleCalendarProviders,
                                        onClick = {
                                            if (state.isCalendarBusy) return@CalendarAccountRow
                                            when {
                                                isSelected -> onDisconnectCalendar()
                                                isCalendarConnected -> {
                                                    switchingTargetCalendar = cal
                                                }
                                                else -> onSelectCalendarManually(cal, false)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = isCalendarConnected,
                            enter = expandSpec,
                            exit = shrinkSpec,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = ss.calendarPerFractionHint,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = AppColors.InkTertiary,
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PrimaryActionButton(
                                        text = ss.calendarSyncButton,
                                        painter = painterResource(R.drawable.ic_refresh_sleek),
                                        containerColor = AppColors.BrandRed,
                                        loading = state.isCalendarBusy,
                                        enabled = !state.isCalendarBusy,
                                        height = 46.dp,
                                        modifier = Modifier.weight(1.3f),
                                        onClick = onForceCalendarResync,
                                    )
                                    SubtleOutlineButton(
                                        text = ss.calendarDisconnectButton,
                                        enabled = !state.isCalendarBusy,
                                        modifier = Modifier.weight(0.9f),
                                        onClick = onDisconnectCalendar,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    // ALWAYS available safe purge action for all app-created events
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bouncyClickable(enabled = !state.isCalendarBusy, hapticTick = true) {
                                if (state.hasCalendarPermission) {
                                    purgeDisableSyncChecked = true
                                    showPurgeDialog = true
                                } else {
                                    pendingPurgeAfterPerm = true
                                    calPermLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_CALENDAR,
                                            Manifest.permission.WRITE_CALENDAR,
                                        )
                                    )
                                }
                            }
                            .clip(RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = AppColors.BrandRedSoft,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnimatedContent(
                                targetState = state.isCalendarBusy,
                                transitionSpec = {
                                    fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                                        fadeOut(AppMotion.gentleFade(reduceMotion, 120))
                                },
                                label = "purgeBtnState",
                            ) { busy ->
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = AppColors.BrandRed,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = null,
                                        tint = AppColors.BrandRed,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ss.calendarPurgeTitle,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.BrandRed,
                                )
                                Text(
                                    text = ss.calendarPurgeSubtitle,
                                    fontSize = 12.sp,
                                    color = AppColors.InkSecondary,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TintedActionButton(
                            text = ss.pdfPrintButton,
                            painter = painterResource(R.drawable.ic_print_sleek),
                            containerColor = AppColors.BrandRedSoft,
                            contentColor = AppColors.BrandRed,
                            modifier = Modifier.weight(1f),
                            onClick = { showPdfCreator = true },
                        )
                        SubtleOutlineButton(
                            text = ss.icsExportButton,
                            icon = Icons.Rounded.Share,
                            modifier = Modifier.weight(1f),
                            onClick = onExportIcs,
                        )
                    }
                }
            }

            // 2. ADRESY
            item(key = "sec_addresses") {
                SettingsCard(
                    title = ss.addressesTitle,
                    icon = Icons.Rounded.LocationOn,
                    iconTint = AppColors.BrandRed,
                    iconBg = AppColors.BrandRedSoft,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    state.locations.forEachIndexed { idx, loc ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .bouncyClickable(pressedScale = 0.99f, hapticTick = true) {
                                    editingLocation = loc
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(loc.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = AppColors.InkPrimary)
                                Text(
                                    loc.fullAddressLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppColors.InkSecondary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.Background)
                                    .border(0.5.dp, AppColors.Hairline, CircleShape)
                                    .bouncyClickable(hapticTick = true) { editingLocation = loc },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = strings.common.edit,
                                    tint = AppColors.InkPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (state.locations.size > 1) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.BrandRedSoft)
                                        .bouncyClickable(hapticTick = true) { deletingLocation = loc },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = strings.common.delete,
                                        tint = AppColors.BrandRed,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    TintedActionButton(
                        text = strings.common.addAddress,
                        icon = Icons.Rounded.Add,
                        containerColor = AppColors.BrandRedSoft,
                        contentColor = AppColors.BrandRed,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showAddLocation = true },
                    )

                    AnimatedVisibility(
                        visible = state.locations.isNotEmpty(),
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = AppColors.BrandRed,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = ss.widgetSectionTitle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkPrimary,
                                )
                            }
                            if (state.locations.size > 1) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SelectChip(
                                        label = strings.common.all,
                                        selected = prefs.widgetLocationId == "all",
                                        onClick = { onUpdatePrefs { it.copy(widgetLocationId = "all") } },
                                    )
                                    state.locations.forEach { loc ->
                                        SelectChip(
                                            label = loc.name,
                                            selected = prefs.widgetLocationId == loc.id,
                                            onClick = { onUpdatePrefs { it.copy(widgetLocationId = loc.id) } },
                                        )
                                    }
                                }
                            }
                            Text(
                                text = ss.widgetDescription,
                                fontSize = 12.sp,
                                color = AppColors.InkTertiary,
                            )
                        }
                    }

                    val anyOnDemand = state.locations.flatMap { it.onDemandFractions }.distinct()
                    if (anyOnDemand.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                        Text(
                            text = ss.onDemandFootnote.fmt(
                                "fractions" to anyOnDemand.joinToString(", ") { it.displayName.lowercase() }
                            ),
                            fontSize = 12.sp,
                            color = AppColors.InkTertiary,
                        )
                    }
                }
            }

            // 2a. KOPIA ZAPASOWA (visible local JSON backup and restore)
            item(key = "sec_backup") {
                val hasBackup = prefs.lastBackupEpochMs > 0L
                val backupSubtitle = if (hasBackup) {
                    ss.backupLastSavedSubtitle.fmt("time" to PolishDateFormatter.formatCompactSyncTime(prefs.lastBackupEpochMs))
                } else {
                    ss.backupDefaultSubtitle
                }

                SettingsCard(
                    title = ss.backupTitle,
                    icon = Icons.Rounded.Backup,
                    iconTint = AppColors.SuccessGreen,
                    iconBg = AppColors.SuccessGreenSoft,
                    subtitle = backupSubtitle,
                    subtitleColor = if (hasBackup) AppColors.SuccessGreen else AppColors.InkSecondary,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.Background)
                            .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (hasBackup && prefs.lastBackupFileName.isNotBlank()) {
                                ss.backupFileLabel.fmt("file" to prefs.lastBackupFileName)
                            } else {
                                ss.backupAddressCountLabel.fmt("count" to state.locations.size)
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ss.backupDescription,
                            fontSize = 12.sp,
                            color = AppColors.InkSecondary,
                            lineHeight = 16.sp,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PrimaryActionButton(
                            text = ss.backupSaveButton,
                            icon = Icons.Rounded.Download,
                            containerColor = AppColors.BrandRed,
                            loading = state.isBackupBusy,
                            enabled = !state.isBackupBusy,
                            height = 46.dp,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onExportBackup { suggestedName ->
                                    backupCreateLauncher.launch(suggestedName)
                                }
                            },
                        )
                        SubtleOutlineButton(
                            text = ss.backupRestoreButton,
                            icon = Icons.Rounded.Restore,
                            enabled = !state.isBackupBusy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                backupOpenLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        )
                    }
                }
            }

            // 2b. CZYTELNOŚĆ / ROZMIAR TEKSTU W APLIKACJI
            item(key = "sec_text_scale") {
                val scaleItems = remember(ss) {
                    listOf(
                        SegmentItem("normal", ss.textScaleStandard),
                        SegmentItem("large", ss.textScaleLarge),
                        SegmentItem("extra_large", ss.textScaleExtraLarge),
                    )
                }
                SettingsCard(
                    title = ss.textScaleTitle,
                    icon = Icons.Rounded.FormatSize,
                    iconTint = AppColors.TilePurpleFg,
                    iconBg = AppColors.TilePurpleBg,
                    subtitle = when (prefs.textScaleMode) {
                        "large" -> ss.textScaleLargeSubtitle
                        "extra_large" -> ss.textScaleExtraLargeSubtitle
                        else -> ss.textScaleStandardSubtitle
                    },
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    SpringSegmentedControl(
                        items = scaleItems,
                        selectedId = prefs.textScaleMode,
                        onSelect = { mode -> onUpdatePrefs { it.copy(textScaleMode = mode) } },
                    )
                }
            }

            // 2c. JĘZYK APLIKACJI (Polski, English, Українська, Türkçe)
            item(key = "sec_language") {
                val languageChoices = remember(ss) {
                    listOf(
                        "system" to ss.languageSystemOption,
                        "pl" to "Polski",
                        "en" to "English",
                        "uk" to "Українська",
                        "tr" to "Türkçe",
                    )
                }
                val activeLanguageName = remember(prefs.appLanguage, languageChoices) {
                    languageChoices.firstOrNull { it.first == prefs.appLanguage }?.second ?: strings.meta.languageName
                }
                SettingsCard(
                    title = ss.languageTitle,
                    icon = Icons.Rounded.Language,
                    iconTint = AppColors.TileBlueFg,
                    iconBg = AppColors.TileBlueBg,
                    subtitle = if (prefs.appLanguage == "system") {
                        ss.languageSubtitleSystem
                    } else {
                        ss.languageSubtitleManual.fmt("language" to activeLanguageName)
                    },
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        languageChoices.forEach { (code, label) ->
                            SelectChip(
                                label = label,
                                selected = prefs.appLanguage == code,
                                onClick = { onUpdatePrefs { it.copy(appLanguage = code) } },
                            )
                        }
                    }
                }
            }

            // 3. POWIADOMIENIA
            item(key = "sec_notifications") {
                SettingsCard(
                    title = ss.notificationsTitle,
                    icon = Icons.Rounded.Notifications,
                    iconTint = AppColors.TileAmberFg,
                    iconBg = AppColors.TileAmberBg,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    SettingsSwitchRow(
                        title = ss.eveningReminderTitle.fmt("hour" to "%02d".format(prefs.eveningReminderHour)),
                        subtitle = ss.eveningReminderSubtitle,
                        checked = prefs.eveningReminderEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(eveningReminderEnabled = enabled) } },
                    )

                    AnimatedVisibility(
                        visible = prefs.eveningReminderEnabled,
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = AppColors.InkTertiary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = ss.eveningHourLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.InkSecondary,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(17, 18, 19, 20, 21, 22).forEach { hr ->
                                    SelectChip(
                                        label = "%02d:00".format(hr),
                                        selected = prefs.eveningReminderHour == hr,
                                        onClick = {
                                            onUpdatePrefs { it.copy(eveningReminderHour = hr, eveningReminderMinute = 0) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    SettingsSwitchRow(
                        title = ss.morningReminderTitle.fmt("hour" to "%02d".format(prefs.morningReminderHour)),
                        subtitle = ss.morningReminderSubtitle,
                        checked = prefs.morningReminderEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(morningReminderEnabled = enabled) } },
                    )

                    AnimatedVisibility(
                        visible = prefs.morningReminderEnabled,
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = AppColors.InkTertiary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = ss.morningHourLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.InkSecondary,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(6, 7, 8, 9).forEach { hr ->
                                    SelectChip(
                                        label = "%02d:00".format(hr),
                                        selected = prefs.morningReminderHour == hr,
                                        onClick = {
                                            onUpdatePrefs { it.copy(morningReminderHour = hr, morningReminderMinute = 0) }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    SettingsSwitchRow(
                        title = ss.scheduleChangesSwitchTitle,
                        subtitle = ss.scheduleChangesSwitchSubtitle,
                        checked = prefs.changeAlertsEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(changeAlertsEnabled = enabled) } },
                    )

                    SettingsSwitchRow(
                        title = ss.syncProgressSwitchTitle,
                        subtitle = ss.syncProgressSwitchSubtitle,
                        checked = prefs.syncNotificationsEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(syncNotificationsEnabled = enabled) } },
                    )

                    SubtleOutlineButton(
                        text = ss.sendTestNotificationButton,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onSendTestNotification()
                            }
                        },
                    )
                }
            }

            // 4. SYNCHRONIZACJA HARMONOGRAMU
            item(key = "sec_sync") {
                SettingsCard(
                    title = ss.syncCardTitle,
                    icon = Icons.Rounded.History,
                    iconTint = AppColors.TileTealFg,
                    iconBg = AppColors.TileTealBg,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = AppColors.InkTertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(ss.syncFrequencyLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AppColors.InkSecondary)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(12 to ss.syncEvery12h, 24 to ss.syncDaily, 48 to ss.syncEvery2d).forEach { (h, label) ->
                            SelectChip(
                                label = label,
                                selected = prefs.syncIntervalHours == h,
                                onClick = { onUpdatePrefs { it.copy(syncIntervalHours = h) } },
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = ss.syncMonthBoundaryTitle,
                        subtitle = ss.syncMonthBoundarySubtitle,
                        checked = prefs.monthBoundaryExtraSync,
                        onCheckedChange = { v -> onUpdatePrefs { it.copy(monthBoundaryExtraSync = v) } },
                    )

                    TintedActionButton(
                        text = ss.syncNowButton,
                        painter = painterResource(R.drawable.ic_refresh_sleek),
                        containerColor = AppColors.TileTealBg,
                        contentColor = AppColors.TileTealFg,
                        loading = state.syncProgress.isSyncing,
                        enabled = !state.syncProgress.isSyncing,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onSyncNow,
                    )

                    if (state.recentChanges.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                        Text(ss.changeHistoryTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = AppColors.InkPrimary)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.recentChanges.take(6).forEach { ch ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AppColors.Background)
                                        .padding(10.dp),
                                ) {
                                    Text(ch.summary, fontSize = 13.sp, color = AppColors.InkPrimary)
                                    Text(
                                        PolishDateFormatter.formatCompactSyncTime(ch.detectedAtEpochMs),
                                        fontSize = 11.sp,
                                        color = AppColors.InkTertiary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. BATERIA
            item(key = "sec_battery") {
                SettingsCard(
                    title = ss.batteryTitle,
                    icon = Icons.Rounded.BatteryStd,
                    iconTint = AppColors.TileSlateFg,
                    iconBg = AppColors.TileSlateBg,
                    modifier = Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade),
                ) {
                    Text(
                        text = ss.batteryDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.InkSecondary,
                    )
                    SubtleOutlineButton(
                        text = ss.batteryOpenSettingsButton,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        },
                    )
                }
            }

            // 6. O APLIKACJI I AKTUALIZACJE
            item(key = "sec_about") {
                val checkInteraction = remember { MutableInteractionSource() }
                val ghInteraction = remember { MutableInteractionSource() }
                val upd = state.availableUpdate
                val isDownloading = state.updateDownloadProgress != null
                val downloaded = state.downloadedUpdate

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFade)
                        .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = AppColors.Surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            AppBrandMark(size = 38.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                MOdpadyWordmark(
                                    fontSize = 18.sp,
                                )
                                Text(
                                    text = ss.aboutVersionLine.fmt("version" to BuildConfig.VERSION_NAME),
                                    fontSize = 13.sp,
                                    color = AppColors.InkSecondary,
                                )
                                Text(
                                    text = ss.aboutCoverageLine,
                                    fontSize = 12.sp,
                                    color = AppColors.InkTertiary,
                                )
                            }
                        }

                        if (upd != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AppColors.BrandRedSoft)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdate,
                                        contentDescription = null,
                                        tint = AppColors.BrandRed,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = when {
                                            isDownloading -> ss.aboutDownloadingUpdate.fmt(
                                                "version" to upd.versionName,
                                                "percent" to (state.updateDownloadProgress ?: 0),
                                            )
                                            downloaded != null -> ss.aboutDownloadedUpdate.fmt("file" to downloaded.displayName)
                                            else -> ss.aboutAvailableUpdate.fmt("version" to upd.versionName)
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.BrandRed,
                                    )
                                }
                                if (isDownloading) {
                                    LinearProgressIndicator(
                                        progress = { (state.updateDownloadProgress ?: 0).coerceIn(0, 100) / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = AppColors.BrandRed,
                                        trackColor = AppColors.Surface,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (upd != null) {
                                Button(
                                    onClick = {
                                        haptics.tick()
                                        when {
                                            downloaded != null -> {
                                                runCatching {
                                                    context.startActivity(GitHubUpdateChecker.createOpenDownloadsIntent())
                                                }.onFailure {
                                                    onNotify(strings.snackbar.openDownloadsToInstallHint)
                                                }
                                            }
                                            !upd.apkDownloadUrl.isNullOrBlank() -> onDownloadUpdate()
                                            else -> runCatching {
                                                context.startActivity(GitHubUpdateChecker.createOpenReleasePageIntent(upd.releasePageUrl))
                                            }
                                        }
                                    },
                                    enabled = !isDownloading,
                                    interactionSource = checkInteraction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .bouncyPress(checkInteraction, enabled = !isDownloading),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AppColors.BrandRed,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = if (downloaded != null) Icons.Rounded.FolderOpen else Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (downloaded != null) {
                                            strings.home.openDownloadsButton
                                        } else {
                                            ss.aboutDownloadVersionButton.fmt("version" to upd.versionName)
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        haptics.tick()
                                        onCheckForUpdate()
                                    },
                                    enabled = !state.isCheckingUpdate,
                                    interactionSource = checkInteraction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .bouncyPress(checkInteraction, enabled = !state.isCheckingUpdate),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                                ) {
                                    if (state.isCheckingUpdate) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = AppColors.BrandRed,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdate,
                                            contentDescription = null,
                                            tint = AppColors.BrandRed,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = ss.aboutCheckUpdatesButton,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppColors.InkPrimary,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    haptics.tick()
                                    val url = upd?.releasePageUrl
                                        ?: "https://github.com/ancym0n/mOdpady/releases"
                                    runCatching {
                                        context.startActivity(GitHubUpdateChecker.createOpenReleasePageIntent(url))
                                    }
                                },
                                interactionSource = ghInteraction,
                                modifier = Modifier
                                    .heightIn(min = 46.dp)
                                    .bouncyPress(ghInteraction),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = AppColors.InkPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(5.dp))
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

            item { Spacer(Modifier.navigationBarsPadding().height(20.dp)) }
        }
    }

    // ---- DIALOGS ----

    // 1. Safe Calendar Account Switch Dialog
    switchingTargetCalendar?.let { targetCal ->
        AlertDialog(
            onDismissRequest = { switchingTargetCalendar = null },
            containerColor = AppColors.Surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = ss.dialogSwitchCalendarTitle,
                    color = AppColors.InkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = ss.dialogSwitchCalendarBody,
                    color = AppColors.InkSecondary,
                )
            },
            confirmButton = {
                val moveInteraction = remember { MutableInteractionSource() }
                val switchOnlyInteraction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onSelectCalendarManually(targetCal, true)
                            switchingTargetCalendar = null
                        },
                        interactionSource = moveInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .bouncyPress(moveInteraction),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppColors.BrandRed,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = ss.dialogSwitchMoveButton,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            haptics.tick()
                            onSelectCalendarManually(targetCal, false)
                            switchingTargetCalendar = null
                        },
                        interactionSource = switchOnlyInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .bouncyPress(switchOnlyInteraction),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                    ) {
                        Text(
                            text = ss.dialogSwitchOnlyButton,
                            color = AppColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(
                        onClick = { switchingTargetCalendar = null },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(strings.common.cancel, color = AppColors.InkSecondary, maxLines = 1)
                    }
                }
            },
        )
    }

    // 2. Bulletproof Purge Confirmation Dialog
    if (showPurgeDialog) {
        val confirmPurgeInteraction = remember { MutableInteractionSource() }
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            containerColor = AppColors.Surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = ss.dialogPurgeTitle,
                    color = AppColors.InkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = ss.dialogPurgeBody,
                        color = AppColors.InkSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.Background)
                            .clickable {
                                haptics.tick()
                                purgeDisableSyncChecked = !purgeDisableSyncChecked
                            }
                            .padding(end = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = purgeDisableSyncChecked,
                            onCheckedChange = {
                                haptics.tick()
                                purgeDisableSyncChecked = it
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = AppColors.BrandRed,
                                checkmarkColor = Color.White,
                            ),
                        )
                        Text(
                            text = ss.dialogPurgeDisableCheckbox,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = AppColors.InkPrimary,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.confirm()
                        showPurgeDialog = false
                        onPurgeAllCalendarEvents(purgeDisableSyncChecked)
                    },
                    interactionSource = confirmPurgeInteraction,
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .bouncyPress(confirmPurgeInteraction),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.BrandRed,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = ss.dialogPurgeConfirmButton,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPurgeDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(strings.common.cancel, color = AppColors.InkSecondary, maxLines = 1)
                }
            },
        )
    }

    // 3. Location Editor Sheet
    if (showAddLocation || editingLocation != null) {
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
                showAddLocation = false
                editingLocation = null
            },
            onSave = { name, street, pc, dist, official, apid, lat, lon ->
                val ed = editingLocation
                if (ed != null) {
                    onUpdateLocation(ed.id, name, street, pc, dist, official, apid, lat, lon)
                } else {
                    onAddLocation(name, street, pc, dist, official, apid, lat, lon)
                }
                showAddLocation = false
                editingLocation = null
            },
        )
    }

    // 4. PDF Creator Sheet
    if (showPdfCreator) {
        PdfCreatorSheet(
            locations = state.locations,
            pickups = state.pickups,
            onGeneratePdf = onGeneratePdf,
            onNotify = onNotify,
            onDismiss = { showPdfCreator = false },
        )
    }

    // 4. Delete Location Dialog
    deletingLocation?.let { loc ->
        val delInteraction = remember { MutableInteractionSource() }
        AlertDialog(
            onDismissRequest = { deletingLocation = null },
            containerColor = AppColors.Surface,
            shape = RoundedCornerShape(20.dp),
            title = { Text(ss.dialogDeleteLocationTitle.fmt("name" to loc.name), color = AppColors.InkPrimary) },
            text = { Text(ss.dialogDeleteLocationBody.fmt("street" to loc.streetAddress), color = AppColors.InkSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.confirm()
                        onDeleteLocation(loc.id, loc.name)
                        deletingLocation = null
                    },
                    interactionSource = delInteraction,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .bouncyPress(delInteraction),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.BrandRed,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(strings.common.delete, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingLocation = null }) {
                    Text(strings.common.cancel, color = AppColors.InkSecondary, maxLines = 1)
                }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    iconTint: Color = AppColors.BrandRed,
    iconBg: Color = AppColors.BrandRedSoft,
    subtitle: String? = null,
    subtitleColor: Color = AppColors.InkSecondary,
    content: @Composable () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(AppMotion.smoothIntSize(reduceMotion))
            .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = AppColors.Surface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                SquircleIconTile(
                    icon = icon,
                    tileSize = 34.dp,
                    tint = iconTint,
                    background = iconBg,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = AppColors.InkPrimary)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = AppTextStyle(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = subtitleColor,
                            ),
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = rememberAppHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = AppColors.InkPrimary)
            Text(subtitle, fontSize = 13.sp, color = AppColors.InkSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.tick()
                onCheckedChange(it)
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

@Composable
private fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val bgColor by animateColorAsState(
        targetValue = if (selected) AppColors.InkPrimary else AppColors.SurfaceSoft,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "chipBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else AppColors.InkPrimary,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "chipText",
    )

    Text(
        text = label,
        style = AppTextStyle(
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
        ),
        modifier = Modifier
            .bouncyClickable(hapticTick = true, onClick = onClick)
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}
