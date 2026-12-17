package pl.modpady.app.ui.components

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.modpady.app.R
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.pdf.GeneratedPdfResult
import pl.modpady.app.pdf.PdfDateRange
import pl.modpady.app.pdf.PdfExportOptions
import pl.modpady.app.pdf.PdfLayoutMode
import pl.modpady.app.pdf.PdfSchedulePlanner
import pl.modpady.app.pdf.PdfSortMode
import pl.modpady.app.pdf.PdfTextScale
import pl.modpady.app.pdf.SchedulePdfGenerator
import pl.modpady.app.i18n.fmt
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.rememberAppHaptics
import java.time.LocalDate

/**
 * Redesigned Apple-studio PDF Schedule Creator sheet:
 * - Live realistic A4 preview tray reacting dynamically to selected locations, fractions, layout & print scale
 * - Clean 2-card grouped controls with obsidian/porcelain hierarchy
 * - Single-focus morphing Action Dock (never stacks competing primary buttons)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PdfCreatorSheet(
    locations: List<LocationModel>,
    pickups: List<PickupEventModel>,
    onGeneratePdf: suspend (PdfExportOptions) -> GeneratedPdfResult?,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val ps = strings.pdf
    val sb = strings.snackbar
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now(POLAND_ZONE) }

    val enabledLocations = remember(locations) {
        locations.filter { it.enabled }.sortedBy { it.sortOrder }
    }
    val availableFractions = remember(pickups, today) {
        val active = pickups
            .filter { it.status == "active" && !it.pickupDate.isBefore(today) }
            .map { it.fraction }
            .distinct()
            .sortedBy { it.sortRank }
        active.ifEmpty {
            listOf(WasteFraction.ZM, WasteFraction.MT, WasteFraction.OP, WasteFraction.OS, WasteFraction.BK)
        }
    }

    var layoutMode by remember { mutableStateOf(PdfLayoutMode.SEPARATE_PER_LOCATION) }
    var sortMode by remember { mutableStateOf(PdfSortMode.BY_DATE) }
    var textScale by remember { mutableStateOf(PdfTextScale.STANDARD) }
    var dateRange by remember { mutableStateOf(PdfDateRange.ALL_AVAILABLE) }
    var selectedLocationIds by remember(enabledLocations) {
        mutableStateOf(enabledLocations.map { it.id }.toSet())
    }
    var selectedFractions by remember(availableFractions) {
        mutableStateOf(availableFractions.toSet())
    }

    var generating by remember { mutableStateOf(false) }
    var generatedResult by remember { mutableStateOf<GeneratedPdfResult?>(null) }
    var savingToPhone by remember { mutableStateOf(false) }
    var savedFileLabel by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()

    LaunchedEffect(generatedResult) {
        if (generatedResult != null) {
            delay(160)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { targetUri ->
        val res = generatedResult
        if (targetUri != null && res != null) {
            scope.launch {
                savingToPhone = true
                val ok = SchedulePdfGenerator.copyPdfToUri(context, res.file, targetUri)
                savingToPhone = false
                if (ok) {
                    savedFileLabel = ps.savedOnPhoneLabel
                    haptics.confirm()
                    onNotify(sb.pdfSavedOnPhone)
                } else {
                    onNotify(sb.pdfSaveFailed)
                }
            }
        }
    }

    fun invalidateGeneratedPdf() {
        generatedResult = null
        savedFileLabel = null
    }

    val options = remember(layoutMode, sortMode, textScale, selectedLocationIds, selectedFractions, dateRange) {
        PdfExportOptions(
            layoutMode = layoutMode,
            sortMode = sortMode,
            textScale = textScale,
            selectedLocationIds = selectedLocationIds,
            selectedFractions = selectedFractions,
            dateRange = dateRange,
        )
    }

    val previewPlan = remember(enabledLocations, pickups, options, today) {
        if (selectedLocationIds.isEmpty() || selectedFractions.isEmpty()) null
        else PdfSchedulePlanner.plan(enabledLocations, pickups, options, today)
    }

    val selectedLocationList = remember(enabledLocations, selectedLocationIds) {
        enabledLocations.filter { it.id in selectedLocationIds }
    }

    val layoutSegments = remember(ps) {
        listOf(
            SegmentItem(PdfLayoutMode.SEPARATE_PER_LOCATION.name, ps.layoutSeparate),
            SegmentItem(PdfLayoutMode.CHRONOLOGICAL_COMBINED.name, ps.layoutChronological),
        )
    }
    val sortSegments = remember(ps) {
        listOf(
            SegmentItem(PdfSortMode.BY_DATE.name, ps.sortByDate),
            SegmentItem(PdfSortMode.BY_FRACTION.name, ps.sortByFraction),
        )
    }
    val textScaleSegments = remember(ps) {
        listOf(
            SegmentItem(PdfTextScale.STANDARD.name, PdfTextScale.STANDARD.shortLabel),
            SegmentItem(PdfTextScale.LARGE.name, PdfTextScale.LARGE.shortLabel),
            SegmentItem(PdfTextScale.EXTRA_LARGE.name, PdfTextScale.EXTRA_LARGE.shortLabel),
        )
    }

    val expandSpec = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeIn(AppMotion.gentleFade(reduceMotion))
    val shrinkSpec = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeOut(AppMotion.gentleFade(reduceMotion))

    val canCreate = selectedLocationIds.isNotEmpty() &&
        selectedFractions.isNotEmpty() &&
        !generating

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Background,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .animateContentSize(AppMotion.smoothIntSize(reduceMotion))
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Clean editorial title header + live page count capsule
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SquircleIconTile(
                    painter = painterResource(R.drawable.ic_print_sleek),
                    tileSize = 40.dp,
                    tint = AppColors.BrandRed,
                    background = AppColors.BrandRedSoft,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ps.sheetTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = AppColors.InkPrimary,
                    )
                    Text(
                        text = when {
                            selectedLocationIds.isEmpty() -> ps.selectAtLeastOneAddress
                            selectedFractions.isEmpty() -> ps.selectAtLeastOneFraction
                            previewPlan != null ->
                                ps.subtitleTemplate.fmt(
                                    "pages" to PolishDateFormatter.formatPluralPages(previewPlan.pageCount),
                                    "events" to PolishDateFormatter.formatPluralEvents(previewPlan.totalMatchingPickups),
                                )
                            else -> ps.subtitleFallback
                        },
                        style = AppTextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkSecondary,
                        ),
                    )
                }
            }

            // 2. Live Studio A4 Preview Tray (reacts instantaneously to layout, sort, scale & fractions)
            LiveA4PreviewCard(
                headerTitle = when {
                    selectedLocationList.isEmpty() -> ps.previewSelectAddress
                    layoutMode == PdfLayoutMode.CHRONOLOGICAL_COMBINED && selectedLocationList.size > 1 ->
                        ps.previewAllAddresses.fmt("count" to selectedLocationList.size)
                    else -> selectedLocationList.first().name
                },
                headerSubtitle = when {
                    selectedLocationList.isEmpty() -> ""
                    layoutMode == PdfLayoutMode.CHRONOLOGICAL_COMBINED && selectedLocationList.size > 1 ->
                        selectedLocationList.joinToString(", ") { it.name }
                    else -> selectedLocationList.first().shortStreet
                },
                fractions = availableFractions.filter { it in selectedFractions },
                perLocation = layoutMode == PdfLayoutMode.SEPARATE_PER_LOCATION,
                byFraction = sortMode == PdfSortMode.BY_FRACTION,
                scaleLevel = when (textScale) {
                    PdfTextScale.STANDARD -> 0
                    PdfTextScale.LARGE -> 1
                    else -> 2
                },
                pageCount = previewPlan?.pageCount ?: 1,
            )

            // 3. Layout, sorting & print size grouped card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = AppColors.Surface,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ps.layoutSectionTitle,
                            style = AppTextStyle(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkSecondary,
                            ),
                        )
                        SpringSegmentedControl(
                            items = layoutSegments,
                            selectedId = layoutMode.name,
                            onSelect = { id ->
                                layoutMode = PdfLayoutMode.valueOf(id)
                                invalidateGeneratedPdf()
                            },
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ps.sortSectionTitle,
                            style = AppTextStyle(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkSecondary,
                            ),
                        )
                        SpringSegmentedControl(
                            items = sortSegments,
                            selectedId = sortMode.name,
                            onSelect = { id ->
                                sortMode = PdfSortMode.valueOf(id)
                                invalidateGeneratedPdf()
                            },
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ps.scaleSectionTitle,
                            style = AppTextStyle(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkSecondary,
                            ),
                        )
                        SpringSegmentedControl(
                            items = textScaleSegments,
                            selectedId = textScale.name,
                            onSelect = { id ->
                                textScale = PdfTextScale.valueOf(id)
                                invalidateGeneratedPdf()
                            },
                        )
                        Text(
                            text = textScale.description,
                            style = AppTextStyle(
                                fontSize = 12.sp,
                                color = AppColors.InkTertiary,
                            ),
                        )
                    }
                }
            }

            // 4. Addresses, fractions & date range grouped card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = AppColors.Surface,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (enabledLocations.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = ps.addressesSectionTitle,
                                style = AppTextStyle(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkSecondary,
                                ),
                            )
                            enabledLocations.forEachIndexed { idx, loc ->
                                if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                                val checked = loc.id in selectedLocationIds
                                PdfSelectableLocationRow(
                                    location = loc,
                                    selected = checked,
                                    onClick = {
                                        selectedLocationIds = if (checked) {
                                            selectedLocationIds - loc.id
                                        } else {
                                            selectedLocationIds + loc.id
                                        }
                                        invalidateGeneratedPdf()
                                    },
                                )
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = ps.fractionsSectionTitle,
                            style = AppTextStyle(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkSecondary,
                            ),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            availableFractions.forEach { frac ->
                                val selected = frac in selectedFractions
                                PdfFractionFilterPill(
                                    fraction = frac,
                                    selected = selected,
                                    onClick = {
                                        selectedFractions = if (selected) {
                                            selectedFractions - frac
                                        } else {
                                            selectedFractions + frac
                                        }
                                        invalidateGeneratedPdf()
                                    },
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = ps.periodSectionTitle,
                            style = AppTextStyle(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkSecondary,
                            ),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            PdfDateRange.entries.forEach { range ->
                                PdfRangeChip(
                                    label = range.label,
                                    selected = dateRange == range,
                                    onClick = {
                                        dateRange = range
                                        invalidateGeneratedPdf()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 5. Single-Focus Morphing Action Dock (Idle CTA -> Ready Save/Open/Share Dock)
            AnimatedContent(
                targetState = generatedResult,
                transitionSpec = {
                    fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                        fadeOut(AppMotion.gentleFade(reduceMotion, 130))
                },
                label = "pdfActionDockMorph",
            ) { res ->
                if (res == null) {
                    PrimaryActionButton(
                        text = ps.createPdfButton,
                        painter = painterResource(R.drawable.ic_print_sleek),
                        enabled = canCreate,
                        loading = generating,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                generating = true
                                savedFileLabel = null
                                val result = onGeneratePdf(options)
                                generating = false
                                if (result != null) {
                                    generatedResult = result
                                    haptics.confirm()
                                }
                            }
                        },
                    )
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(20.dp)),
                        shape = RoundedCornerShape(20.dp),
                        color = AppColors.Surface,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AppColors.SuccessGreenSoft)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = AppColors.SuccessGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = ps.readyBannerTitle.fmt("pages" to PolishDateFormatter.formatPluralPages(res.pageCount)),
                                    style = AppTextStyle(
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.SuccessGreen,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            PrimaryActionButton(
                                text = if (savedFileLabel != null) ps.savedInDownloadsButton else ps.saveToPhoneButton,
                                icon = if (savedFileLabel != null) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                containerColor = AppColors.SuccessGreen,
                                loading = savingToPhone,
                                enabled = !savingToPhone,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (savingToPhone) return@PrimaryActionButton
                                    val defaultName = SchedulePdfGenerator.defaultSavedFileName(today)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        scope.launch {
                                            savingToPhone = true
                                            val saved = SchedulePdfGenerator.savePdfToDownloads(
                                                context = context,
                                                sourceFile = res.file,
                                                suggestedFileName = defaultName,
                                            )
                                            savingToPhone = false
                                            if (saved != null) {
                                                savedFileLabel = ps.savedInFolderLabel.fmt(
                                                    "folder" to saved.folderLabel,
                                                    "file" to saved.displayName,
                                                )
                                                haptics.confirm()
                                                onNotify(
                                                    sb.pdfSavedInFolder.fmt(
                                                        "folder" to saved.folderLabel,
                                                        "file" to saved.displayName,
                                                    )
                                                )
                                            } else {
                                                saveDocumentLauncher.launch(defaultName)
                                            }
                                        }
                                    } else {
                                        saveDocumentLauncher.launch(defaultName)
                                    }
                                },
                            )

                            AnimatedVisibility(
                                visible = savedFileLabel != null,
                                enter = expandSpec,
                                exit = shrinkSpec,
                            ) {
                                savedFileLabel?.let { label ->
                                    Text(
                                        text = label,
                                        style = AppTextStyle(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = AppColors.SuccessGreen,
                                        ),
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TintedActionButton(
                                    text = strings.common.open,
                                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                    containerColor = AppColors.BrandRedSoft,
                                    contentColor = AppColors.BrandRed,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val ok = runCatching {
                                            context.startActivity(SchedulePdfGenerator.createViewIntent(res.contentUri))
                                        }.isSuccess
                                        if (!ok) onNotify(sb.pdfNoViewerApp)
                                    },
                                )
                                SubtleOutlineButton(
                                    text = strings.common.share,
                                    icon = Icons.Rounded.Share,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val share = SchedulePdfGenerator.createShareIntent(res.contentUri)
                                        runCatching {
                                            context.startActivity(Intent.createChooser(share, ps.shareChooserTitle))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Realistic miniature A4 studio preview card reacting live to layout, sort, scale & selected fractions. */
