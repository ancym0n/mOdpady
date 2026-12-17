package pl.modpady.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.WasteFraction
import java.time.DayOfWeek
import java.time.LocalDate

class PdfSchedulePlannerTest {

    private val dom = LocationModel(
        id = "loc-dom",
        name = "Dom",
        postalCode = "00-624",
        streetAddress = "Marszałkowska 1",
        district = "Śródmieście",
        sortOrder = 0,
        onDemandFractions = listOf(WasteFraction.OZ, WasteFraction.WG),
    )

    private val praca = LocationModel(
        id = "loc-praca",
        name = "Praca",
        postalCode = "00-950",
        streetAddress = "Plac Bankowy 3/5",
        district = "Śródmieście",
        sortOrder = 1,
    )

    private val dzialka = LocationModel(
        id = "loc-dzialka",
        name = "Działka",
        postalCode = "03-728",
        streetAddress = "Targowa 45",
        district = "Praga-Północ",
        sortOrder = 2,
    )

    /** Builds a realistic 4-month Warsaw 19115 pickup series (Nov..Feb) with exact date-row count. */
    private fun buildFourMonthSchedule(locationId: String, targetDateCount: Int): List<PickupEventModel> {
        val start = LocalDate.of(2026, 11, 25) // Wednesday (Śr)
        val fractionsCycle = listOf(
            listOf(WasteFraction.ZM),
            listOf(WasteFraction.BK),
            listOf(WasteFraction.MT, WasteFraction.OP),
            listOf(WasteFraction.ZM, WasteFraction.OS),
            listOf(WasteFraction.BK),
        )
        val out = mutableListOf<PickupEventModel>()
        var date = start
        var idSeq = 0
        for (i in 0 until targetDateCount) {
            val dayFractions = fractionsCycle[i % fractionsCycle.size]
            for (frac in dayFractions) {
                idSeq++
                out.add(
                    PickupEventModel(
                        id = "${locationId}_$idSeq",
                        locationId = locationId,
                        logicalKey = "${locationId}_${date}_${frac.code}",
                        fraction = frac,
                        pickupDate = date,
                    )
                )
            }
            date = date.plusDays(if (i % 3 == 0) 2 else 3)
        }
        return out
    }

