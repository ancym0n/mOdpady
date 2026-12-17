package pl.modpady.app.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import pl.modpady.app.MainActivity
import pl.modpady.app.R
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.data.preferences.UserPreferencesRepository
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import pl.modpady.app.worker.SyncWorkScheduler
import java.time.LocalDate

private data class WidgetPickupDay(
    val date: LocalDate,
    val fractions: List<WasteFraction>,
)

private data class WidgetLocationSnapshot(
    val locationName: String,
    val streetShort: String,
    val cityName: String,
    val sortOrder: Int,
    val upcomingDays: List<WidgetPickupDay>,
    val isClosestOverall: Boolean = false,
) {
    val nextDay: WidgetPickupDay? get() = upcomingDays.firstOrNull()
}

private val SIZE_2x1 = DpSize(110.dp, 50.dp)
private val SIZE_4x1 = DpSize(220.dp, 56.dp)
private val SIZE_4x2 = DpSize(220.dp, 115.dp)
private val SIZE_4x3 = DpSize(220.dp, 185.dp)

// 1:1 Apple Light Mode + mOdpady palette matching AppColors in Theme.kt
private val BgGrouped = ColorProvider(Color(0xFFF2F2F7))
private val BgSurface = ColorProvider(Color(0xFFFFFFFF))
private val SurfaceSubtle = ColorProvider(Color(0xFFF6F6F9))
private val SurfaceSoft = ColorProvider(Color(0xFFE5E5EA))
private val BrandRed = ColorProvider(Color(0xFFC41230))
private val BrandRedSoft = ColorProvider(Color(0xFFFCF0F2))
private val InkPrimary = ColorProvider(Color(0xFF2B303A))
private val InkSecondary = ColorProvider(Color(0xFF6E6E73))
private val InkTertiary = ColorProvider(Color(0xFF8E8E93))
private val Hairline = ColorProvider(Color(0xFFE5E5EA))
private val PureWhite = ColorProvider(Color(0xFFFFFFFF))

@DrawableRes
private fun widgetFractionIconRes(fraction: WasteFraction): Int = when (fraction) {
    WasteFraction.ZM -> R.drawable.ic_wf_zm
    WasteFraction.MT -> R.drawable.ic_wf_mt
    WasteFraction.OP -> R.drawable.ic_wf_op
    WasteFraction.OS -> R.drawable.ic_wf_os
    WasteFraction.BK -> R.drawable.ic_wf_bk
    WasteFraction.OZ -> R.drawable.ic_wf_oz
    WasteFraction.WG -> R.drawable.ic_wf_wg
    WasteFraction.BG -> R.drawable.ic_wf_bg
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        SyncWorkScheduler.triggerOneTimeBackgroundSync(context, trigger = "widget")
        WasteWidgetUpdater.requestUpdate(context)
    }
}

class WasteWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SIZE_2x1, SIZE_4x1, SIZE_4x2, SIZE_4x3),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = UserPreferencesRepository(context).current()
        AppStringsRepository.applyLanguage(context, prefs.appLanguage)
        val snapshots = loadSnapshot(context)
        provideContent {
            WasteWidgetContent(snapshots)
        }
    }

    private suspend fun loadSnapshot(context: Context): List<WidgetLocationSnapshot> {
        val db = AppDatabase.getInstance(context)
        val prefs = UserPreferencesRepository(context).current()
        val locations = db.locationDao().getAll().filter { it.enabled }.map { it.toModel() }
        if (locations.isEmpty()) return emptyList()

        val candidateLocs = if (prefs.widgetLocationId == "all") {
            locations
        } else {
            listOfNotNull(locations.firstOrNull { it.id == prefs.widgetLocationId } ?: locations.firstOrNull())
        }

        val today = LocalDate.now(POLAND_ZONE)
        val upcoming = db.pickupEventDao().getActiveFrom(today.toString()).map { it.toModel() }

        val built = candidateLocs.map { loc ->
            val days = upcoming
                .asSequence()
                .filter { it.locationId == loc.id && !it.pickupDate.isBefore(today) }
                .groupBy { it.pickupDate }
                .entries
                .sortedBy { it.key }
                .take(4)
                .map { (date, events) ->
                    WidgetPickupDay(
                        date = date,
                        fractions = events.map { it.fraction }.distinct().sortedBy { it.sortRank },
                    )
                }
            WidgetLocationSnapshot(
                locationName = loc.name,
                streetShort = loc.shortStreet,
                cityName = loc.cityDisplayName,
                sortOrder = loc.sortOrder,
                upcomingDays = days,
            )
        }

        // Match HomeScreen NearestPickupSorter: always sort nearest pickup date first
        val sorted = built.sortedWith(
            compareBy<WidgetLocationSnapshot> { it.nextDay?.date ?: LocalDate.MAX }
                .thenBy { it.sortOrder }
                .thenBy { it.locationName.lowercase() },
        )

        val earliestDate = sorted.firstOrNull()?.nextDay?.date
        return sorted.take(2).mapIndexed { index, snap ->
            snap.copy(
                isClosestOverall = sorted.size >= 2 && earliestDate != null && index == 0 && snap.nextDay?.date == earliestDate,
            )
        }
    }
}

