package pl.modpady.app.pdf

import pl.modpady.app.domain.model.FractionSegregationGuide
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

enum class PdfLayoutMode {
    /** Default: every selected address gets its own clean A4 sheet(s). */
    SEPARATE_PER_LOCATION,

    /** All selected addresses merged into one chronological timeline table. */
    CHRONOLOGICAL_COMBINED,
}

enum class PdfSortMode {
    /** Default: ordered chronologically from nearest pickup onward. */
    BY_DATE,

    /** Grouped by waste fraction with crisp vector icons. */
    BY_FRACTION,
}

enum class PdfTextScale {
    STANDARD,
    LARGE,
    EXTRA_LARGE;

    val shortLabel: String
        get() {
            val p = AppStringsRepository.current.pdf
            return when (this) {
                STANDARD -> p.scaleStandard
                LARGE -> p.scaleLarge
                EXTRA_LARGE -> p.scaleExtraLarge
            }
        }

    val description: String
        get() {
            val p = AppStringsRepository.current.pdf
            return when (this) {
                STANDARD -> p.scaleStandardDesc
                LARGE -> p.scaleLargeDesc
                EXTRA_LARGE -> p.scaleExtraLargeDesc
            }
        }
}

enum class PdfDateRange {
    NEXT_30_DAYS,
    CURRENT_AND_NEXT_MONTH,
    ALL_AVAILABLE;

    val label: String
        get() {
            val p = AppStringsRepository.current.pdf
            return when (this) {
                NEXT_30_DAYS -> p.rangeNext30Days
                CURRENT_AND_NEXT_MONTH -> p.rangeCurrentAndNextMonth
                ALL_AVAILABLE -> p.rangeAllAvailable
            }
        }
}

data class PdfExportOptions(
    val layoutMode: PdfLayoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
    val sortMode: PdfSortMode = PdfSortMode.BY_DATE,
    val textScale: PdfTextScale = PdfTextScale.STANDARD,
    val selectedLocationIds: Set<String> = emptySet(),
    val selectedFractions: Set<WasteFraction> = WasteFraction.entries.toSet(),
    val dateRange: PdfDateRange = PdfDateRange.ALL_AVAILABLE,
)

/**
 * Single verified weekday abbreviation source for PDF tables (`assets/i18n/<lang>.json`).
 */
object PdfWeekdayFormatter {
    private val defaultShort = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "Sb", "Nd")

    fun shortLabel(dayOfWeek: DayOfWeek): String {
        val list = AppStringsRepository.current.pdf.docWeekdaysShort
        return list.getOrNull(dayOfWeek.value - 1) ?: defaultShort[dayOfWeek.value - 1]
    }

    fun compactDateWithWeekday(date: LocalDate): String =
        "%02d.%02d (%s)".format(date.dayOfMonth, date.monthValue, shortLabel(date.dayOfWeek))
}

data class PdfDayRow(
    val date: LocalDate,
    val dayNumberText: String,
    val weekdayShort: String,
    val locationName: String?,
    val fractions: List<WasteFraction>,
    val estimatedFractionLines: Int,
)

data class PdfMonthBlock(
    val yearMonth: YearMonth,
    val headerTitle: String,
    val isContinuation: Boolean,
    val rows: List<PdfDayRow>,
)

data class PdfFractionDateCell(
    val date: LocalDate,
    val dateLabel: String,
    val locationName: String?,
)

data class PdfFractionBlock(
    val fraction: WasteFraction,
    val title: String,
    val containerHint: String,
    val isContinuation: Boolean,
    val cells: List<PdfFractionDateCell>,
    val subColumns: Int,
)

sealed interface PdfPageBody {
    /** 2-column Swiss editorial month layout (Standard scale, 1 address = 1 A4 page). */
    data class TwoColumnMonths(
        val leftColumn: List<PdfMonthBlock>,
        val rightColumn: List<PdfMonthBlock>,
        val rowHeightPt: Float,
    ) : PdfPageBody

    /** Spacious 1-column large-print month layout (Large / Extra-Large fridge readability). */
    data class SingleColumnMonths(
        val blocks: List<PdfMonthBlock>,
        val rowHeightPt: Float,
    ) : PdfPageBody

    /** 2-column (Standard) or 1-column (Large/Extra-Large) section grid grouped by waste fraction. */
    data class FractionSections(
        val leftColumn: List<PdfFractionBlock>,
        val rightColumn: List<PdfFractionBlock>,
        val cellRowHeightPt: Float,
        val isTwoColumn: Boolean,
    ) : PdfPageBody

    /** Compact or large-print unified chronological table (Data | Dzień | Adres | Frakcja). */
    data class CombinedTable(
        val blocks: List<PdfMonthBlock>,
        val rowHeightPt: Float,
    ) : PdfPageBody

    /** Clean empty state notice when selected filters yield 0 pickups. */
    data class EmptyNotice(
        val message: String,
    ) : PdfPageBody
}