    @Test
    fun singleAddressWith27DatesAcrossFourMonthsFitsExactlyOnOneA4PageAndTwoAddressesTakeTwoPages() {
        val today = LocalDate.of(2026, 11, 24)
        val domPickups = buildFourMonthSchedule(dom.id, targetDateCount = 27)
        val pracaPickups = buildFourMonthSchedule(praca.id, targetDateCount = 27)

        // 1 address with 27 dates -> strictly 1 clean A4 page!
        val singlePlan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = domPickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_DATE,
            ),
            today = today,
        )
        assertEquals("Expected 27 pickups across 4 months to fit on 1 A4 page", 1, singlePlan.pageCount)
        val p1 = singlePlan.pages.first()
        assertEquals(dom.id, p1.locationId)
        assertEquals("Dom", p1.title)
        assertEquals(listOf(dom.fullAddressLine), p1.addressLines)
        assertTrue(p1.body is PdfPageBody.TwoColumnMonths)
        val twoCol = p1.body as PdfPageBody.TwoColumnMonths
        assertTrue("Expected balanced 2-column layout with both columns populated", twoCol.leftColumn.isNotEmpty() && twoCol.rightColumn.isNotEmpty())
        assertEquals(27, p1.allDayRows().size)
        assertTrue(p1.onDemandFooterNote?.contains("Wywóz na zgłoszenie") == true)

        // 2 addresses with 27 dates each -> strictly 2 A4 pages (NOT 6)!
        val dualPlan = PdfSchedulePlanner.plan(
            locations = listOf(praca, dom), // deliberately unsorted input
            pickups = domPickups + pracaPickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_DATE,
            ),
            today = today,
        )
        assertEquals("Expected 2 addresses with 27 dates each to take strictly 2 A4 pages", 2, dualPlan.pageCount)
        assertEquals(dom.id, dualPlan.pages[0].locationId)
        assertEquals(1, dualPlan.pages[0].pageNumber)
        assertEquals(2, dualPlan.pages[0].totalPages)
        assertEquals(praca.id, dualPlan.pages[1].locationId)
        assertEquals(2, dualPlan.pages[1].pageNumber)
        assertEquals(2, dualPlan.pages[1].totalPages)
    }

    @Test
    fun noOrphanedTrailingPageFor30To35PickupsAndKeepTogetherProtectsShortMonths() {
        val today = LocalDate.of(2026, 11, 24)
        for (count in listOf(30, 32, 35, 40)) {
            val pickups = buildFourMonthSchedule(dom.id, targetDateCount = count)
            val plan = PdfSchedulePlanner.plan(
                locations = listOf(dom),
                pickups = pickups,
                options = PdfExportOptions(
                    layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                    sortMode = PdfSortMode.BY_DATE,
                ),
                today = today,
            )
            assertEquals("Expected $count dates to fit cleanly on 1 A4 page with zero orphan trailing page", 1, plan.pageCount)
        }

        // Verify short month (3 rows) is NEVER split across columns
        val shortAndLongPickups = buildList {
            // Short November (3 dates)
            listOf(25, 27, 30).forEachIndexed { i, day ->
                add(PickupEventModel("n$i", dom.id, "kn$i", WasteFraction.ZM, LocalDate.of(2026, 11, day)))
            }
            // Long December (16 dates)
            (1..16).forEach { idx ->
                add(PickupEventModel("d$idx", dom.id, "kd$idx", WasteFraction.BK, LocalDate.of(2026, 12, idx * 2 - 1)))
            }
            // Short January (3 dates)
            listOf(4, 11, 18).forEachIndexed { i, day ->
                add(PickupEventModel("j$i", dom.id, "kj$i", WasteFraction.OP, LocalDate.of(2027, 1, day)))
            }
        }
        val keepTogetherPlan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = shortAndLongPickups,
            options = PdfExportOptions(layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION),
            today = today,
            bodyHeightPt = 360f,
        )
        val allMonthBlocks = keepTogetherPlan.pages
            .map { it.body as PdfPageBody.TwoColumnMonths }
            .flatMap { it.leftColumn + it.rightColumn }
        val novBlocks = allMonthBlocks.filter { it.yearMonth.monthValue == 11 }
        val janBlocks = allMonthBlocks.filter { it.yearMonth.monthValue == 1 }
        assertEquals("Short November (3 rows) must stay unbroken", 1, novBlocks.size)
        assertEquals("Short January (3 rows) must stay unbroken", 1, janBlocks.size)
    }

    @Test
    fun continuationPagesAlwaysPreserveFullAddressAndNeverLeaveSingleRowOrphans() {
        val today = LocalDate.of(2026, 11, 1)
        val largeSchedule = buildFourMonthSchedule(dom.id, targetDateCount = 72)

        val plan = PdfSchedulePlanner.plan(
            locations = listOf(dom, praca),
            pickups = largeSchedule + listOf(
                PickupEventModel("p1", praca.id, "kp1", WasteFraction.BK, LocalDate.of(2026, 11, 10)),
            ),
            options = PdfExportOptions(layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION),
            today = today,
        )

        val domPages = plan.pages.filter { it.locationId == dom.id }
        val pracaPages = plan.pages.filter { it.locationId == praca.id }
        assertTrue("Expected 72-date schedule to span 2 pages", domPages.size >= 2)
        assertEquals(1, pracaPages.size)

        // Full street address MUST appear on continuation pages too
        domPages.forEach { page ->
            assertEquals(listOf(dom.fullAddressLine), page.addressLines)
            assertEquals("Dom", page.title)
        }
        assertFalse(domPages.first().isContinuation)
        assertTrue(domPages[1].isContinuation)
        assertTrue(
            "Last Dom page must not contain only 1..2 orphaned rows",
            domPages.last().allDayRows().size > 2,
        )
        assertEquals(domPages.maxOf { it.pageNumber } + 1, pracaPages.first().pageNumber)
    }

    @Test
    fun everyPageContainsPageNumberFooterStrictlyOnceWithZeroDuplicateSummaryCounts() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = buildFourMonthSchedule(dom.id, 27) + buildFourMonthSchedule(praca.id, 27)

        for (layout in PdfLayoutMode.entries) {
            for (sort in PdfSortMode.entries) {
                for (scale in PdfTextScale.entries) {
                    val plan = PdfSchedulePlanner.plan(
                        locations = listOf(dom, praca),
                        pickups = pickups,
                        options = PdfExportOptions(layoutMode = layout, sortMode = sort, textScale = scale),
                        today = today,
                    )
                    assertTrue(plan.pageCount >= 1)
                    for (page in plan.pages) {
                        val expectedLabel = "Strona ${page.pageNumber} z ${page.totalPages}"
                        assertEquals(expectedLabel, page.footerPageText)

                        val visibleTexts = page.allVisibleTexts()
                        val pageNumOccurrences = visibleTexts.count { it.contains("Strona ") }
                        assertEquals(
                            "Page ${page.pageNumber} ($layout/$sort/$scale) must contain 'Strona X z Y' strictly ONCE",
                            1,
                            pageNumOccurrences,
                        )
                        assertFalse(
                            "Page header/body must not repeat total event count badge",
                            visibleTexts.any { Regex("""^\d+ termin(y|ów)?$""").matches(it) },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun verifiedPolishWeekdaysNeverUseAsciiSrAndDayCellsNeverRepeatMonthName() {
        // Explicit verification of all 7 Polish abbreviations
        assertEquals("Pn", PdfWeekdayFormatter.shortLabel(DayOfWeek.MONDAY))
        assertEquals("Wt", PdfWeekdayFormatter.shortLabel(DayOfWeek.TUESDAY))
        assertEquals("Śr", PdfWeekdayFormatter.shortLabel(DayOfWeek.WEDNESDAY))
        assertEquals("Cz", PdfWeekdayFormatter.shortLabel(DayOfWeek.THURSDAY))
        assertEquals("Pt", PdfWeekdayFormatter.shortLabel(DayOfWeek.FRIDAY))
        assertEquals("Sb", PdfWeekdayFormatter.shortLabel(DayOfWeek.SATURDAY))
        assertEquals("Nd", PdfWeekdayFormatter.shortLabel(DayOfWeek.SUNDAY))

        val today = LocalDate.of(2026, 11, 24)
        // Wednesday 2026-11-25 explicitly included
        val pickups = buildFourMonthSchedule(dom.id, 27) + buildFourMonthSchedule(praca.id, 14)

        val monthWords = listOf(
            "stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca",
            "lipca", "sierpnia", "września", "października", "listopada", "grudnia",
        )

        for (layout in PdfLayoutMode.entries) {
            for (sort in PdfSortMode.entries) {
                for (range in PdfDateRange.entries) {
                    val plan = PdfSchedulePlanner.plan(
                        locations = listOf(dom, praca),
                        pickups = pickups,
                        options = PdfExportOptions(layoutMode = layout, sortMode = sort, dateRange = range),
                        today = today,
                    )
                    for (page in plan.pages) {
                        val allTexts = page.allVisibleTexts()
                        allTexts.forEach { txt ->
                            assertFalse("Em-dash found in PDF: $txt", txt.contains('\u2014'))
                            assertFalse("En-dash found in PDF: $txt", txt.contains('\u2013'))
                            assertFalse("Text bullet found in PDF: $txt", txt.contains('\u2022'))
                            assertFalse("Emoji found in PDF: $txt", containsEmoji(txt))
                        }

                        page.allDayRows().forEach { row ->
                            if (row.date.dayOfWeek == DayOfWeek.WEDNESDAY) {
                                assertEquals("Wednesday must strictly render as Śr", "Śr", row.weekdayShort)
                            }
                            assertFalse("ASCII SR must never appear", row.weekdayShort.equals("SR", ignoreCase = true))
                            assertFalse(
                                "Day cell must not repeat month name: ${row.dayNumberText}",
                                monthWords.any { row.dayNumberText.contains(it, ignoreCase = true) },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun sortByFractionBuildsBalancedTwoColumnSectionGridWithCompactDateFormat() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = buildFourMonthSchedule(dom.id, 27)

        val plan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_FRACTION,
            ),
            today = today,
        )

        assertEquals("5 fractions for 1 address must fit on 1 clean A4 sheet", 1, plan.pageCount)
        val body = plan.pages.first().body as PdfPageBody.FractionSections
        assertTrue(body.isTwoColumn)
        assertTrue(body.leftColumn.isNotEmpty() && body.rightColumn.isNotEmpty())
        val allBlocks = body.leftColumn + body.rightColumn
        assertEquals(
            listOf(WasteFraction.ZM, WasteFraction.MT, WasteFraction.OP, WasteFraction.OS, WasteFraction.BK),
            allBlocks.map { it.fraction },
        )
        // Verify compact DD.MM (Wd) date cell formatting (e.g. "25.11 (Śr)")
        val firstCell = allBlocks.first().cells.first()
        assertTrue(
            "Expected DD.MM (Wd) format, got: ${firstCell.dateLabel}",
            Regex("""^\d{2}\.\d{2} \((Pn|Wt|Śr|Cz|Pt|Sb|Nd)\)$""").matches(firstCell.dateLabel),
        )
        assertEquals(3, allBlocks.first().subColumns)
    }

    @Test
    fun chronologicalCombinedUsesCompactUnifiedTableWithLocationLabelsAndFilters() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = listOf(
            PickupEventModel("p1", dom.id, "k1", WasteFraction.ZM, LocalDate.of(2026, 11, 25)),
            PickupEventModel("p2", praca.id, "k2", WasteFraction.BK, LocalDate.of(2026, 11, 27)),
            PickupEventModel("p3", dom.id, "k3", WasteFraction.BK, LocalDate.of(2026, 12, 10)),
            PickupEventModel("p4", praca.id, "k4", WasteFraction.OP, LocalDate.of(2027, 1, 15)), // beyond 30 days
        )

        val combinedPlan = PdfSchedulePlanner.plan(
            locations = listOf(dom, praca),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.CHRONOLOGICAL_COMBINED,
                sortMode = PdfSortMode.BY_DATE,
                selectedLocationIds = setOf(dom.id, praca.id),
                selectedFractions = setOf(WasteFraction.ZM, WasteFraction.BK, WasteFraction.OP),
                dateRange = PdfDateRange.NEXT_30_DAYS,
            ),
            today = today,
        )

        assertEquals(1, combinedPlan.pageCount)
        assertNull(combinedPlan.pages.first().locationId)
        assertTrue(combinedPlan.pages.first().body is PdfPageBody.CombinedTable)
        val rows = combinedPlan.pages.first().allDayRows()
        assertEquals(3, rows.size)
        assertEquals(listOf("Dom", "Praca", "Dom"), rows.map { it.locationName })
        assertEquals("Śr", rows.first().weekdayShort)
        assertEquals(
            listOf(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 27), LocalDate.of(2026, 12, 10)),
            rows.map { it.date },
        )

        // Single-address filter check
        val filteredPlan = PdfSchedulePlanner.plan(
            locations = listOf(dom, praca, dzialka),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.CHRONOLOGICAL_COMBINED,
                selectedLocationIds = setOf(praca.id),
                selectedFractions = setOf(WasteFraction.BK),
                dateRange = PdfDateRange.ALL_AVAILABLE,
            ),
            today = today,
        )
        assertEquals(1, filteredPlan.totalMatchingPickups)
        val filteredRows = filteredPlan.pages.first().allDayRows()
        assertEquals(1, filteredRows.size)
        assertEquals(listOf(WasteFraction.BK), filteredRows.first().fractions)
    }

    @Test
    fun printSizeModesScaleRowHeightsAndSwitchLargeModesToSingleColumnWithZeroOrphans() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = buildFourMonthSchedule(dom.id, targetDateCount = 27)

        val standardPlan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_DATE,
                textScale = PdfTextScale.STANDARD,
            ),
            today = today,
        )
        val largePlan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_DATE,
                textScale = PdfTextScale.LARGE,
            ),
            today = today,
        )
        val xlPlan = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_DATE,
                textScale = PdfTextScale.EXTRA_LARGE,
            ),
            today = today,
        )

        assertEquals(1, standardPlan.pageCount)
        val stdBody = standardPlan.pages.first().body as PdfPageBody.TwoColumnMonths

        assertTrue("Large print should use spacious single-column pages", largePlan.pages.all { it.body is PdfPageBody.SingleColumnMonths })
        val largeBody = largePlan.pages.first().body as PdfPageBody.SingleColumnMonths
        assertTrue("Large row height (${largeBody.rowHeightPt}) must exceed Standard (${stdBody.rowHeightPt})", largeBody.rowHeightPt > stdBody.rowHeightPt)
        assertTrue("Large print should preserve full address on every page", largePlan.pages.all { it.addressLines == listOf(dom.fullAddressLine) })
        assertTrue("Large print last page must not leave 1..2 orphan rows", largePlan.pages.last().allDayRows().size > 2)
        assertEquals(27, largePlan.pages.sumOf { it.allDayRows().size })

        assertTrue("Extra-large print should use spacious single-column pages", xlPlan.pages.all { it.body is PdfPageBody.SingleColumnMonths })
        val xlBody = xlPlan.pages.first().body as PdfPageBody.SingleColumnMonths
        assertTrue("Extra-large row height (${xlBody.rowHeightPt}) must exceed Large (${largeBody.rowHeightPt})", xlBody.rowHeightPt > largeBody.rowHeightPt)
        assertTrue("Extra-large print should have at least as many pages as Large", xlPlan.pageCount >= largePlan.pageCount)
        assertTrue("Extra-large print should preserve full address on every page", xlPlan.pages.all { it.addressLines == listOf(dom.fullAddressLine) })
        assertTrue("Extra-large print last page must not leave 1..2 orphan rows", xlPlan.pages.last().allDayRows().size > 2)
        assertEquals(27, xlPlan.pages.sumOf { it.allDayRows().size })

        // Verify BY_FRACTION switches to single-column wide layout in LARGE and EXTRA_LARGE
        val largeFractions = PdfSchedulePlanner.plan(
            locations = listOf(dom),
            pickups = pickups,
            options = PdfExportOptions(
                layoutMode = PdfLayoutMode.SEPARATE_PER_LOCATION,
                sortMode = PdfSortMode.BY_FRACTION,
                textScale = PdfTextScale.LARGE,
            ),
            today = today,
        )
        assertTrue(largeFractions.pages.all { (it.body as PdfPageBody.FractionSections).isTwoColumn.not() })
    }

    private fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF) return true
            i += Character.charCount(cp)
        }
        return false
    }
}