@Composable
private fun LiveA4PreviewCard(
    headerTitle: String,
    headerSubtitle: String,
    fractions: List<WasteFraction>,
    perLocation: Boolean,
    byFraction: Boolean,
    scaleLevel: Int,
    pageCount: Int,
) {
    val rowCount = when (scaleLevel) {
        0 -> 4
        1 -> 3
        else -> 2
    }
    val rowHeight = when (scaleLevel) {
        0 -> 7.dp
        1 -> 9.dp
        else -> 12.dp
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.SurfaceSoft)
            .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(18.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Miniature A4 sheet
        Column(
            modifier = Modifier
                .width(96.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.Surface)
                .border(0.5.dp, AppColors.BorderStrong, RoundedCornerShape(8.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // Warsaw Gold | Red hairline at top of A4 sheet
            Row(modifier = Modifier.fillMaxWidth().height(2.dp).clip(CircleShape)) {
                Box(Modifier.weight(1f).height(2.dp).background(AppColors.BrandAccent))
                Box(Modifier.weight(1f).height(2.dp).background(AppColors.BrandRed))
            }
            Text(
                text = headerTitle,
                style = AppTextStyle(
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkPrimary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Fraction color dots strip
            if (fractions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    fractions.take(6).forEach { frac ->
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(frac.indicatorHex)),
                        )
                    }
                }
            }
            // Live density rows reacting to scaleLevel and sortMode
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(rowCount) { idx ->
                    val fracColor = fractions.getOrNull(idx % fractions.size.coerceAtLeast(1))
                        ?.let { Color(it.indicatorHex) }
                        ?: AppColors.BorderStrong
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (byFraction) 7.dp else 5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (byFraction) fracColor else AppColors.SurfaceSoft),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(rowHeight)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (idx % 2 == 0) AppColors.Background else AppColors.SurfaceSoft),
                        )
                    }
                }
            }
        }

        // Clean studio metadata summary beside preview
        val ps = LocalAppStrings.current.pdf
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (perLocation) ps.previewSeparatePages else ps.previewCombinedList,
                style = AppTextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkPrimary,
                ),
                maxLines = 1,
            )
            if (headerSubtitle.isNotBlank()) {
                Text(
                    text = headerSubtitle,
                    style = AppTextStyle(
                        fontSize = 12.sp,
                        color = AppColors.InkSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AppColors.Surface)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = PolishDateFormatter.formatPluralPages(pageCount),
                        style = AppTextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.InkPrimary,
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AppColors.Surface)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (byFraction) ps.sortByFraction else ps.sortByDate,
                        style = AppTextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkSecondary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfSelectableLocationRow(
    location: LocationModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(pressedScale = 0.985f, hapticTick = true, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = location.name,
                style = AppTextStyle(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.InkPrimary,
                ),
            )
            Text(
                text = location.shortStreet,
                style = AppTextStyle(
                    fontSize = 12.5.sp,
                    color = AppColors.InkSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                (scaleIn(initialScale = 0.6f, animationSpec = AppMotion.snappySpring(reduceMotion)) +
                    fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                    (scaleOut(targetScale = 0.6f, animationSpec = AppMotion.snappySpring(reduceMotion)) +
                        fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
            },
            label = "pdfLocCheck",
        ) { isChecked ->
            if (isChecked) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = LocalAppStrings.current.common.selected,
                    tint = AppColors.InkPrimary,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, AppColors.BorderStrong, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun PdfFractionFilterPill(
    fraction: WasteFraction,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val indicator = Color(fraction.indicatorHex)
    val bg by animateColorAsState(
        targetValue = if (selected) Color(fraction.tagBgHex) else AppColors.Background,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "pdfFracBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color(fraction.tagTextHex) else AppColors.InkTertiary,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "pdfFracText",
    )

    Row(
        modifier = Modifier
            .bouncyClickable(pressedScale = 0.96f, hapticTick = true, onClick = onClick)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(start = 6.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FractionIconBadge(
            fraction = fraction,
            badgeSize = 18.dp,
            iconSize = 12.dp,
            containerColor = if (selected) indicator else AppColors.BorderStrong,
        )
        Text(
            text = fraction.shortName,
            style = AppTextStyle(
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
            ),
        )
    }
}

@Composable
private fun PdfRangeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) AppColors.InkPrimary else AppColors.SurfaceSoft,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "pdfRangeBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else AppColors.InkPrimary,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "pdfRangeText",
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
            .background(bg)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}