@Composable
private fun WasteWidgetContent(snapshots: List<WidgetLocationSnapshot>) {
    val size = LocalSize.current
    val today = LocalDate.now(POLAND_ZONE)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(BgGrouped)
            .cornerRadius(22.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        if (snapshots.isEmpty()) {
            WidgetEmptyState()
        } else {
            val isNarrow = size.width < 210.dp
            val isShort = size.height < 110.dp
            val isTall = size.height >= 180.dp

            when {
                isNarrow -> Compact2x1Layout(snapshots.first(), today)
                isShort -> WideBannerLayout(snapshots.first(), today)
                isTall -> TallScheduleLayout(snapshots, today)
                else -> Dashboard4x2Layout(snapshots, today)
            }
        }
    }
}

/** Crisp mOdpady editorial header bar matching the main app top bar. */
@Composable
private fun WidgetBrandHeaderBar(
    subtitle: String? = null,
    showRefresh: Boolean = true,
) {
    val strings = AppStringsRepository.current
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(BgSurface),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                Text(
                    text = strings.app.wordmarkPrefix,
                    style = TextStyle(
                        color = BrandRed,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = strings.app.wordmarkMain,
                    style = TextStyle(
                        color = InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }

            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = subtitle,
                    style = TextStyle(
                        color = InkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            } else {
                Spacer(modifier = GlanceModifier.defaultWeight())
            }

            if (showRefresh) {
                Box(
                    modifier = GlanceModifier
                        .size(24.dp)
                        .background(BgGrouped)
                        .cornerRadius(12.dp)
                        .clickable(actionRunCallback<RefreshWidgetAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_wf_refresh),
                        contentDescription = strings.common.refresh,
                        colorFilter = ColorFilter.tint(InkSecondary),
                        modifier = GlanceModifier.size(14.dp),
                    )
                }
            }
        }
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Hairline),
        ) {}
    }
}

@Composable
private fun WidgetEmptyState() {
    val w = AppStringsRepository.current.widget
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetBrandHeaderBar(showRefresh = false)
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = w.emptyTitle,
                style = TextStyle(color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = w.emptySubtitle,
                style = TextStyle(color = InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
            )
        }
    }
}

/**
 * 2x1 Compact Layout:
 * Clean white card on grouped canvas showing soonest pickup address, countdown, and fraction icon badges.
 */