data class PdfPageModel(
    val pageNumber: Int,
    val totalPages: Int,
    val locationId: String?,
    val textScale: PdfTextScale,
    val title: String,
    val addressLines: List<String>,
    val eyebrowLabel: String,
    val dateRangeText: String,
    val legendFractions: List<WasteFraction>,
    val body: PdfPageBody,
    val onDemandFooterNote: String?,
    val footerLeftText: String,
    val footerPageText: String,
    val isContinuation: Boolean,
) {
    /** Collects every user-visible text string rendered on this page for hygiene and pagination audits. */
    fun allVisibleTexts(): List<String> = buildList {
        add(title)
        addAll(addressLines)
        add(eyebrowLabel)
        if (dateRangeText.isNotBlank()) add(dateRangeText)
        legendFractions.forEach { add(it.displayName) }

        when (val b = body) {
            is PdfPageBody.TwoColumnMonths -> {
                (b.leftColumn + b.rightColumn).forEach { block ->
                    add(block.headerTitle)
                    block.rows.forEach { row ->
                        add(row.dayNumberText)
                        add(row.weekdayShort)
                        row.locationName?.let { add(it) }
                        row.fractions.forEach { add(it.displayName) }
                    }
                }
            }
            is PdfPageBody.SingleColumnMonths -> {
                b.blocks.forEach { block ->
                    add(block.headerTitle)
                    block.rows.forEach { row ->
                        add(row.dayNumberText)
                        add(row.weekdayShort)
                        row.locationName?.let { add(it) }
                        row.fractions.forEach { add(it.displayName) }
                    }
                }
            }
            is PdfPageBody.FractionSections -> {
                (b.leftColumn + b.rightColumn).forEach { block ->
                    add(block.title)
                    add(block.containerHint)
                    block.cells.forEach { cell ->
                        add(cell.dateLabel)
                        cell.locationName?.let { add(it) }
                    }
                }
            }
            is PdfPageBody.CombinedTable -> {
                val ps = AppStringsRepository.current.pdf
                add(ps.docColDate)
                add(ps.docColDay)
                add(ps.docColAddress)
                add(ps.docColFraction)
                b.blocks.forEach { block ->
                    add(block.headerTitle)
                    block.rows.forEach { row ->
                        add(row.dayNumberText)
                        add(row.weekdayShort)
                        row.locationName?.let { add(it) }
                        row.fractions.forEach { add(it.displayName) }
                    }
                }
            }
            is PdfPageBody.EmptyNotice -> add(b.message)
        }

        onDemandFooterNote?.let { add(it) }
        add(footerLeftText)
        add(footerPageText)
    }

    /** Convenience accessor returning all day rows rendered on this page in reading order. */
    fun allDayRows(): List<PdfDayRow> = when (val b = body) {
        is PdfPageBody.TwoColumnMonths -> (b.leftColumn + b.rightColumn).flatMap { it.rows }
        is PdfPageBody.SingleColumnMonths -> b.blocks.flatMap { it.rows }
        is PdfPageBody.CombinedTable -> b.blocks.flatMap { it.rows }
        is PdfPageBody.FractionSections -> emptyList()
        is PdfPageBody.EmptyNotice -> emptyList()
    }
}

data class PdfDocumentPlan(
    val pages: List<PdfPageModel>,
    val totalMatchingPickups: Int,
) {
    val pageCount: Int get() = pages.size
}

/**
 * Swiss editorial A4 layout and pagination engine for Warsaw waste schedules.
 * Supports 3 explicit print-size modes (Standard, Large, Extra Large) with vector fraction icons:
 * - Standard: 2-column A4 where 1 address with 25..40 pickups fits cleanly on 1 A4 page,
 * - Large: spacious 1-column print with big bold dates and large fraction icons for fridge reading,
 * - Extra Large: maximum print size legible from across the room without glasses.
 */
object PdfSchedulePlanner {

    private val POLISH_LOCALE = Locale("pl", "PL")

    const val PAGE_WIDTH_PT = 595f
    const val PAGE_HEIGHT_PT = 842f
    const val MARGIN_X_PT = 36f
    const val MARGIN_TOP_PT = 30f
    const val MARGIN_BOTTOM_PT = 30f
    const val COLUMN_GUTTER_PT = 24f

    const val CONTENT_WIDTH_PT = PAGE_WIDTH_PT - MARGIN_X_PT * 2f // 523 pt
    const val COLUMN_WIDTH_PT = (CONTENT_WIDTH_PT - COLUMN_GUTTER_PT) / 2f // 249.5 pt

    const val DEFAULT_BODY_HEIGHT_PT = 648f
    const val ON_DEMAND_RESERVE_PT = 20f

    const val MONTH_HEADER_HEIGHT_STANDARD_PT = 23f
    const val MONTH_HEADER_HEIGHT_LARGE_PT = 28f
    const val MONTH_HEADER_HEIGHT_XL_PT = 33f

    const val BLOCK_GAP_STANDARD_PT = 15f
    const val BLOCK_GAP_LARGE_PT = 16f
    const val BLOCK_GAP_XL_PT = 18f

    const val TABLE_HEADER_HEIGHT_STANDARD_PT = 20f
    const val TABLE_HEADER_HEIGHT_LARGE_PT = 24f
    const val TABLE_HEADER_HEIGHT_XL_PT = 27f

    private const val KEEP_TOGETHER_MAX_ROWS = 4
    private const val MIN_SPLIT_ROWS = 2

    private val TWO_COL_ROW_DENSITIES = listOf(24.5f, 22.5f, 21f)
    private val SINGLE_COL_LARGE_DENSITIES = listOf(32f, 30f, 28f)
    private val SINGLE_COL_XL_DENSITIES = listOf(41f, 38.5f, 36f)

    private val TABLE_STANDARD_DENSITIES = listOf(22f, 20.5f, 19.5f)
    private val TABLE_LARGE_DENSITIES = listOf(29f, 27f, 25.5f)
    private val TABLE_XL_DENSITIES = listOf(37f, 34.5f, 32.5f)

    private val FRACTION_STANDARD_DENSITIES = listOf(20.5f, 19f, 17.5f)
    private val FRACTION_LARGE_DENSITIES = listOf(27f, 25f, 23.5f)
    private val FRACTION_XL_DENSITIES = listOf(34f, 31.5f, 29.5f)

    fun dateRangeBounds(
        range: PdfDateRange,
        today: LocalDate = LocalDate.now(POLAND_ZONE),
    ): Pair<LocalDate, LocalDate?> = when (range) {
        PdfDateRange.NEXT_30_DAYS -> today to today.plusDays(30)
        PdfDateRange.CURRENT_AND_NEXT_MONTH -> {
            val endOfNextMonth = YearMonth.from(today).plusMonths(1).atEndOfMonth()
            today to endOfNextMonth
        }
        PdfDateRange.ALL_AVAILABLE -> today to null
    }

