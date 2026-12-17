package pl.modpady.app.pdf

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.modpady.app.R
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import pl.modpady.app.notifications.NotificationHelper
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

data class GeneratedPdfResult(
    val file: File,
    val contentUri: Uri,
    val pageCount: Int,
    val pickupCount: Int,
)

data class SavedPdfLocation(
    val displayName: String,
    val contentUri: Uri,
    val folderLabel: String,
)

private data class PdfFonts(
    val regular: Typeface,
    val medium: Typeface,
    val semiBold: Typeface,
    val bold: Typeface,
)

/**
 * Swiss-editorial A4 PDF renderer (`android.graphics.pdf.PdfDocument`) designed for clean civic printing.
 *
 * Key design principles:
 * - A4 595 x 842 pt, 36 pt side margins, 30 pt top/bottom margins, zero card clutter or shadows,
 * - Top 2.5 pt Warsaw gold/red signature bar, 2-column masthead with full address on every page,
 * - Crisp vector fraction icon badges (paper sheet, bottle+can, glass goblet, leaf, bin, tree, sofa, cutlery)
 *   rendered in the legend bar, every pickup tag, and every fraction section header,
 * - Three explicit print size modes: Standard (2-column, 1 address per A4), Large (1-column fridge print),
 *   and Extra Large (maximum legibility from a distance),
 * - Single clean bottom footer with strictly one "Strona X z Y" label per page.
 */
object SchedulePdfGenerator {

    private const val PAGE_WIDTH = 595   // A4 width at 72 dpi
    private const val PAGE_HEIGHT = 842  // A4 height at 72 dpi
    private const val MARGIN_X = PdfSchedulePlanner.MARGIN_X_PT
    private const val CONTENT_RIGHT = PAGE_WIDTH - MARGIN_X
    private const val CONTENT_WIDTH = CONTENT_RIGHT - MARGIN_X
    private const val COL_GUTTER = PdfSchedulePlanner.COLUMN_GUTTER_PT
    private const val COL_WIDTH = PdfSchedulePlanner.COLUMN_WIDTH_PT
    private const val RIGHT_COL_LEFT = MARGIN_X + COL_WIDTH + COL_GUTTER

    private const val FOOTER_RULE_Y = 795f
    private const val FOOTER_TEXT_Y = 810f
    private const val ON_DEMAND_Y = 783f

    private val COLOR_WARSAW_GOLD = Color.parseColor("#F2B705")
    private val COLOR_WARSAW_RED = Color.parseColor("#C41230")
    private val COLOR_INK_PRIMARY = Color.parseColor("#2B303A")
    private val COLOR_INK_RULE_DARK = Color.parseColor("#CBD2DC")
    private val COLOR_INK_ADDRESS = Color.parseColor("#525866")
    private val COLOR_INK_WEEKDAY = Color.parseColor("#4B5260")
    private val COLOR_INK_MUTED = Color.parseColor("#6B7280")
    private val COLOR_RULE_LIGHT = Color.parseColor("#D8DCE3")
    private val COLOR_ROW_HAIRLINE = Color.parseColor("#E4E8EE")
    private val COLOR_ROW_ALT_BG = Color.parseColor("#F8F9FB")

    suspend fun generatePdf(
        context: Context,
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        options: PdfExportOptions,
        today: LocalDate = LocalDate.now(POLAND_ZONE),
    ): GeneratedPdfResult = withContext(Dispatchers.IO) {
        AppStringsRepository.ensureInitialized(context)
        val n = AppStringsRepository.current.notifications
        val plan = PdfSchedulePlanner.plan(
            locations = locations,
            pickups = pickups,
            options = options,
            today = today,
        )
        val fonts = loadFonts(context)
        val totalPages = plan.pages.size.coerceAtLeast(1)
        NotificationHelper.showTransferProgress(
            context = context,
            title = n.pdfGeneratingTitle,
            detail = n.pdfPreparingDetail,
            progressPercent = 10,
        )

        val pdf = PdfDocument()
        try {
            plan.pages.forEachIndexed { idx, pageModel ->
                val pct = 15 + ((idx + 1) * 75) / totalPages
                NotificationHelper.showTransferProgress(
                    context = context,
                    title = n.pdfGeneratingTitle,
                    detail = n.pdfPageProgressDetail.fmt(
                        "page" to pageModel.pageNumber,
                        "total" to totalPages,
                    ),
                    progressPercent = pct,
                )
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageModel.pageNumber).create()
                val page = pdf.startPage(pageInfo)
                renderPage(page.canvas, pageModel, fonts)
                pdf.finishPage(page)
            }

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, "mOdpady-harmonogram.pdf")
            FileOutputStream(outFile).use { fos ->
                pdf.writeTo(fos)
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )

            GeneratedPdfResult(
                file = outFile,
                contentUri = uri,
                pageCount = plan.pageCount,
                pickupCount = plan.totalMatchingPickups,
            )
        } finally {
            pdf.close()
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    fun createViewIntent(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createShareIntent(uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, AppStringsRepository.current.pdf.shareSubject)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun defaultSavedFileName(today: LocalDate = LocalDate.now(POLAND_ZONE)): String =
        "${AppStringsRepository.current.pdf.fileNamePrefix}-$today.pdf"

    /**
     * Saves the generated PDF directly into the device's public Downloads folder (Pobrane)
     * on Android 10+ (API 29+) using MediaStore without requiring any runtime storage permission.
     */
    suspend fun savePdfToDownloads(
        context: Context,
        sourceFile: File,
        suggestedFileName: String = defaultSavedFileName(),
    ): SavedPdfLocation? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !sourceFile.exists()) {
            return@withContext null
        }
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        NotificationHelper.showTransferProgress(
            context = context,
            title = strings.notifications.pdfSavingTitle,
            detail = suggestedFileName,
            progressPercent = 45,
        )
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, suggestedFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (itemUri == null) {
            NotificationHelper.cancelTransferNotification(context)
            return@withContext null
        }

        try {
            val out = resolver.openOutputStream(itemUri)
                ?: throw IllegalStateException("Cannot open Downloads output stream")
            out.use { dst ->
                sourceFile.inputStream().use { src ->
                    src.copyTo(dst)
                }
            }
            val finalizeValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, finalizeValues, null, null)

            val resolvedName = resolver.query(
                itemUri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.takeIf { it.isNotBlank() } ?: suggestedFileName

            SavedPdfLocation(
                displayName = resolvedName,
                contentUri = itemUri,
                folderLabel = strings.common.downloadsFolder,
            )
        } catch (_: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            null
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    /** Copies the generated PDF bytes into any SAF document URI chosen by the user (API 26+ fallback). */
    suspend fun copyPdfToUri(
        context: Context,
        sourceFile: File,
        targetUri: Uri,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        runCatching {
            val out = context.contentResolver.openOutputStream(targetUri) ?: return@runCatching false
            out.use { dst ->
                sourceFile.inputStream().use { src ->
                    src.copyTo(dst)
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun loadFonts(context: Context): PdfFonts {
        val fallbackRegular = Typeface.create("sans-serif", Typeface.NORMAL)
        val fallbackMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val fallbackBold = Typeface.create("sans-serif", Typeface.BOLD)
        if (AppStringsRepository.current.meta.languageCode == "uk") {
            return PdfFonts(
                regular = fallbackRegular,
                medium = fallbackMedium,
                semiBold = fallbackBold,
                bold = fallbackBold,
            )
        }
        return PdfFonts(
            regular = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_regular) }.getOrNull() ?: fallbackRegular,
            medium = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_medium) }.getOrNull() ?: fallbackMedium,
            semiBold = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_semibold) }.getOrNull() ?: fallbackBold,
            bold = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_bold) }.getOrNull() ?: fallbackBold,
        )
    }

    private fun renderPage(canvas: Canvas, page: PdfPageModel, fonts: PdfFonts) {
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            fontFeatureSettings = "tnum"
        }
        val scale = page.textScale

        // 1. Crisp 2.5 pt crimson top accent bar spanning the exact text column width
        paint.style = Paint.Style.FILL
        paint.color = COLOR_WARSAW_RED
        canvas.drawRect(MARGIN_X, 30f, CONTENT_RIGHT, 32.5f, paint)

        // 2. Editorial Masthead (2 columns, full address always visible, zero duplicate page numbers)
        val mastheadBottomY = drawMasthead(canvas, paint, fonts, page, scale)

        // 3. Fraction legend with crisp vector icons (only fractions actually present in this document)
        val bodyTopY = if (page.legendFractions.isNotEmpty()) {
            drawFractionLegend(canvas, paint, fonts, page.legendFractions, mastheadBottomY, scale)
        } else {
            mastheadBottomY + 14f
        }

        // 4. Main Swiss body layout
        when (val body = page.body) {
            is PdfPageBody.TwoColumnMonths -> drawTwoColumnMonthsBody(canvas, paint, fonts, body, bodyTopY, scale)
            is PdfPageBody.SingleColumnMonths -> drawSingleColumnMonthsBody(canvas, paint, fonts, body, bodyTopY, scale)
            is PdfPageBody.FractionSections -> drawFractionSectionsBody(canvas, paint, fonts, body, bodyTopY, scale)
            is PdfPageBody.CombinedTable -> drawCombinedTableBody(canvas, paint, fonts, body, bodyTopY, scale)
            is PdfPageBody.EmptyNotice -> drawEmptyNotice(canvas, paint, fonts, body.message, bodyTopY, scale)
        }

        // 5. Optional on-demand note + single clean footer ("Strona X z Y" drawn strictly once)
        drawFooter(canvas, paint, fonts, page, scale)
    }

    private fun drawMasthead(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        page: PdfPageModel,
        scale: PdfTextScale,
    ): Float {
        val eyebrowSize = when (scale) {
            PdfTextScale.STANDARD -> 7.5f
            PdfTextScale.LARGE -> 8.2f
            PdfTextScale.EXTRA_LARGE -> 8.8f
        }
        val rangeSize = when (scale) {
            PdfTextScale.STANDARD -> 9.5f
            PdfTextScale.LARGE -> 10.5f
            PdfTextScale.EXTRA_LARGE -> 11.5f
        }
        val titleSize = when (scale) {
            PdfTextScale.STANDARD -> 20f
            PdfTextScale.LARGE -> 23f
            PdfTextScale.EXTRA_LARGE -> 25.5f
        }
        val titleBaselineY = when (scale) {
            PdfTextScale.STANDARD -> 58f
            PdfTextScale.LARGE -> 60f
            PdfTextScale.EXTRA_LARGE -> 62f
        }
        val multiAddress = page.addressLines.size > 1
        val addrSize = when (scale) {
            PdfTextScale.STANDARD -> if (multiAddress) 9.2f else 10.5f
            PdfTextScale.LARGE -> if (multiAddress) 10.5f else 12f
            PdfTextScale.EXTRA_LARGE -> if (multiAddress) 11.5f else 13.5f
        }
        val addrLineStep = when (scale) {
            PdfTextScale.STANDARD -> if (multiAddress) 13f else 14f
            PdfTextScale.LARGE -> if (multiAddress) 15f else 16f
            PdfTextScale.EXTRA_LARGE -> if (multiAddress) 17f else 18f
        }
        val firstAddrY = when (scale) {
            PdfTextScale.STANDARD -> 74.5f
            PdfTextScale.LARGE -> 78f
            PdfTextScale.EXTRA_LARGE -> 82f
        }
        val minDividerY = when (scale) {
            PdfTextScale.STANDARD -> 85f
            PdfTextScale.LARGE -> 90f
            PdfTextScale.EXTRA_LARGE -> 95f
        }

        // Right side: tracked uppercase eyebrow + date range
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = fonts.bold
        paint.textSize = eyebrowSize
        paint.letterSpacing = 0.08f
        paint.color = COLOR_INK_MUTED
        canvas.drawText(page.eyebrowLabel, CONTENT_RIGHT, 51f, paint)
        paint.letterSpacing = 0f

        if (page.dateRangeText.isNotBlank()) {
            paint.typeface = fonts.semiBold
            paint.textSize = rangeSize
            paint.color = COLOR_INK_PRIMARY
            canvas.drawText(page.dateRangeText, CONTENT_RIGHT, 66.5f, paint)
        }

        // Measure right side width so left title never overlaps it
        paint.typeface = fonts.bold
        paint.textSize = eyebrowSize
        paint.letterSpacing = 0.08f
        val rightColWidth = maxOf(
            paint.measureText(page.eyebrowLabel),
            170f,
        )
        paint.letterSpacing = 0f
        val leftMaxWidth = (CONTENT_WIDTH - rightColWidth - 16f).coerceAtLeast(210f)

        // Left side: bold location title + full street/postal/district address
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = fonts.bold
        paint.textSize = titleSize
        paint.color = COLOR_INK_PRIMARY
        canvas.drawText(ellipsize(page.title, paint, leftMaxWidth), MARGIN_X, titleBaselineY, paint)

        paint.typeface = if (scale == PdfTextScale.STANDARD) fonts.regular else fonts.medium
        paint.textSize = addrSize
        paint.color = COLOR_INK_ADDRESS
        var addrY = firstAddrY
        for (line in page.addressLines) {
            canvas.drawText(ellipsize(line, paint, CONTENT_WIDTH), MARGIN_X, addrY, paint)
            addrY += addrLineStep
        }

        val dividerY = (addrY - addrLineStep + 10.5f).coerceAtLeast(minDividerY)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_RULE_LIGHT
        paint.strokeWidth = 0.8f
        canvas.drawLine(MARGIN_X, dividerY, CONTENT_RIGHT, dividerY, paint)
        paint.style = Paint.Style.FILL
        return dividerY
    }

    private fun drawFractionLegend(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        fractions: List<WasteFraction>,
        topRuleY: Float,
        scale: PdfTextScale,
    ): Float {
        val iconSize = when (scale) {
            PdfTextScale.STANDARD -> 12f
            PdfTextScale.LARGE -> 15f
            PdfTextScale.EXTRA_LARGE -> 18f
        }
        val textSize = when (scale) {
            PdfTextScale.STANDARD -> 8.8f
            PdfTextScale.LARGE -> 10.5f
            PdfTextScale.EXTRA_LARGE -> 11.8f
        }
        val rowStep = when (scale) {
            PdfTextScale.STANDARD -> 17f
            PdfTextScale.LARGE -> 21f
            PdfTextScale.EXTRA_LARGE -> 25f
        }
        val firstRowCenterOffset = when (scale) {
            PdfTextScale.STANDARD -> 13.5f
            PdfTextScale.LARGE -> 15.5f
            PdfTextScale.EXTRA_LARGE -> 17.5f
        }
        val bottomPad = when (scale) {
            PdfTextScale.STANDARD -> 10.5f
            PdfTextScale.LARGE -> 12.5f
            PdfTextScale.EXTRA_LARGE -> 14.5f
        }
        val iconTextGap = if (scale == PdfTextScale.STANDARD) 4.5f else 5.5f
        val itemGap = if (scale == PdfTextScale.STANDARD) 12f else 14f

        var curX = MARGIN_X
        var rowCenterY = topRuleY + firstRowCenterOffset

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = if (scale == PdfTextScale.EXTRA_LARGE) fonts.bold else fonts.semiBold
        paint.textSize = textSize
        paint.letterSpacing = 0f

        for (fraction in fractions) {
            val label = fraction.displayName
            val labelW = paint.measureText(label)
            val itemW = iconSize + iconTextGap + labelW

            if (curX + itemW > CONTENT_RIGHT && curX > MARGIN_X) {
                curX = MARGIN_X
                rowCenterY += rowStep
            }

            PdfFractionIcons.drawFractionIconBadge(
                canvas = canvas,
                fraction = fraction,
                left = curX,
                top = rowCenterY - iconSize / 2f,
                size = iconSize,
            )

            paint.style = Paint.Style.FILL
            paint.color = COLOR_INK_PRIMARY
            val baselineY = rowCenterY + textSize * 0.35f
            canvas.drawText(label, curX + iconSize + iconTextGap, baselineY, paint)
            curX += itemW + itemGap
        }

        val bottomRuleY = rowCenterY + bottomPad
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_ROW_HAIRLINE
        paint.strokeWidth = 0.5f
        canvas.drawLine(MARGIN_X, bottomRuleY, CONTENT_RIGHT, bottomRuleY, paint)
        paint.style = Paint.Style.FILL

        return bottomRuleY + 11f
    }

    private fun drawTwoColumnMonthsBody(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        body: PdfPageBody.TwoColumnMonths,
        startY: Float,
        scale: PdfTextScale,
    ) {
        drawTwoColMonthColumn(
            canvas = canvas,
            paint = paint,
            fonts = fonts,
            blocks = body.leftColumn,
            colLeft = MARGIN_X,
            colWidth = COL_WIDTH,
            startY = startY,
            baseRowHeightPt = body.rowHeightPt,
            scale = scale,
        )
        drawTwoColMonthColumn(
            canvas = canvas,
            paint = paint,
            fonts = fonts,
            blocks = body.rightColumn,
            colLeft = RIGHT_COL_LEFT,
            colWidth = COL_WIDTH,
            startY = startY,
            baseRowHeightPt = body.rowHeightPt,
            scale = scale,
        )
    }

    private fun drawTwoColMonthColumn(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        blocks: List<PdfMonthBlock>,
        colLeft: Float,
        colWidth: Float,
        startY: Float,
        baseRowHeightPt: Float,
        scale: PdfTextScale,
    ) {
        val colRight = colLeft + colWidth
        val headerH = PdfSchedulePlanner.monthHeaderHeightPt(scale)
        val gapPt = PdfSchedulePlanner.blockGapPt(scale)
        var y = startY

        blocks.forEachIndexed { blockIdx, block ->
            if (blockIdx > 0) y += gapPt

            // Swiss month heading: clean tracked uppercase + crisp 1pt dark underline
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = fonts.bold
            paint.textSize = 10.5f
            paint.letterSpacing = 0.06f
            paint.color = COLOR_INK_PRIMARY
            canvas.drawText(ellipsize(block.headerTitle, paint, colWidth), colLeft, y + 13f, paint)
            paint.letterSpacing = 0f

            paint.style = Paint.Style.STROKE
            paint.color = COLOR_INK_RULE_DARK
            paint.strokeWidth = 1.1f
            canvas.drawLine(colLeft, y + 19f, colRight, y + 19f, paint)
            paint.style = Paint.Style.FILL

            y += headerH

            block.rows.forEachIndexed { rowIdx, row ->
                val rowH = PdfSchedulePlanner.rowHeight(row, baseRowHeightPt, scale)
                drawTwoColDayRow(
                    canvas = canvas,
                    paint = paint,
                    fonts = fonts,
                    row = row,
                    colLeft = colLeft,
                    colRight = colRight,
                    topY = y,
                    rowHeight = rowH,
                    shaded = rowIdx % 2 == 1,
                )
                y += rowH
            }
        }
    }

    private fun drawTwoColDayRow(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        row: PdfDayRow,
        colLeft: Float,
        colRight: Float,
        topY: Float,
        rowHeight: Float,
        shaded: Boolean,
    ) {
        val bottomY = topY + rowHeight

        if (shaded) {
            paint.style = Paint.Style.FILL
            paint.color = COLOR_ROW_ALT_BG
            canvas.drawRect(colLeft, topY, colRight, bottomY, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.color = COLOR_ROW_HAIRLINE
        paint.strokeWidth = 0.45f
        canvas.drawLine(colLeft, bottomY, colRight, bottomY, paint)
        paint.style = Paint.Style.FILL

        val firstLineMidY = if (row.estimatedFractionLines > 1) {
            topY + 11f
        } else {
            topY + rowHeight / 2f
        }

        // Col 1: Day number (right-aligned tabular bold 12pt)
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = fonts.bold
        paint.textSize = 12f
        paint.color = COLOR_INK_PRIMARY
        canvas.drawText(row.dayNumberText, colLeft + 22f, firstLineMidY + 4.1f, paint)

        // Col 2: Verified 2-letter Polish weekday (Pn, Wt, Śr, Cz, Pt, Sb, Nd)
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = fonts.semiBold
        paint.textSize = 10f
        paint.color = COLOR_INK_WEEKDAY
        canvas.drawText(row.weekdayShort, colLeft + 28f, firstLineMidY + 3.5f, paint)

        // Col 3: Crisp vector-icon fraction chips
        drawFractionTagStrip(
            canvas = canvas,
            paint = paint,
            fonts = fonts,
            fractions = row.fractions,
            startX = colLeft + 54f,
            maxRightX = colRight - 2f,
            topY = topY,
            rowHeight = rowHeight,
            multiLineExpected = row.estimatedFractionLines > 1,
            tagHeight = 16f,
            iconSize = 12.5f,
            fontSizePt = 9.2f,
            boldLabel = false,
            tagGapX = 4.5f,
            lineGapY = 1.8f,
        )
    }

    private fun drawSingleColumnMonthsBody(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        body: PdfPageBody.SingleColumnMonths,
        startY: Float,
        scale: PdfTextScale,
    ) {
        val isExtraLarge = scale == PdfTextScale.EXTRA_LARGE
        val headerH = PdfSchedulePlanner.monthHeaderHeightPt(scale)
        val gapPt = PdfSchedulePlanner.blockGapPt(scale)
        val monthTitleSize = if (isExtraLarge) 15f else 13f
        val monthRuleOffset = if (isExtraLarge) 26f else 22f
        val monthTextBaseline = if (isExtraLarge) 18.5f else 15.5f
        val daySize = if (isExtraLarge) 20f else 16f
        val weekdaySize = if (isExtraLarge) 15f else 12.5f
        val dayRightX = MARGIN_X + if (isExtraLarge) 42f else 34f
        val weekdayLeftX = MARGIN_X + if (isExtraLarge) 54f else 44f
        val fractionsStartX = MARGIN_X + if (isExtraLarge) 114f else 94f
        val tagH = if (isExtraLarge) 28.5f else 22.5f
        val iconSize = if (isExtraLarge) 22f else 17.5f
        val chipFontSize = if (isExtraLarge) 14.5f else 12.2f
        val tagGapX = if (isExtraLarge) 7.5f else 6.5f
        val lineGapY = 2.5f

        var y = startY
        body.blocks.forEachIndexed { blockIdx, block ->
            if (blockIdx > 0) y += gapPt

            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = fonts.bold
            paint.textSize = monthTitleSize
            paint.letterSpacing = 0.06f
            paint.color = COLOR_INK_PRIMARY
            canvas.drawText(ellipsize(block.headerTitle, paint, CONTENT_WIDTH), MARGIN_X, y + monthTextBaseline, paint)
            paint.letterSpacing = 0f

            paint.style = Paint.Style.STROKE
            paint.color = COLOR_INK_RULE_DARK
            paint.strokeWidth = if (isExtraLarge) 1.6f else 1.4f
            canvas.drawLine(MARGIN_X, y + monthRuleOffset, CONTENT_RIGHT, y + monthRuleOffset, paint)
            paint.style = Paint.Style.FILL

            y += headerH

            block.rows.forEachIndexed { rowIdx, row ->
                val rowH = PdfSchedulePlanner.rowHeight(row, body.rowHeightPt, scale)
                val bottomY = y + rowH

                if (rowIdx % 2 == 1) {
                    paint.style = Paint.Style.FILL
                    paint.color = COLOR_ROW_ALT_BG
                    canvas.drawRect(MARGIN_X, y, CONTENT_RIGHT, bottomY, paint)
                }

                paint.style = Paint.Style.STROKE
                paint.color = COLOR_ROW_HAIRLINE
                paint.strokeWidth = 0.6f
                canvas.drawLine(MARGIN_X, bottomY, CONTENT_RIGHT, bottomY, paint)
                paint.style = Paint.Style.FILL

                val firstLineMidY = if (row.estimatedFractionLines > 1) {
                    y + (tagH / 2f) + 3f
                } else {
                    y + rowH / 2f
                }

                // Large bold tabular day number
                paint.textAlign = Paint.Align.RIGHT
                paint.typeface = fonts.bold
                paint.textSize = daySize
                paint.color = COLOR_INK_PRIMARY
                canvas.drawText(row.dayNumberText, dayRightX, firstLineMidY + daySize * 0.35f, paint)

                // Large clear Polish weekday
                paint.textAlign = Paint.Align.LEFT
                paint.typeface = fonts.semiBold
                paint.textSize = weekdaySize
                paint.color = COLOR_INK_WEEKDAY
                canvas.drawText(row.weekdayShort, weekdayLeftX, firstLineMidY + weekdaySize * 0.35f, paint)

                // Large high-visibility vector icon chips
                drawFractionTagStrip(
                    canvas = canvas,
                    paint = paint,
                    fonts = fonts,
                    fractions = row.fractions,
                    startX = fractionsStartX,
                    maxRightX = CONTENT_RIGHT - 2f,
                    topY = y,
                    rowHeight = rowH,
                    multiLineExpected = row.estimatedFractionLines > 1,
                    tagHeight = tagH,
                    iconSize = iconSize,
                    fontSizePt = chipFontSize,
                    boldLabel = isExtraLarge,
                    tagGapX = tagGapX,
                    lineGapY = lineGapY,
                )

                y = bottomY
            }
        }
    }

    private fun drawFractionSectionsBody(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        body: PdfPageBody.FractionSections,
        startY: Float,
        scale: PdfTextScale,
    ) {
        if (body.isTwoColumn) {
            drawFractionColumn(
                canvas = canvas,
                paint = paint,
                fonts = fonts,
                blocks = body.leftColumn,
                colLeft = MARGIN_X,
                colWidth = COL_WIDTH,
                startY = startY,
                cellRowHeight = body.cellRowHeightPt,
                scale = scale,
            )
            drawFractionColumn(
                canvas = canvas,
                paint = paint,
                fonts = fonts,
                blocks = body.rightColumn,
                colLeft = RIGHT_COL_LEFT,
                colWidth = COL_WIDTH,
                startY = startY,
                cellRowHeight = body.cellRowHeightPt,
                scale = scale,
            )
        } else {
            drawFractionColumn(
                canvas = canvas,
                paint = paint,
                fonts = fonts,
                blocks = body.leftColumn,
                colLeft = MARGIN_X,
                colWidth = CONTENT_WIDTH,
                startY = startY,
                cellRowHeight = body.cellRowHeightPt,
                scale = scale,
            )
        }
    }

    private fun drawFractionColumn(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        blocks: List<PdfFractionBlock>,
        colLeft: Float,
        colWidth: Float,
        startY: Float,
        cellRowHeight: Float,
        scale: PdfTextScale,
    ) {
        val colRight = colLeft + colWidth
        val gapPt = PdfSchedulePlanner.blockGapPt(scale)
        val headerH = PdfSchedulePlanner.fractionHeaderHeightPt(scale)
        val iconSize = when (scale) {
            PdfTextScale.STANDARD -> 18f
            PdfTextScale.LARGE -> 22f
            PdfTextScale.EXTRA_LARGE -> 26f
        }
        val titleSize = when (scale) {
            PdfTextScale.STANDARD -> 10.5f
            PdfTextScale.LARGE -> 13f
            PdfTextScale.EXTRA_LARGE -> 15f
        }
        val hintSize = when (scale) {
            PdfTextScale.STANDARD -> 7.5f
            PdfTextScale.LARGE -> 9.5f
            PdfTextScale.EXTRA_LARGE -> 11f
        }
        val dateNumSize = when (scale) {
            PdfTextScale.STANDARD -> 9.4f
            PdfTextScale.LARGE -> 12f
            PdfTextScale.EXTRA_LARGE -> 14.2f
        }
        val daySize = when (scale) {
            PdfTextScale.STANDARD -> 8.8f
            PdfTextScale.LARGE -> 11f
            PdfTextScale.EXTRA_LARGE -> 13f
        }
        val locSize = when (scale) {
            PdfTextScale.STANDARD -> 8f
            PdfTextScale.LARGE -> 10f
            PdfTextScale.EXTRA_LARGE -> 11.5f
        }

        var y = startY
        blocks.forEachIndexed { idx, block ->
            if (idx > 0) y += gapPt

            val indicator = block.fraction.indicatorHex.toInt()

            // Subtle tinted band + left solid accent bar + crisp 1.2pt bottom line
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(18, Color.red(indicator), Color.green(indicator), Color.blue(indicator))
            canvas.drawRect(colLeft, y, colRight, y + headerH, paint)

            paint.color = indicator
            canvas.drawRect(colLeft, y, colLeft + 3.5f, y + headerH, paint)

            paint.style = Paint.Style.STROKE
            paint.color = indicator
            paint.strokeWidth = 1.2f
            canvas.drawLine(colLeft, y + headerH, colRight, y + headerH, paint)
            paint.style = Paint.Style.FILL

            // Crisp vector icon badge right inside the section header
            val iconLeft = colLeft + 8f
            val iconTop = y + (headerH - iconSize) / 2f
            PdfFractionIcons.drawFractionIconBadge(
                canvas = canvas,
                fraction = block.fraction,
                left = iconLeft,
                top = iconTop,
                size = iconSize,
            )

            val headerCenterY = y + headerH / 2f

            // Right-aligned container hint
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = fonts.medium
            paint.textSize = hintSize
            paint.color = COLOR_INK_ADDRESS
            val hintW = paint.measureText(block.containerHint)
            canvas.drawText(block.containerHint, colRight - 6f, headerCenterY + hintSize * 0.35f, paint)

            // Left-aligned fraction title right beside icon
            val titleLeft = iconLeft + iconSize + 7f
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = fonts.bold
            paint.textSize = titleSize
            paint.color = COLOR_INK_PRIMARY
            val titleMaxW = (colRight - hintW - 14f - titleLeft).coerceAtLeast(64f)
            canvas.drawText(ellipsize(block.title, paint, titleMaxW), titleLeft, headerCenterY + titleSize * 0.35f, paint)

            y += headerH + 3f

            val subCols = block.subColumns.coerceAtLeast(1)
            val subColW = colWidth / subCols
            val totalGridRows = (block.cells.size + subCols - 1) / subCols

            for (r in 0 until totalGridRows) {
                val rowTop = y + r * cellRowHeight
                val rowBottom = rowTop + cellRowHeight

                if (r % 2 == 1) {
                    paint.style = Paint.Style.FILL
                    paint.color = COLOR_ROW_ALT_BG
                    canvas.drawRect(colLeft, rowTop, colRight, rowBottom, paint)
                }
                paint.style = Paint.Style.STROKE
                paint.color = COLOR_ROW_HAIRLINE
                paint.strokeWidth = 0.45f
                canvas.drawLine(colLeft, rowBottom, colRight, rowBottom, paint)
                paint.style = Paint.Style.FILL

                val baselineY = rowTop + cellRowHeight / 2f + dateNumSize * 0.35f
                for (c in 0 until subCols) {
                    val cellIdx = r * subCols + c
                    if (cellIdx >= block.cells.size) break
                    val cell = block.cells[cellIdx]
                    val cellX = colLeft + c * subColW + 5f

                    val spaceIdx = cell.dateLabel.indexOf(' ')
                    val numPart = if (spaceIdx > 0) cell.dateLabel.substring(0, spaceIdx) else cell.dateLabel
                    val dayPart = if (spaceIdx > 0) cell.dateLabel.substring(spaceIdx) else ""

                    paint.textAlign = Paint.Align.LEFT
                    paint.typeface = if (scale == PdfTextScale.STANDARD) fonts.semiBold else fonts.bold
                    paint.textSize = dateNumSize
                    paint.color = COLOR_INK_PRIMARY
                    canvas.drawText(numPart, cellX, baselineY, paint)
                    val numW = paint.measureText(numPart)

                    if (dayPart.isNotEmpty()) {
                        paint.typeface = if (scale == PdfTextScale.STANDARD) fonts.regular else fonts.medium
                        paint.textSize = daySize
                        paint.color = COLOR_INK_WEEKDAY
                        canvas.drawText(dayPart, cellX + numW, baselineY, paint)
                    }

                    if (cell.locationName != null) {
                        val dayW = paint.measureText(dayPart)
                        val locX = cellX + numW + dayW + 5f
                        val locMaxW = (colLeft + (c + 1) * subColW - locX - 5f).coerceAtLeast(24f)
                        paint.typeface = fonts.medium
                        paint.textSize = locSize
                        paint.color = COLOR_INK_ADDRESS
                        canvas.drawText(ellipsize(cell.locationName, paint, locMaxW), locX, baselineY, paint)
                    }
                }
            }
            y += totalGridRows * cellRowHeight + 2f
        }
    }

    private fun drawCombinedTableBody(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        body: PdfPageBody.CombinedTable,
        startY: Float,
        scale: PdfTextScale,
    ) {
        val dataRightX = MARGIN_X + when (scale) {
            PdfTextScale.STANDARD -> 24f
            PdfTextScale.LARGE -> 32f
            PdfTextScale.EXTRA_LARGE -> 38f
        }
        val dayLeftX = MARGIN_X + when (scale) {
            PdfTextScale.STANDARD -> 36f
            PdfTextScale.LARGE -> 44f
            PdfTextScale.EXTRA_LARGE -> 52f
        }
        val addressLeftX = MARGIN_X + when (scale) {
            PdfTextScale.STANDARD -> 74f
            PdfTextScale.LARGE -> 86f
            PdfTextScale.EXTRA_LARGE -> 100f
        }
        val fractionLeftX = MARGIN_X + when (scale) {
            PdfTextScale.STANDARD -> 196f
            PdfTextScale.LARGE -> 222f
            PdfTextScale.EXTRA_LARGE -> 248f
        }

        val colHdrSize = when (scale) {
            PdfTextScale.STANDARD -> 7.5f
            PdfTextScale.LARGE -> 8.8f
            PdfTextScale.EXTRA_LARGE -> 9.8f
        }
        val tableHdrH = PdfSchedulePlanner.tableHeaderHeightPt(scale)
        val monthHdrH = PdfSchedulePlanner.monthHeaderHeightPt(scale)
        val monthGapPt = PdfSchedulePlanner.tableMonthGapPt(scale)
        val monthTitleSize = when (scale) {
            PdfTextScale.STANDARD -> 10f
            PdfTextScale.LARGE -> 12f
            PdfTextScale.EXTRA_LARGE -> 13.8f
        }
        val dayTextSize = when (scale) {
            PdfTextScale.STANDARD -> 11f
            PdfTextScale.LARGE -> 14f
            PdfTextScale.EXTRA_LARGE -> 17f
        }
        val weekdayTextSize = when (scale) {
            PdfTextScale.STANDARD -> 9.5f
            PdfTextScale.LARGE -> 11.5f
            PdfTextScale.EXTRA_LARGE -> 13.5f
        }
        val addrTextSize = when (scale) {
            PdfTextScale.STANDARD -> 9.5f
            PdfTextScale.LARGE -> 11.5f
            PdfTextScale.EXTRA_LARGE -> 13f
        }
        val tagH = when (scale) {
            PdfTextScale.STANDARD -> 16f
            PdfTextScale.LARGE -> 21f
            PdfTextScale.EXTRA_LARGE -> 26.5f
        }
        val iconSize = when (scale) {
            PdfTextScale.STANDARD -> 12.5f
            PdfTextScale.LARGE -> 16f
            PdfTextScale.EXTRA_LARGE -> 20f
        }
        val chipFontSize = when (scale) {
            PdfTextScale.STANDARD -> 9.2f
            PdfTextScale.LARGE -> 11.2f
            PdfTextScale.EXTRA_LARGE -> 13.2f
        }

        // Table column header strip
        val hdrBaselineY = startY + tableHdrH * 0.58f
        paint.style = Paint.Style.FILL
        paint.typeface = fonts.bold
        paint.textSize = colHdrSize
        paint.letterSpacing = 0.08f
        paint.color = COLOR_INK_MUTED

        val ps = AppStringsRepository.current.pdf
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(ps.docColDate, dataRightX, hdrBaselineY, paint)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(ps.docColDay, dayLeftX, hdrBaselineY, paint)
        canvas.drawText(ps.docColAddress, addressLeftX, hdrBaselineY, paint)
        canvas.drawText(ps.docColFraction, fractionLeftX, hdrBaselineY, paint)
        paint.letterSpacing = 0f

        paint.style = Paint.Style.STROKE
        paint.color = COLOR_RULE_LIGHT
        paint.strokeWidth = 0.8f
        canvas.drawLine(MARGIN_X, startY + tableHdrH - 3.5f, CONTENT_RIGHT, startY + tableHdrH - 3.5f, paint)
        paint.style = Paint.Style.FILL

        var y = startY + tableHdrH

        body.blocks.forEachIndexed { blockIdx, block ->
            if (blockIdx > 0) y += monthGapPt

            paint.textAlign = Paint.Align.LEFT
            paint.typeface = fonts.bold
            paint.textSize = monthTitleSize
            paint.letterSpacing = 0.06f
            paint.color = COLOR_INK_PRIMARY
            canvas.drawText(block.headerTitle, MARGIN_X, y + monthHdrH * 0.56f, paint)
            paint.letterSpacing = 0f

            paint.style = Paint.Style.STROKE
            paint.color = COLOR_INK_RULE_DARK
            paint.strokeWidth = if (scale == PdfTextScale.STANDARD) 1f else 1.3f
            canvas.drawLine(MARGIN_X, y + monthHdrH - 4f, CONTENT_RIGHT, y + monthHdrH - 4f, paint)
            paint.style = Paint.Style.FILL

            y += monthHdrH

            block.rows.forEachIndexed { rowIdx, row ->
                val rowH = PdfSchedulePlanner.rowHeight(row, body.rowHeightPt, scale)
                val bottomY = y + rowH

                if (rowIdx % 2 == 1) {
                    paint.style = Paint.Style.FILL
                    paint.color = COLOR_ROW_ALT_BG
                    canvas.drawRect(MARGIN_X, y, CONTENT_RIGHT, bottomY, paint)
                }
                paint.style = Paint.Style.STROKE
                paint.color = COLOR_ROW_HAIRLINE
                paint.strokeWidth = 0.45f
                canvas.drawLine(MARGIN_X, bottomY, CONTENT_RIGHT, bottomY, paint)
                paint.style = Paint.Style.FILL

                val midY = if (row.estimatedFractionLines > 1) {
                    y + (tagH / 2f) + 2.5f
                } else {
                    y + rowH / 2f
                }

                // Day number
                paint.textAlign = Paint.Align.RIGHT
                paint.typeface = fonts.bold
                paint.textSize = dayTextSize
                paint.color = COLOR_INK_PRIMARY
                canvas.drawText(row.dayNumberText, dataRightX, midY + dayTextSize * 0.35f, paint)

                // Weekday
                paint.textAlign = Paint.Align.LEFT
                paint.typeface = fonts.semiBold
                paint.textSize = weekdayTextSize
                paint.color = COLOR_INK_WEEKDAY
                canvas.drawText(row.weekdayShort, dayLeftX, midY + weekdayTextSize * 0.35f, paint)

                // Address name
                paint.typeface = fonts.semiBold
                paint.textSize = addrTextSize
                paint.color = COLOR_INK_PRIMARY
                canvas.drawText(
                    ellipsize(row.locationName.orEmpty(), paint, fractionLeftX - addressLeftX - 10f),
                    addressLeftX,
                    midY + addrTextSize * 0.35f,
                    paint,
                )

                // Crisp vector-icon fraction chips
                drawFractionTagStrip(
                    canvas = canvas,
                    paint = paint,
                    fonts = fonts,
                    fractions = row.fractions,
                    startX = fractionLeftX,
                    maxRightX = CONTENT_RIGHT - 2f,
                    topY = y,
                    rowHeight = rowH,
                    multiLineExpected = row.estimatedFractionLines > 1,
                    tagHeight = tagH,
                    iconSize = iconSize,
                    fontSizePt = chipFontSize,
                    boldLabel = scale == PdfTextScale.EXTRA_LARGE,
                    tagGapX = if (scale == PdfTextScale.STANDARD) 5f else 6.5f,
                    lineGapY = 2f,
                )

                y = bottomY
            }
        }
    }

    /**
     * Draws high-visibility fraction chips combining a crisp color-coded vector icon badge
     * (`PdfFractionIcons.drawFractionIconBadge`) with a bold dark label on a soft 7% tinted surface.
     * Immediately recognizable at a glance in both color and monochrome print.
     */
    private fun drawFractionTagStrip(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        fractions: List<WasteFraction>,
        startX: Float,
        maxRightX: Float,
        topY: Float,
        rowHeight: Float,
        multiLineExpected: Boolean,
        tagHeight: Float,
        iconSize: Float,
        fontSizePt: Float,
        boldLabel: Boolean,
        tagGapX: Float,
        lineGapY: Float,
    ) {
        val padLeft = (tagHeight - iconSize) / 2f
        val iconTextGap = if (iconSize >= 17f) 5.5f else 4f
        val padRight = if (iconSize >= 17f) 7.5f else 5f
        val cornerRadius = (tagHeight * 0.22f).coerceIn(2.8f, 5.5f)

        var curX = startX
        var curTopY = if (multiLineExpected) {
            topY + 2.5f
        } else {
            topY + (rowHeight - tagHeight) / 2f
        }

        paint.typeface = if (boldLabel) fonts.bold else fonts.semiBold
        paint.textSize = fontSizePt
        paint.textAlign = Paint.Align.LEFT
        paint.letterSpacing = 0f

        for (fraction in fractions) {
            val label = fraction.displayName
            val textW = paint.measureText(label)
            val tagW = padLeft + iconSize + iconTextGap + textW + padRight

            if (curX > startX && curX + tagW > maxRightX) {
                curX = startX
                curTopY += tagHeight + lineGapY
            }

            val indicator = fraction.indicatorHex.toInt()
            val tagRect = RectF(curX, curTopY, (curX + tagW).coerceAtMost(maxRightX), curTopY + tagHeight)

            // Soft 7% tint surface + crisp 22% hairline border
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(18, Color.red(indicator), Color.green(indicator), Color.blue(indicator))
            canvas.drawRoundRect(tagRect, cornerRadius, cornerRadius, paint)

            paint.style = Paint.Style.STROKE
            paint.color = Color.argb(56, Color.red(indicator), Color.green(indicator), Color.blue(indicator))
            paint.strokeWidth = 0.5f
            canvas.drawRoundRect(tagRect, cornerRadius, cornerRadius, paint)

            // Crisp vector fraction silhouette badge
            val iconLeft = curX + padLeft
            val iconTop = curTopY + (tagHeight - iconSize) / 2f
            PdfFractionIcons.drawFractionIconBadge(
                canvas = canvas,
                fraction = fraction,
                left = iconLeft,
                top = iconTop,
                size = iconSize,
            )

            // High-contrast dark label right next to icon
            paint.style = Paint.Style.FILL
            paint.color = COLOR_INK_PRIMARY
            val textX = iconLeft + iconSize + iconTextGap
            val baselineY = curTopY + tagHeight / 2f + fontSizePt * 0.35f
            val availableTextW = (tagRect.right - textX - 2.5f).coerceAtLeast(16f)
            canvas.drawText(ellipsize(label, paint, availableTextW), textX, baselineY, paint)

            curX += tagW + tagGapX
        }
    }

    private fun drawEmptyNotice(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        message: String,
        startY: Float,
        scale: PdfTextScale,
    ) {
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = fonts.medium
        paint.textSize = when (scale) {
            PdfTextScale.STANDARD -> 10.5f
            PdfTextScale.LARGE -> 12.5f
            PdfTextScale.EXTRA_LARGE -> 14.5f
        }
        paint.color = COLOR_INK_ADDRESS
        canvas.drawText(message, MARGIN_X, startY + 20f, paint)
    }

    private fun drawFooter(
        canvas: Canvas,
        paint: Paint,
        fonts: PdfFonts,
        page: PdfPageModel,
        scale: PdfTextScale,
    ) {
        // Optional discreet on-demand collection note right above footer rule
        page.onDemandFooterNote?.let { note ->
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = fonts.medium
            paint.textSize = if (scale == PdfTextScale.STANDARD) 8.5f else 9.5f
            paint.letterSpacing = 0f
            paint.color = COLOR_INK_ADDRESS
            canvas.drawText(ellipsize(note, paint, CONTENT_WIDTH), MARGIN_X, ON_DEMAND_Y, paint)
        }

        // Single clean 0.5 pt separator rule
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_RULE_LIGHT
        paint.strokeWidth = 0.5f
        canvas.drawLine(MARGIN_X, FOOTER_RULE_Y, CONTENT_RIGHT, FOOTER_RULE_Y, paint)
        paint.style = Paint.Style.FILL

        val footerSize = if (scale == PdfTextScale.STANDARD) 8f else 8.8f

        // Left metadata line
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = fonts.regular
        paint.textSize = footerSize
        paint.letterSpacing = 0f
        paint.color = COLOR_INK_MUTED
        canvas.drawText(page.footerLeftText, MARGIN_X, FOOTER_TEXT_Y, paint)

        // Right page numbering ("Strona X z Y"), rendered strictly once per page
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = fonts.semiBold
        paint.textSize = footerSize
        paint.color = COLOR_INK_MUTED
        canvas.drawText(page.footerPageText, CONTENT_RIGHT, FOOTER_TEXT_Y, paint)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "...") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "..."
    }
}