@Composable
private fun Compact2x1Layout(snapshot: WidgetLocationSnapshot, today: LocalDate) {
    val next = snapshot.nextDay
    val isUrgent = next != null && (next.date == today || next.date == today.plusDays(1))
    val accentHex = next?.fractions?.firstOrNull()?.indicatorHex

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(6.dp),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(BgSurface)
                .cornerRadius(16.dp)
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {

            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Text(
                        text = snapshot.locationName,
                        style = TextStyle(color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    if (next != null) {
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Text(
                            text = PolishDateFormatter.dayMonthShort(next.date),
                            style = TextStyle(
                                color = if (isUrgent) BrandRed else InkTertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(4.dp))

                if (next == null) {
                    Text(
                        text = AppStringsRepository.current.widget.noDatesShort,
                        style = TextStyle(color = InkTertiary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                } else {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        Text(
                            text = PolishDateFormatter.relativeCountdown(next.date, today),
                            style = TextStyle(
                                color = if (isUrgent) BrandRed else InkPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                            next.fractions.take(3).forEachIndexed { idx, frac ->
                                if (idx > 0) Spacer(modifier = GlanceModifier.width(3.dp))
                                WidgetFractionIconSquare(frac, badgeSize = 21.dp, iconSize = 13.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3x1 / 4x1 Wide Banner Layout:
 * Pure white grouped card with left fraction accent bar, address + date + fraction pills, and high-contrast countdown tile.
 */
@Composable
private fun WideBannerLayout(snapshot: WidgetLocationSnapshot, today: LocalDate) {
    val next = snapshot.nextDay
    val isUrgent = next != null && (next.date == today || next.date == today.plusDays(1))
    val accentHex = next?.fractions?.firstOrNull()?.indicatorHex

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(7.dp),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(BgSurface)
                .cornerRadius(16.dp)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {

            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_wf_pin),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(BrandRed),
                        modifier = GlanceModifier.size(13.dp),
                    )
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = snapshot.locationName,
                        style = TextStyle(color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    if (next != null) {
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = PolishDateFormatter.compactWeekdayDate(next.date),
                            style = TextStyle(color = InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(5.dp))

                if (next == null) {
                    Text(
                        text = AppStringsRepository.current.widget.noDatesLong,
                        style = TextStyle(color = InkTertiary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                } else {
                    WidgetFractionPillRow(
                        fractions = next.fractions,
                        maxWithLabel = if (next.fractions.size <= 2) 2 else 1,
                        prominent = false,
                    )
                }
            }

            if (next != null) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Column(
                    modifier = GlanceModifier
                        .background(if (isUrgent) BrandRed else BgGrouped)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Text(
                        text = PolishDateFormatter.relativeCountdown(next.date, today),
                        style = TextStyle(
                            color = if (isUrgent) PureWhite else InkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = "${PolishDateFormatter.weekdayShort(next.date.dayOfWeek).uppercase()} ${next.date.dayOfMonth}",
                        style = TextStyle(
                            color = if (isUrgent) ColorProvider(Color(0xFFFFD8DF)) else InkSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 4x2 Signature mOdpady Dashboard Layout:
 * Matches HomeScreen directly: mOdpady top bar + white grouped cards on #F2F2F7 canvas.
 * - Multi-address ("Wszystkie"): 2 cards sorted nearest-first with "Najbliżej" badge on #1.
 * - Single address: Hero next pickup card + compact "Następnie" strip.
 */
@Composable
private fun Dashboard4x2Layout(snapshots: List<WidgetLocationSnapshot>, today: LocalDate) {
    val strings = AppStringsRepository.current
    if (snapshots.size > 1) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            WidgetBrandHeaderBar(subtitle = strings.home.nearestSectionTitle, showRefresh = true)
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                snapshots.take(2).forEachIndexed { idx, snap ->
                    if (idx > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                    OverviewLocationWidgetCard(snap = snap, today = today, compact = true)
                }
            }
        }
        return
    }

    val snap = snapshots.first()
    val next = snap.nextDay
    val following = snap.upcomingDays.getOrNull(1)
    val isUrgent = next != null && (next.date == today || next.date == today.plusDays(1))

    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetBrandHeaderBar(subtitle = snap.locationName, showRefresh = true)

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (next == null) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(BgSurface)
                        .cornerRadius(15.dp)
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = strings.widget.noDatesLong,
                        style = TextStyle(color = InkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    )
                }
            } else {
                HeroPickupCard(
                    day = next,
                    today = today,
                    isUrgent = isUrgent,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }

            if (following != null) {
                Spacer(modifier = GlanceModifier.defaultWeight())
                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(BgSurface)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_wf_cal),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(InkTertiary),
                        modifier = GlanceModifier.size(13.dp),
                    )
                    Spacer(modifier = GlanceModifier.width(5.dp))
                    Text(
                        text = strings.widget.nextLabel,
                        style = TextStyle(color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = PolishDateFormatter.compactWeekdayDate(following.date),
                        style = TextStyle(color = InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    if (following.fractions.size == 1) {
                        WidgetFractionPill(following.fractions.first(), prominent = false)
                    } else {
                        Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                            following.fractions.take(4).forEachIndexed { idx, frac ->
                                if (idx > 0) Spacer(modifier = GlanceModifier.width(3.dp))
                                WidgetFractionIconSquare(frac, badgeSize = 20.dp, iconSize = 12.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 4x3 Tall Schedule Layout:
 * - Multi-address ("Wszystkie"): Full overview cards for top 2 addresses sorted nearest-first + next date row.
 * - Single address: mOdpady header + Hero Next Pickup Card + grouped white Upcoming Dates Card.
 */
@Composable
private fun TallScheduleLayout(snapshots: List<WidgetLocationSnapshot>, today: LocalDate) {
    val strings = AppStringsRepository.current
    if (snapshots.size > 1) {
        val soonest = snapshots.first()
        val extraNext = soonest.upcomingDays.getOrNull(1)
        Column(modifier = GlanceModifier.fillMaxSize()) {
            WidgetBrandHeaderBar(subtitle = strings.home.nearestSectionTitle, showRefresh = true)
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                snapshots.take(2).forEachIndexed { idx, snap ->
                    if (idx > 0) Spacer(modifier = GlanceModifier.height(8.dp))
                    OverviewLocationWidgetCard(snap = snap, today = today, compact = false)
                }

                if (extraNext != null) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(BgSurface)
                            .cornerRadius(13.dp)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_wf_cal),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(InkTertiary),
                            modifier = GlanceModifier.size(13.dp),
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = strings.widget.thenTemplate.fmt(
                                "name" to soonest.locationName,
                                "date" to PolishDateFormatter.compactWeekdayDate(extraNext.date),
                            ),
                            style = TextStyle(color = InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                            extraNext.fractions.take(3).forEachIndexed { fIdx, frac ->
                                if (fIdx > 0) Spacer(modifier = GlanceModifier.width(3.dp))
                                WidgetFractionIconSquare(frac, badgeSize = 20.dp, iconSize = 12.dp)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val snap = snapshots.first()
    val next = snap.nextDay
    val laterDays = snap.upcomingDays.drop(1).take(3)
    val isUrgent = next != null && (next.date == today || next.date == today.plusDays(1))

    Column(modifier = GlanceModifier.fillMaxSize()) {
        val headerSub = if (snap.streetShort.isNotBlank() && !snap.streetShort.equals(snap.locationName, ignoreCase = true)) {
            "${snap.locationName}, ${snap.streetShort}"
        } else {
            snap.locationName
        }
        WidgetBrandHeaderBar(subtitle = headerSub, showRefresh = true)

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (next != null) {
                HeroPickupCard(
                    day = next,
                    today = today,
                    isUrgent = isUrgent,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }

            if (laterDays.isNotEmpty()) {
                Spacer(modifier = GlanceModifier.height(8.dp))
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(BgSurface)
                        .cornerRadius(16.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_wf_cal),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(InkTertiary),
                            modifier = GlanceModifier.size(12.dp),
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = strings.widget.upcomingHeader,
                            style = TextStyle(color = InkTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    laterDays.forEachIndexed { idx, day ->
                        if (idx > 0) {
                            Box(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Hairline),
                            ) {}
                        }
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.Vertical.CenterVertically,
                        ) {
                            Text(
                                text = PolishDateFormatter.compactWeekdayDate(day.date),
                                style = TextStyle(color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                            Spacer(modifier = GlanceModifier.width(8.dp))
                            if (day.fractions.size == 1) {
                                WidgetFractionPill(day.fractions.first(), prominent = false)
                            } else {
                                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                                    day.fractions.take(4).forEachIndexed { fIdx, frac ->
                                        if (fIdx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                                        WidgetFractionIconSquare(frac, badgeSize = 20.dp, iconSize = 12.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPickupCard(
    day: WidgetPickupDay,
    today: LocalDate,
    isUrgent: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val accentHex = day.fractions.firstOrNull()?.indicatorHex
    Row(
        modifier = modifier
            .background(BgSurface)
            .cornerRadius(16.dp)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        // Left vertical fraction accent bar matching HomeScreen cards

        // Apple-style calendar day tile
        Column(
            modifier = GlanceModifier
                .width(44.dp)
                .background(if (isUrgent) BrandRedSoft else BgGrouped)
                .cornerRadius(11.dp)
                .padding(vertical = 5.dp),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = PolishDateFormatter.weekdayShort(day.date.dayOfWeek).uppercase(),
                style = TextStyle(
                    color = if (isUrgent) BrandRed else InkTertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = day.date.dayOfMonth.toString(),
                style = TextStyle(
                    color = if (isUrgent) BrandRed else InkPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.width(10.dp))

        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Text(
                    text = PolishDateFormatter.relativeCountdown(day.date, today),
                    style = TextStyle(
                        color = if (isUrgent) BrandRed else InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = PolishDateFormatter.compactWeekdayDate(day.date),
                    style = TextStyle(color = InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
            Spacer(modifier = GlanceModifier.height(6.dp))
            WidgetFractionPillRow(
                fractions = day.fractions,
                maxWithLabel = if (day.fractions.size <= 2) 2 else 1,
                prominent = true,
            )
        }
    }
}

/**
 * Matches HomeScreen OverviewLocationCard: crisp white card on #F2F2F7 canvas,
 * left fraction accent bar, "Najbliżej" red-soft pill on #1 soonest address, and real fraction icons.
 */
@Composable
private fun OverviewLocationWidgetCard(
    snap: WidgetLocationSnapshot,
    today: LocalDate,
    compact: Boolean,
) {
    val next = snap.nextDay
    val isUrgent = next != null && (next.date == today || next.date == today.plusDays(1))
    val accentHex = next?.fractions?.firstOrNull()?.indicatorHex

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(BgSurface)
            .cornerRadius(15.dp)
            .padding(horizontal = 10.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {

        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                Image(
                    provider = ImageProvider(R.drawable.ic_wf_pin),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (snap.isClosestOverall || isUrgent) BrandRed else InkSecondary),
                    modifier = GlanceModifier.size(12.dp),
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = snap.locationName,
                    style = TextStyle(color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                if (snap.isClosestOverall) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(BrandRedSoft)
                            .cornerRadius(6.dp)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = AppStringsRepository.current.home.closestBadge,
                            style = TextStyle(color = BrandRed, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                }
            }
            if (next != null) {
                Spacer(modifier = GlanceModifier.height(2.dp))
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    Text(
                        text = PolishDateFormatter.relativeCountdown(next.date, today),
                        style = TextStyle(
                            color = if (isUrgent) BrandRed else InkPrimary,
                            fontSize = if (compact) 13.sp else 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.width(5.dp))
                    Text(
                        text = PolishDateFormatter.compactWeekdayDate(next.date),
                        style = TextStyle(color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                }
            } else {
                Text(
                    text = AppStringsRepository.current.widget.noDatesShort,
                    style = TextStyle(color = InkTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }

        if (next != null) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            if (!compact && next.fractions.size == 1) {
                WidgetFractionPill(next.fractions.first(), prominent = false)
            } else {
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    next.fractions.take(3).forEachIndexed { idx, frac ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                        WidgetFractionIconSquare(
                            fraction = frac,
                            badgeSize = if (compact) 23.dp else 25.dp,
                            iconSize = if (compact) 13.dp else 15.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetFractionPillRow(
    fractions: List<WasteFraction>,
    maxWithLabel: Int,
    prominent: Boolean,
) {
    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
        val labeled = fractions.take(maxWithLabel)
        val iconOnly = fractions.drop(maxWithLabel).take(3)
        labeled.forEachIndexed { idx, frac ->
            if (idx > 0) Spacer(modifier = GlanceModifier.width(5.dp))
            WidgetFractionPill(frac, prominent = prominent)
        }
        iconOnly.forEach { frac ->
            Spacer(modifier = GlanceModifier.width(5.dp))
            WidgetFractionIconSquare(
                fraction = frac,
                badgeSize = if (prominent) 23.dp else 21.dp,
                iconSize = if (prominent) 13.dp else 12.dp,
            )
        }
    }
}

@Composable
private fun WidgetFractionPill(
    fraction: WasteFraction,
    prominent: Boolean,
) {
    Row(
        modifier = GlanceModifier
            .background(ColorProvider(Color(fraction.tagBgHex)))
            .cornerRadius(9.dp)
            .padding(
                start = if (prominent) 4.dp else 3.dp,
                end = if (prominent) 8.dp else 7.dp,
                top = if (prominent) 3.dp else 2.dp,
                bottom = if (prominent) 3.dp else 2.dp,
            ),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        WidgetFractionIconSquare(
            fraction = fraction,
            badgeSize = if (prominent) 20.dp else 18.dp,
            iconSize = if (prominent) 12.dp else 11.dp,
        )
        Spacer(modifier = GlanceModifier.width(5.dp))
        Text(
            text = fraction.shortName,
            style = TextStyle(
                color = ColorProvider(Color(fraction.tagTextHex)),
                fontSize = if (prominent) 12.sp else 11.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun WidgetFractionIconSquare(
    fraction: WasteFraction,
    badgeSize: Dp,
    iconSize: Dp,
) {
    Box(
        modifier = GlanceModifier
            .size(badgeSize)
            .background(ColorProvider(Color(fraction.indicatorHex)))
            .cornerRadius(7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(widgetFractionIconRes(fraction)),
            contentDescription = fraction.displayName,
            colorFilter = ColorFilter.tint(PureWhite),
            modifier = GlanceModifier.size(iconSize),
        )
    }
}

class WasteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WasteWidget()
}

object WasteWidgetUpdater {
    suspend fun requestUpdate(context: Context) {
        runCatching { WasteWidget().updateAll(context) }
    }
}