    fun monthHeaderHeightPt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> MONTH_HEADER_HEIGHT_STANDARD_PT
        PdfTextScale.LARGE -> MONTH_HEADER_HEIGHT_LARGE_PT
        PdfTextScale.EXTRA_LARGE -> MONTH_HEADER_HEIGHT_XL_PT
    }

    fun blockGapPt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> BLOCK_GAP_STANDARD_PT
        PdfTextScale.LARGE -> BLOCK_GAP_LARGE_PT
        PdfTextScale.EXTRA_LARGE -> BLOCK_GAP_XL_PT
    }

    fun extraFractionLinePt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> 17.5f
        PdfTextScale.LARGE -> 24f
        PdfTextScale.EXTRA_LARGE -> 30f
    }

    fun fractionHeaderHeightPt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> 28f
        PdfTextScale.LARGE -> 34f
        PdfTextScale.EXTRA_LARGE -> 40f
    }

    fun tableHeaderHeightPt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> TABLE_HEADER_HEIGHT_STANDARD_PT
        PdfTextScale.LARGE -> TABLE_HEADER_HEIGHT_LARGE_PT
        PdfTextScale.EXTRA_LARGE -> TABLE_HEADER_HEIGHT_XL_PT
    }

    fun tableMonthGapPt(scale: PdfTextScale): Float = when (scale) {
        PdfTextScale.STANDARD -> 10f
        PdfTextScale.LARGE -> 13f
        PdfTextScale.EXTRA_LARGE -> 15f
    }

    fun plan(
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        options: PdfExportOptions,
        today: LocalDate = LocalDate.now(POLAND_ZONE),
        bodyHeightPt: Float = DEFAULT_BODY_HEIGHT_PT,
    ): PdfDocumentPlan {
        val orderedLocations = locations
            .filter { it.enabled }
            .sortedBy { it.sortOrder }
            .let { enabled ->
                if (options.selectedLocationIds.isEmpty()) enabled
                else enabled.filter { it.id in options.selectedLocationIds }
            }

        val scale = options.textScale
        val allowedFractions = options.selectedFractions.ifEmpty { WasteFraction.entries.toSet() }
        val (fromDate, toDate) = dateRangeBounds(options.dateRange, today)
        val selectedLocIds = orderedLocations.map { it.id }.toSet()

        val filteredPickups = pickups.filter { p ->
            p.status == "active" &&
                p.locationId in selectedLocIds &&
                p.fraction in allowedFractions &&
                !p.pickupDate.isBefore(fromDate) &&
                (toDate == null || !p.pickupDate.isAfter(toDate))
        }

        val ps = AppStringsRepository.current.pdf
        val sourceName = when {
            orderedLocations.isEmpty() || orderedLocations.all { it.isWarsawProvider } -> ps.sourceWarsaw
            orderedLocations.all { it.addressPointId?.startsWith("wroclaw:") == true } -> ps.sourceWroclaw
            orderedLocations.all { it.addressPointId?.startsWith("eco:") == true } -> ps.sourceEco
            else -> ps.sourceMunicipal
        }
        val footerLeftText = ps.docFooterLeft.fmt(
            "source" to sourceName,
            "date" to PolishDateFormatter.numericDate(today),
        )
        val mastheadExtraPt = when (scale) {
            PdfTextScale.STANDARD -> 0f
            PdfTextScale.LARGE -> 14f
            PdfTextScale.EXTRA_LARGE -> 28f
        }
        val rawPages = mutableListOf<PdfPageModel>()

        when (options.layoutMode) {
            PdfLayoutMode.SEPARATE_PER_LOCATION -> {
                for (loc in orderedLocations) {
                    val locPickups = filteredPickups.filter { it.locationId == loc.id }
                    val legendFractions = locPickups.map { it.fraction }.distinct().sortedBy { it.sortRank }
                    val dateRangeText = formatDateRangeText(locPickups, fromDate, toDate)
                    val onDemandNote = formatOnDemandNote(loc.onDemandFractions)
                    val extraLegendPt = estimateExtraLegendHeightPt(legendFractions, scale)
                    val usableHeight = (
                        bodyHeightPt - mastheadExtraPt - extraLegendPt -
                            if (onDemandNote != null) ON_DEMAND_RESERVE_PT else 0f
                        ).coerceAtLeast(180f)

                    val bodies = if (locPickups.isEmpty()) {
                        listOf(PdfPageBody.EmptyNotice(ps.docEmptyNotice))
                    } else {
                        when (options.sortMode) {
                            PdfSortMode.BY_DATE -> {
                                val fractionBudget = when (scale) {
                                    PdfTextScale.STANDARD -> 185f
                                    PdfTextScale.LARGE -> 418f
                                    PdfTextScale.EXTRA_LARGE -> 400f
                                }
                                val blocks = buildMonthBlocks(
                                    pickups = locPickups,
                                    locationsById = mapOf(loc.id to loc),
                                    showLocationName = false,
                                    fractionWidthBudgetPt = fractionBudget,
                                    scale = scale,
                                )
                                if (scale == PdfTextScale.STANDARD) {
                                    paginateTwoColumnMonths(blocks, usableHeight, scale)
                                } else {
                                    paginateSingleColumnMonths(blocks, usableHeight, scale)
                                }
                            }
                            PdfSortMode.BY_FRACTION -> {
                                val blocks = buildFractionBlocks(
                                    pickups = locPickups,
                                    locationsById = mapOf(loc.id to loc),
                                    showLocationName = false,
                                    scale = scale,
                                )
                                paginateFractionSections(blocks, usableHeight, scale)
                            }
                        }
                    }

                    bodies.forEachIndexed { pageIdx, body ->
                        val isCont = pageIdx > 0
                        val isLastForLoc = pageIdx == bodies.lastIndex
                        rawPages.add(
                            PdfPageModel(
                                pageNumber = 0,
                                totalPages = 0,
                                locationId = loc.id,
                                textScale = scale,
                                title = loc.name,
                                addressLines = listOf(loc.fullAddressLine),
                                eyebrowLabel = if (isCont) ps.docEyebrowContinuation else ps.docEyebrow,
                                dateRangeText = dateRangeText,
                                legendFractions = legendFractions,
                                body = body,
                                onDemandFooterNote = if (isLastForLoc) onDemandNote else null,
                                footerLeftText = footerLeftText,
                                footerPageText = "",
                                isContinuation = isCont,
                            )
                        )
                    }
                }
            }

            PdfLayoutMode.CHRONOLOGICAL_COMBINED -> {
                val locById = orderedLocations.associateBy { it.id }
                val legendFractions = filteredPickups.map { it.fraction }.distinct().sortedBy { it.sortRank }
                val dateRangeText = formatDateRangeText(filteredPickups, fromDate, toDate)
                val allOnDemand = orderedLocations.flatMap { it.onDemandFractions }.distinct()
                val onDemandNote = formatOnDemandNote(allOnDemand)
                val addrLineStep = when (scale) {
                    PdfTextScale.STANDARD -> 13f
                    PdfTextScale.LARGE -> 15f
                    PdfTextScale.EXTRA_LARGE -> 17f
                }
                val extraAddressPt = (orderedLocations.size - 1).coerceAtLeast(0) * addrLineStep
                val extraLegendPt = estimateExtraLegendHeightPt(legendFractions, scale)
                val usableHeight = (
                    bodyHeightPt - mastheadExtraPt - extraAddressPt - extraLegendPt -
                        if (onDemandNote != null) ON_DEMAND_RESERVE_PT else 0f
                    ).coerceAtLeast(180f)

                val title = if (orderedLocations.size == 1) {
                    orderedLocations.first().name
                } else {
                    ps.docCombinedTitle
                }
                val addressLines = if (orderedLocations.size == 1) {
                    listOf(orderedLocations.first().fullAddressLine)
                } else {
                    orderedLocations.map { "${it.name}: ${it.fullAddressLine}" }
                }

                val bodies = if (filteredPickups.isEmpty()) {
                    listOf(PdfPageBody.EmptyNotice(ps.docEmptyNotice))
                } else {
                    when (options.sortMode) {
                        PdfSortMode.BY_DATE -> {
                            val isSingleLoc = orderedLocations.size <= 1
                            val fractionBudget = when {
                                isSingleLoc && scale == PdfTextScale.STANDARD -> 185f
                                isSingleLoc && scale == PdfTextScale.LARGE -> 418f
                                isSingleLoc -> 400f
                                scale == PdfTextScale.STANDARD -> 312f
                                scale == PdfTextScale.LARGE -> 285f
                                else -> 260f
                            }
                            val blocks = buildMonthBlocks(
                                pickups = filteredPickups,
                                locationsById = locById,
                                showLocationName = !isSingleLoc,
                                fractionWidthBudgetPt = fractionBudget,
                                scale = scale,
                            )
                            when {
                                isSingleLoc && scale == PdfTextScale.STANDARD ->
                                    paginateTwoColumnMonths(blocks, usableHeight, scale)
                                isSingleLoc ->
                                    paginateSingleColumnMonths(blocks, usableHeight, scale)
                                else ->
                                    paginateCombinedTable(blocks, usableHeight, scale)
                            }
                        }
                        PdfSortMode.BY_FRACTION -> {
                            val blocks = buildFractionBlocks(
                                pickups = filteredPickups,
                                locationsById = locById,
                                showLocationName = orderedLocations.size > 1,
                                scale = scale,
                            )
                            paginateFractionSections(blocks, usableHeight, scale)
                        }
                    }
                }

                bodies.forEachIndexed { pageIdx, body ->
                    val isCont = pageIdx > 0
                    val isLast = pageIdx == bodies.lastIndex
                    rawPages.add(
                        PdfPageModel(
                            pageNumber = 0,
                            totalPages = 0,
                            locationId = if (orderedLocations.size == 1) orderedLocations.first().id else null,
                            textScale = scale,
                            title = title,
                            addressLines = addressLines,
                            eyebrowLabel = if (isCont) ps.docEyebrowContinuation else ps.docEyebrow,
                            dateRangeText = dateRangeText,
                            legendFractions = legendFractions,
                            body = body,
                            onDemandFooterNote = if (isLast) onDemandNote else null,
                            footerLeftText = footerLeftText,
                            footerPageText = "",
                            isContinuation = isCont,
                        )
                    )
                }
            }
        }

        val total = rawPages.size
        val numbered = rawPages.mapIndexed { idx, page ->
            val num = idx + 1
            page.copy(
                pageNumber = num,
                totalPages = total,
                footerPageText = ps.docFooterPage.fmt("page" to num, "total" to total),
            )
        }
        return PdfDocumentPlan(
            pages = numbered,
            totalMatchingPickups = filteredPickups.size,
        )
    }

    private fun buildMonthBlocks(
        pickups: List<PickupEventModel>,
        locationsById: Map<String, LocationModel>,
        showLocationName: Boolean,
        fractionWidthBudgetPt: Float,
        scale: PdfTextScale,
    ): List<PdfMonthBlock> {
        val grouped = pickups
            .groupBy { it.pickupDate to it.locationId }
            .entries
            .sortedWith(
                compareBy<Map.Entry<Pair<LocalDate, String>, List<PickupEventModel>>> { it.key.first }
                    .thenBy { locationsById[it.key.second]?.sortOrder ?: 0 }
            )

        val rowsByMonth = linkedMapOf<YearMonth, MutableList<PdfDayRow>>()
        for ((key, list) in grouped) {
            val (date, locId) = key
            val ym = YearMonth.from(date)
            val sortedFractions = list.map { it.fraction }.distinct().sortedBy { it.sortRank }
            val lines = estimateFractionLines(sortedFractions, fractionWidthBudgetPt, scale)
            rowsByMonth.getOrPut(ym) { mutableListOf() }.add(
                PdfDayRow(
                    date = date,
                    dayNumberText = date.dayOfMonth.toString(),
                    weekdayShort = PdfWeekdayFormatter.shortLabel(date.dayOfWeek),
                    locationName = if (showLocationName) locationsById[locId]?.name else null,
                    fractions = sortedFractions,
                    estimatedFractionLines = lines,
                )
            )
        }

        return rowsByMonth.map { (ym, rows) ->
            PdfMonthBlock(
                yearMonth = ym,
                headerTitle = PolishDateFormatter.monthYearHeader(ym.year, ym.monthValue).uppercase(POLISH_LOCALE),
                isContinuation = false,
                rows = rows,
            )
        }
    }

    private fun buildFractionBlocks(
        pickups: List<PickupEventModel>,
        locationsById: Map<String, LocationModel>,
        showLocationName: Boolean,
        scale: PdfTextScale,
    ): List<PdfFractionBlock> {
        val byFraction = pickups
            .groupBy { it.fraction }
            .entries
            .sortedBy { it.key.sortRank }

        val subCols = when (scale) {
            PdfTextScale.STANDARD -> if (showLocationName) 2 else 3
            PdfTextScale.LARGE -> if (showLocationName) 2 else 3
            PdfTextScale.EXTRA_LARGE -> 2
        }
        return byFraction.map { (fraction, list) ->
            val ordered = list
                .distinctBy { it.pickupDate to it.locationId }
                .sortedWith(
                    compareBy<PickupEventModel> { it.pickupDate }
                        .thenBy { locationsById[it.locationId]?.sortOrder ?: 0 }
                )
            PdfFractionBlock(
                fraction = fraction,
                title = fraction.displayName,
                containerHint = FractionSegregationGuide.forFraction(fraction).containerLabel,
                isContinuation = false,
                cells = ordered.map { ev ->
                    PdfFractionDateCell(
                        date = ev.pickupDate,
                        dateLabel = PdfWeekdayFormatter.compactDateWithWeekday(ev.pickupDate),
                        locationName = if (showLocationName) locationsById[ev.locationId]?.name else null,
                    )
                },
                subColumns = subCols,
            )
        }
    }

    private fun paginateTwoColumnMonths(
        blocks: List<PdfMonthBlock>,
        maxColHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.TwoColumnMonths> {
        var bestResult: List<PdfPageBody.TwoColumnMonths>? = null
        var bestScore = Int.MAX_VALUE

        for (rowH in TWO_COL_ROW_DENSITIES) {
            val singlePage = tryBalanceSinglePageTwoCol(blocks, maxColHeightPt, rowH, scale)
            if (singlePage != null) {
                return listOf(singlePage)
            }
            val multiPage = layoutMultiPageTwoColMonths(blocks, maxColHeightPt, rowH, scale)
            val lastPageRows = multiPage.last().let { p ->
                (p.leftColumn + p.rightColumn).sumOf { it.rows.size }
            }
            val orphanPenalty = if (multiPage.size > 1 && lastPageRows <= 3) 1000 else 0
            val score = multiPage.size * 100 + orphanPenalty
            if (score < bestScore) {
                bestScore = score
                bestResult = multiPage
            }
        }
        return bestResult ?: layoutMultiPageTwoColMonths(blocks, maxColHeightPt, TWO_COL_ROW_DENSITIES.last(), scale)
    }

    private fun paginateSingleColumnMonths(
        blocks: List<PdfMonthBlock>,
        maxBodyHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.SingleColumnMonths> {
        val densities = if (scale == PdfTextScale.EXTRA_LARGE) SINGLE_COL_XL_DENSITIES else SINGLE_COL_LARGE_DENSITIES
        var best: List<PdfPageBody.SingleColumnMonths>? = null
        var bestScore = Int.MAX_VALUE

        for (rowH in densities) {
            val pages = layoutSingleColumnMonthPages(blocks, maxBodyHeightPt, rowH, scale)
            val lastRows = pages.last().blocks.sumOf { it.rows.size }
            val orphanPenalty = if (pages.size > 1 && lastRows <= 2) 1000 else 0
            val score = pages.size * 100 + orphanPenalty
            if (score < bestScore) {
                bestScore = score
                best = pages
            }
        }
        return best ?: layoutSingleColumnMonthPages(blocks, maxBodyHeightPt, densities.last(), scale)
    }

    private fun layoutSingleColumnMonthPages(
        blocks: List<PdfMonthBlock>,
        maxHeightPt: Float,
        rowHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.SingleColumnMonths> {
        val headerH = monthHeaderHeightPt(scale)
        val gapPt = blockGapPt(scale)
        val pages = mutableListOf<PdfPageBody.SingleColumnMonths>()
        var currentBlocks = mutableListOf<PdfMonthBlock>()
        var usedPt = 0f

        fun flushPage() {
            if (currentBlocks.isNotEmpty()) {
                pages.add(PdfPageBody.SingleColumnMonths(currentBlocks, rowHeightPt))
                currentBlocks = mutableListOf()
                usedPt = 0f
            }
        }

        val queue = ArrayDeque(blocks)
        while (queue.isNotEmpty()) {
            val block = queue.removeFirst()
            val gap = if (currentBlocks.isNotEmpty()) gapPt else 0f
            val blockH = headerH + block.rows.sumOf { rowHeight(it, rowHeightPt, scale).toDouble() }.toFloat()

            if (usedPt + gap + blockH <= maxHeightPt) {
                currentBlocks.add(block)
                usedPt += gap + blockH
                continue
            }

            if (block.rows.size <= KEEP_TOGETHER_MAX_ROWS && currentBlocks.isNotEmpty()) {
                flushPage()
                queue.addFirst(block)
                continue
            }

            val remainingPt = maxHeightPt - usedPt - gap - headerH
            val fitCount = countFittingRows(block.rows, remainingPt, rowHeightPt, scale)
            val leftover = block.rows.size - fitCount
            if (fitCount >= MIN_SPLIT_ROWS && leftover >= MIN_SPLIT_ROWS) {
                val head = block.copy(rows = block.rows.subList(0, fitCount))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(fitCount, block.rows.size),
                )
                currentBlocks.add(head)
                flushPage()
                queue.addFirst(tail)
            } else if (currentBlocks.isNotEmpty()) {
                flushPage()
                queue.addFirst(block)
            } else {
                val safeFit = fitCount.coerceAtLeast(1).coerceAtMost(block.rows.size - 1)
                val head = block.copy(rows = block.rows.subList(0, safeFit))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(safeFit, block.rows.size),
                )
                currentBlocks.add(head)
                flushPage()
                queue.addFirst(tail)
            }
        }
        flushPage()
        return pages
    }

    private fun tryBalanceSinglePageTwoCol(
        blocks: List<PdfMonthBlock>,
        maxColHeightPt: Float,
        rowHeightPt: Float,
        scale: PdfTextScale,
    ): PdfPageBody.TwoColumnMonths? {
        if (blocks.isEmpty()) return null

        if (blocks.size == 1) {
            val single = blocks.first()
            val h = monthBlockHeight(single, rowHeightPt, scale)
            if (h <= maxColHeightPt) {
                return PdfPageBody.TwoColumnMonths(
                    leftColumn = listOf(single),
                    rightColumn = emptyList(),
                    rowHeightPt = rowHeightPt,
                )
            }
            if (single.rows.size >= MIN_SPLIT_ROWS * 2) {
                val mid = (single.rows.size + 1) / 2
                val leftBlock = single.copy(rows = single.rows.subList(0, mid))
                val rightBlock = single.copy(
                    headerTitle = continuationHeader(single.headerTitle),
                    isContinuation = true,
                    rows = single.rows.subList(mid, single.rows.size),
                )
                if (monthBlockHeight(leftBlock, rowHeightPt, scale) <= maxColHeightPt &&
                    monthBlockHeight(rightBlock, rowHeightPt, scale) <= maxColHeightPt
                ) {
                    return PdfPageBody.TwoColumnMonths(
                        leftColumn = listOf(leftBlock),
                        rightColumn = listOf(rightBlock),
                        rowHeightPt = rowHeightPt,
                    )
                }
            }
            return null
        }

        var bestSplitIdx = -1
        var bestDiff = Float.MAX_VALUE
        for (splitIdx in 1..blocks.size) {
            val left = blocks.subList(0, splitIdx)
            val right = blocks.subList(splitIdx, blocks.size)
            val leftH = columnMonthsHeight(left, rowHeightPt, scale)
            val rightH = columnMonthsHeight(right, rowHeightPt, scale)
            if (leftH <= maxColHeightPt && rightH <= maxColHeightPt) {
                val diff = abs(leftH - rightH) + if (rightH > leftH) 6f else 0f
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestSplitIdx = splitIdx
                }
            }
        }
        if (bestSplitIdx != -1) {
            return PdfPageBody.TwoColumnMonths(
                leftColumn = blocks.subList(0, bestSplitIdx).toList(),
                rightColumn = blocks.subList(bestSplitIdx, blocks.size).toList(),
                rowHeightPt = rowHeightPt,
            )
        }

        val sequential = layoutMultiPageTwoColMonths(blocks, maxColHeightPt, rowHeightPt, scale)
        return if (sequential.size == 1) sequential.first() else null
    }

    private fun layoutMultiPageTwoColMonths(
        blocks: List<PdfMonthBlock>,
        maxColHeightPt: Float,
        rowHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.TwoColumnMonths> {
        val headerH = monthHeaderHeightPt(scale)
        val gapPt = blockGapPt(scale)
        val columns = mutableListOf<MutableList<PdfMonthBlock>>()
        var currentCol = mutableListOf<PdfMonthBlock>()
        var usedPt = 0f

        fun startNextColumn() {
            if (currentCol.isNotEmpty()) {
                columns.add(currentCol)
                currentCol = mutableListOf()
                usedPt = 0f
            }
        }

        val queue = ArrayDeque(blocks)
        while (queue.isNotEmpty()) {
            val block = queue.removeFirst()
            val gap = if (currentCol.isNotEmpty()) gapPt else 0f
            val fullHeight = monthBlockHeight(block, rowHeightPt, scale)

            if (usedPt + gap + fullHeight <= maxColHeightPt) {
                currentCol.add(block)
                usedPt += gap + fullHeight
                continue
            }

            if (block.rows.size <= KEEP_TOGETHER_MAX_ROWS) {
                if (currentCol.isNotEmpty()) startNextColumn()
                currentCol.add(block)
                usedPt += fullHeight
                continue
            }

            val remainingPt = maxColHeightPt - usedPt - gap - headerH
            val fitCount = countFittingRows(block.rows, remainingPt, rowHeightPt, scale)
            val leftover = block.rows.size - fitCount

            if (fitCount >= MIN_SPLIT_ROWS && leftover >= MIN_SPLIT_ROWS) {
                val head = block.copy(rows = block.rows.subList(0, fitCount))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(fitCount, block.rows.size),
                )
                currentCol.add(head)
                startNextColumn()
                queue.addFirst(tail)
            } else if (currentCol.isNotEmpty()) {
                startNextColumn()
                queue.addFirst(block)
            } else {
                val safeFit = fitCount.coerceAtLeast(1).coerceAtMost(block.rows.size - 1)
                val head = block.copy(rows = block.rows.subList(0, safeFit))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(safeFit, block.rows.size),
                )
                currentCol.add(head)
                startNextColumn()
                queue.addFirst(tail)
            }
        }
        if (currentCol.isNotEmpty()) columns.add(currentCol)

        val pages = mutableListOf<PdfPageBody.TwoColumnMonths>()
        var colIdx = 0
        while (colIdx < columns.size) {
            val left = columns[colIdx]
            val right = if (colIdx + 1 < columns.size) columns[colIdx + 1] else emptyList()
            pages.add(PdfPageBody.TwoColumnMonths(left, right, rowHeightPt))
            colIdx += 2
        }
        return pages
    }

    private fun paginateFractionSections(
        blocks: List<PdfFractionBlock>,
        maxColHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.FractionSections> {
        val isTwoCol = scale == PdfTextScale.STANDARD
        val densities = when (scale) {
            PdfTextScale.STANDARD -> FRACTION_STANDARD_DENSITIES
            PdfTextScale.LARGE -> FRACTION_LARGE_DENSITIES
            PdfTextScale.EXTRA_LARGE -> FRACTION_XL_DENSITIES
        }
        var bestResult: List<PdfPageBody.FractionSections>? = null
        var bestScore = Int.MAX_VALUE

        for (cellRowH in densities) {
            if (isTwoCol) {
                val single = tryBalanceSinglePageFractions(blocks, maxColHeightPt, cellRowH, scale)
                if (single != null) return listOf(single)
            }
            val multi = layoutMultiPageFractions(blocks, maxColHeightPt, cellRowH, scale, isTwoCol)
            val lastCount = multi.last().let { p -> (p.leftColumn + p.rightColumn).sumOf { it.cells.size } }
            val orphanPenalty = if (multi.size > 1 && lastCount <= 3) 1000 else 0
            val score = multi.size * 100 + orphanPenalty
            if (score < bestScore) {
                bestScore = score
                bestResult = multi
            }
        }
        return bestResult ?: layoutMultiPageFractions(blocks, maxColHeightPt, densities.last(), scale, isTwoCol)
    }

    private fun tryBalanceSinglePageFractions(
        blocks: List<PdfFractionBlock>,
        maxColHeightPt: Float,
        cellRowHeightPt: Float,
        scale: PdfTextScale,
    ): PdfPageBody.FractionSections? {
        if (blocks.isEmpty()) return null
        if (blocks.size == 1) {
            val h = fractionBlockHeight(blocks.first(), cellRowHeightPt, scale)
            return if (h <= maxColHeightPt) {
                PdfPageBody.FractionSections(blocks, emptyList(), cellRowHeightPt, isTwoColumn = true)
            } else null
        }

        var bestSplitIdx = -1
        var bestDiff = Float.MAX_VALUE
        for (splitIdx in 1..blocks.size) {
            val left = blocks.subList(0, splitIdx)
            val right = blocks.subList(splitIdx, blocks.size)
            val leftH = columnFractionsHeight(left, cellRowHeightPt, scale)
            val rightH = columnFractionsHeight(right, cellRowHeightPt, scale)
            if (leftH <= maxColHeightPt && rightH <= maxColHeightPt) {
                val diff = abs(leftH - rightH) + if (rightH > leftH) 6f else 0f
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestSplitIdx = splitIdx
                }
            }
        }
        return if (bestSplitIdx != -1) {
            PdfPageBody.FractionSections(
                leftColumn = blocks.subList(0, bestSplitIdx).toList(),
                rightColumn = blocks.subList(bestSplitIdx, blocks.size).toList(),
                cellRowHeightPt = cellRowHeightPt,
                isTwoColumn = true,
            )
        } else null
    }

    private fun layoutMultiPageFractions(
        blocks: List<PdfFractionBlock>,
        maxColHeightPt: Float,
        cellRowHeightPt: Float,
        scale: PdfTextScale,
        isTwoColumn: Boolean,
    ): List<PdfPageBody.FractionSections> {
        val gapPt = blockGapPt(scale)
        val headerH = fractionHeaderHeightPt(scale)
        val columns = mutableListOf<MutableList<PdfFractionBlock>>()
        var currentCol = mutableListOf<PdfFractionBlock>()
        var usedPt = 0f

        fun startNextColumn() {
            if (currentCol.isNotEmpty()) {
                columns.add(currentCol)
                currentCol = mutableListOf()
                usedPt = 0f
            }
        }

        val queue = ArrayDeque(blocks)
        while (queue.isNotEmpty()) {
            val block = queue.removeFirst()
            val gap = if (currentCol.isNotEmpty()) gapPt else 0f
            val fullH = fractionBlockHeight(block, cellRowHeightPt, scale)
            if (usedPt + gap + fullH <= maxColHeightPt) {
                currentCol.add(block)
                usedPt += gap + fullH
                continue
            }
            if (currentCol.isNotEmpty()) {
                startNextColumn()
                queue.addFirst(block)
                continue
            }
            val maxGridRows = ((maxColHeightPt - headerH - 6f) / cellRowHeightPt).toInt().coerceAtLeast(1)
            val fitCells = (maxGridRows * block.subColumns).coerceAtMost(block.cells.size - 1).coerceAtLeast(1)
            val head = block.copy(cells = block.cells.subList(0, fitCells))
            val tail = block.copy(
                title = continuationHeader(block.title),
                isContinuation = true,
                cells = block.cells.subList(fitCells, block.cells.size),
            )
            currentCol.add(head)
            startNextColumn()
            queue.addFirst(tail)
        }
        if (currentCol.isNotEmpty()) columns.add(currentCol)

        val pages = mutableListOf<PdfPageBody.FractionSections>()
        if (isTwoColumn) {
            var idx = 0
            while (idx < columns.size) {
                val left = columns[idx]
                val right = if (idx + 1 < columns.size) columns[idx + 1] else emptyList()
                pages.add(PdfPageBody.FractionSections(left, right, cellRowHeightPt, isTwoColumn = true))
                idx += 2
            }
        } else {
            for (col in columns) {
                pages.add(PdfPageBody.FractionSections(col, emptyList(), cellRowHeightPt, isTwoColumn = false))
            }
        }
        return pages
    }

    private fun paginateCombinedTable(
        blocks: List<PdfMonthBlock>,
        maxBodyHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.CombinedTable> {
        val usableTableHeight = (maxBodyHeightPt - tableHeaderHeightPt(scale)).coerceAtLeast(140f)
        val densities = when (scale) {
            PdfTextScale.STANDARD -> TABLE_STANDARD_DENSITIES
            PdfTextScale.LARGE -> TABLE_LARGE_DENSITIES
            PdfTextScale.EXTRA_LARGE -> TABLE_XL_DENSITIES
        }
        var best: List<PdfPageBody.CombinedTable>? = null
        var bestScore = Int.MAX_VALUE

        for (rowH in densities) {
            val result = layoutCombinedTablePages(blocks, usableTableHeight, rowH, scale)
            val lastRows = result.last().blocks.sumOf { it.rows.size }
            val orphanPenalty = if (result.size > 1 && lastRows <= 3) 1000 else 0
            val score = result.size * 100 + orphanPenalty
            if (score < bestScore) {
                bestScore = score
                best = result
            }
        }
        return best ?: layoutCombinedTablePages(blocks, usableTableHeight, densities.last(), scale)
    }

    private fun layoutCombinedTablePages(
        blocks: List<PdfMonthBlock>,
        maxHeightPt: Float,
        rowHeightPt: Float,
        scale: PdfTextScale,
    ): List<PdfPageBody.CombinedTable> {
        val monthHdrH = monthHeaderHeightPt(scale)
        val gapPt = tableMonthGapPt(scale)
        val pages = mutableListOf<PdfPageBody.CombinedTable>()
        var currentBlocks = mutableListOf<PdfMonthBlock>()
        var usedPt = 0f

        fun flushPage() {
            if (currentBlocks.isNotEmpty()) {
                pages.add(PdfPageBody.CombinedTable(currentBlocks, rowHeightPt))
                currentBlocks = mutableListOf()
                usedPt = 0f
            }
        }

        val queue = ArrayDeque(blocks)
        while (queue.isNotEmpty()) {
            val block = queue.removeFirst()
            val gap = if (currentBlocks.isNotEmpty()) gapPt else 0f
            val blockH = monthHdrH + block.rows.sumOf { rowHeight(it, rowHeightPt, scale).toDouble() }.toFloat()

            if (usedPt + gap + blockH <= maxHeightPt) {
                currentBlocks.add(block)
                usedPt += gap + blockH
                continue
            }

            if (block.rows.size <= KEEP_TOGETHER_MAX_ROWS && currentBlocks.isNotEmpty()) {
                flushPage()
                queue.addFirst(block)
                continue
            }

            val remainingPt = maxHeightPt - usedPt - gap - monthHdrH
            val fitCount = countFittingRows(block.rows, remainingPt, rowHeightPt, scale)
            val leftover = block.rows.size - fitCount
            if (fitCount >= MIN_SPLIT_ROWS && leftover >= MIN_SPLIT_ROWS) {
                val head = block.copy(rows = block.rows.subList(0, fitCount))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(fitCount, block.rows.size),
                )
                currentBlocks.add(head)
                flushPage()
                queue.addFirst(tail)
            } else if (currentBlocks.isNotEmpty()) {
                flushPage()
                queue.addFirst(block)
            } else {
                val safeFit = fitCount.coerceAtLeast(1).coerceAtMost(block.rows.size - 1)
                val head = block.copy(rows = block.rows.subList(0, safeFit))
                val tail = block.copy(
                    headerTitle = continuationHeader(block.headerTitle),
                    isContinuation = true,
                    rows = block.rows.subList(safeFit, block.rows.size),
                )
                currentBlocks.add(head)
                flushPage()
                queue.addFirst(tail)
            }
        }
        flushPage()
        return pages
    }

    internal fun rowHeight(row: PdfDayRow, baseRowHeightPt: Float, scale: PdfTextScale = PdfTextScale.STANDARD): Float =
        baseRowHeightPt + (row.estimatedFractionLines - 1).coerceAtLeast(0) * extraFractionLinePt(scale)

    private fun monthBlockHeight(block: PdfMonthBlock, baseRowHeightPt: Float, scale: PdfTextScale): Float =
        monthHeaderHeightPt(scale) + block.rows.sumOf { rowHeight(it, baseRowHeightPt, scale).toDouble() }.toFloat()

    private fun columnMonthsHeight(blocks: List<PdfMonthBlock>, baseRowHeightPt: Float, scale: PdfTextScale): Float {
        if (blocks.isEmpty()) return 0f
        val gap = blockGapPt(scale)
        var sum = 0f
        blocks.forEachIndexed { idx, block ->
            if (idx > 0) sum += gap
            sum += monthBlockHeight(block, baseRowHeightPt, scale)
        }
        return sum
    }

    private fun fractionBlockHeight(block: PdfFractionBlock, cellRowHeightPt: Float, scale: PdfTextScale): Float {
        val gridRows = ceil(block.cells.size.toDouble() / block.subColumns.toDouble()).toInt().coerceAtLeast(1)
        return fractionHeaderHeightPt(scale) + 5f + gridRows * cellRowHeightPt
    }

    private fun columnFractionsHeight(blocks: List<PdfFractionBlock>, cellRowHeightPt: Float, scale: PdfTextScale): Float {
        if (blocks.isEmpty()) return 0f
        val gap = blockGapPt(scale)
        var sum = 0f
        blocks.forEachIndexed { idx, block ->
            if (idx > 0) sum += gap
            sum += fractionBlockHeight(block, cellRowHeightPt, scale)
        }
        return sum
    }

    private fun countFittingRows(
        rows: List<PdfDayRow>,
        remainingPt: Float,
        baseRowHeightPt: Float,
        scale: PdfTextScale,
    ): Int {
        var used = 0f
        var count = 0
        for (row in rows) {
            val h = rowHeight(row, baseRowHeightPt, scale)
            if (used + h <= remainingPt) {
                used += h
                count++
            } else {
                break
            }
        }
        return count
    }

    private fun estimateFractionLines(
        fractions: List<WasteFraction>,
        maxWidthPt: Float,
        scale: PdfTextScale,
    ): Int {
        if (fractions.size <= 1) return 1
        val iconAndPad = when (scale) {
            PdfTextScale.STANDARD -> 23f
            PdfTextScale.LARGE -> 30f
            PdfTextScale.EXTRA_LARGE -> 36f
        }
        val charW = when (scale) {
            PdfTextScale.STANDARD -> 5.4f
            PdfTextScale.LARGE -> 7.0f
            PdfTextScale.EXTRA_LARGE -> 8.5f
        }
        val chipGap = when (scale) {
            PdfTextScale.STANDARD -> 5f
            PdfTextScale.LARGE -> 7f
            PdfTextScale.EXTRA_LARGE -> 8f
        }
        var curX = 0f
        var lines = 1
        for (fraction in fractions) {
            val estChipWidth = iconAndPad + fraction.displayName.length * charW
            if (curX > 0f && curX + estChipWidth > maxWidthPt) {
                lines++
                curX = estChipWidth + chipGap
            } else {
                curX += estChipWidth + chipGap
            }
        }
        return lines
    }

    private fun estimateExtraLegendHeightPt(fractions: List<WasteFraction>, scale: PdfTextScale): Float {
        if (fractions.isEmpty()) return 0f
        val perRowLimit = when (scale) {
            PdfTextScale.STANDARD -> 5
            PdfTextScale.LARGE -> 4
            PdfTextScale.EXTRA_LARGE -> 3
        }
        val extraRows = ((fractions.size - 1) / perRowLimit).coerceAtLeast(0)
        val rowStep = when (scale) {
            PdfTextScale.STANDARD -> 17f
            PdfTextScale.LARGE -> 21f
            PdfTextScale.EXTRA_LARGE -> 25f
        }
        return extraRows * rowStep
    }

    private fun continuationHeader(baseTitle: String): String {
        val suffix = AppStringsRepository.current.pdf.docContinuationSuffix
        return if (baseTitle.endsWith(suffix, ignoreCase = true)) baseTitle
        else "$baseTitle $suffix"
    }

    private fun formatDateRangeText(
        pickups: List<PickupEventModel>,
        fromDate: LocalDate,
        toDate: LocalDate?,
    ): String {
        val firstDate = pickups.minOfOrNull { it.pickupDate } ?: fromDate
        val lastDate = toDate ?: pickups.maxOfOrNull { it.pickupDate }
        return if (lastDate != null) {
            AppStringsRepository.current.pdf.docDateRangeTemplate.fmt(
                "from" to PolishDateFormatter.numericDate(firstDate),
                "to" to PolishDateFormatter.numericDate(lastDate),
            )
        } else {
            PolishDateFormatter.numericDate(fromDate)
        }
    }

    private fun formatOnDemandNote(onDemandFractions: List<WasteFraction>): String? {
        if (onDemandFractions.isEmpty()) return null
        val names = onDemandFractions
            .distinct()
            .sortedBy { it.sortRank }
            .joinToString(", ") { it.officialName.lowercase(POLISH_LOCALE) }
        return AppStringsRepository.current.pdf.docOnDemandNote.fmt("fractions" to names)
    }
}
