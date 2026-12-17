package pl.modpady.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.rememberAppHaptics
import java.time.LocalDate
import java.time.YearMonth

private const val CALENDAR_PAGE_COUNT = 49
private const val CALENDAR_BASE_PAGE = 24
private val CalendarCardShape = RoundedCornerShape(20.dp)
private val CalendarCellShape = RoundedCornerShape(12.dp)
private val PolishDayNames = listOf("Pn", "Wt", "Śr", "Czw", "Pt", "Sob", "Nd")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PolishCalendarGrid(
    pickups: List<PickupEventModel>,
    locationsById: Map<String, LocationModel>,
    showLocationTag: Boolean,
    modifier: Modifier = Modifier,
    onFractionClick: ((WasteFraction) -> Unit)? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val detailSlidePx = with(density) { 10.dp.roundToPx() }

    val today = remember { LocalDate.now(POLAND_ZONE) }
    val baseMonth = remember(today) { YearMonth.from(today) }
    val pagerState = rememberPagerState(
        initialPage = CALENDAR_BASE_PAGE,
        pageCount = { CALENDAR_PAGE_COUNT },
    )
    val visibleMonth = remember(pagerState.currentPage, baseMonth) {
        baseMonth.plusMonths((pagerState.currentPage - CALENDAR_BASE_PAGE).toLong())
    }

    // Light selection tick when user swipes to a new month
    var lastSettledPage by remember { mutableStateOf(CALENDAR_BASE_PAGE) }
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != lastSettledPage) {
            lastSettledPage = pagerState.settledPage
            haptics.tick()
        }
    }

    val pickupsByDate = remember(pickups) { pickups.groupBy { it.pickupDate } }
    val fractionsByDate = remember(pickupsByDate) {
        pickupsByDate.mapValues { (_, list) ->
            list.map { it.fraction }.distinct().sortedBy { it.sortRank }
        }
    }

    var selectedDate by remember(pickups) {
        val nearest = pickups.map { it.pickupDate }.filter { !it.isBefore(today) }.minOrNull() ?: today
        mutableStateOf(nearest)
    }

    val onDaySelected = remember(haptics) {
        { date: LocalDate ->
            haptics.tick()
            selectedDate = date
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, CalendarCardShape),
        shape = CalendarCardShape,
        color = AppColors.Surface,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        if (pagerState.currentPage > 0) {
                            haptics.tick()
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = pagerState.currentPage - 1,
                                    animationSpec = AppMotion.spatialSpring(reduceMotion),
                                )
                            }
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = strings.calendarGrid.prevMonthContentDesc,
                        tint = AppColors.InkPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                AnimatedContent(
                    targetState = visibleMonth,
                    transitionSpec = {
                        val dir = if (targetState.isAfter(initialState)) 1 else -1
                        (slideInHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { dir * it / 3 } +
                            fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                            (slideOutHorizontally(AppMotion.spatialIntOffset(reduceMotion)) { -dir * it / 3 } +
                                fadeOut(AppMotion.gentleFade(reduceMotion, 130)))
                    },
                    label = "monthTitleSlide",
                ) { month ->
                    Text(
                        text = PolishDateFormatter.monthYearHeader(month.year, month.monthValue),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        color = AppColors.InkPrimary,
                    )
                }

                IconButton(
                    onClick = {
                        if (pagerState.currentPage < CALENDAR_PAGE_COUNT - 1) {
                            haptics.tick()
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = pagerState.currentPage + 1,
                                    animationSpec = AppMotion.spatialSpring(reduceMotion),
                                )
                            }
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = strings.calendarGrid.nextMonthContentDesc,
                        tint = AppColors.InkPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                val weekdays = strings.calendarGrid.weekdaysHeader.takeIf { it.size == 7 } ?: PolishDayNames
                weekdays.forEach { d ->
                    Text(
                        text = d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.InkTertiary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Fixed 6-row height prevents vertical jitter when swiping between 5-week and 6-week months
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val month = remember(page, baseMonth) {
                    baseMonth.plusMonths((page - CALENDAR_BASE_PAGE).toLong())
                }
                val leadingEmpty = remember(month) { month.atDay(1).dayOfWeek.value - 1 }
                val totalDays = remember(month) { month.lengthOfMonth() }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (weekStart in 0 until 42 step 7) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (col in 0 until 7) {
                                val cellIndex = weekStart + col
                                val dayNum = cellIndex - leadingEmpty + 1
                                if (dayNum !in 1..totalDays) {
                                    Box(modifier = Modifier.weight(1f).aspectRatio(0.95f))
                                } else {
                                    val date = month.atDay(dayNum)
                                    val fractions = fractionsByDate[date].orEmpty()
                                    CalendarDayCell(
                                        date = date,
                                        dayNumText = dayNum.toString(),
                                        isToday = date == today,
                                        isSelected = date == selectedDate,
                                        isPast = date.isBefore(today),
                                        fractions = fractions,
                                        onSelectDate = onDaySelected,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
            Spacer(Modifier.height(12.dp))

            AnimatedContent(
                targetState = selectedDate,
                transitionSpec = {
                    (slideInVertically(AppMotion.smoothIntOffset(reduceMotion)) { detailSlidePx } +
                        fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                        (slideOutVertically(AppMotion.smoothIntOffset(reduceMotion)) { -detailSlidePx } +
                            fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
                },
                label = "selectedDayDetail",
            ) { selDate ->
                val dayEvents = pickupsByDate[selDate].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = PolishDateFormatter.fullWeekdayAndDate(selDate),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            color = AppColors.InkPrimary,
                        )
                        Text(
                            text = PolishDateFormatter.relativeCountdown(selDate, today),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (!selDate.isBefore(today)) AppColors.BrandRed else AppColors.InkTertiary,
                        )
                    }

                    if (dayEvents.isEmpty()) {
                        Text(
                            text = strings.calendarGrid.noPickupOnDay,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppColors.InkSecondary,
                        )
                    } else if (showLocationTag) {
                        val byLoc = remember(dayEvents) { dayEvents.groupBy { it.locationId } }
                        byLoc.forEach { (locId, evs) ->
                            val locName = locationsById[locId]?.name ?: strings.app.fallbackAddressName
                            val locFractions = remember(evs) {
                                evs.map { it.fraction }.distinct().sortedBy { it.sortRank }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = locName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkSecondary,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    locFractions.forEach { f ->
                                        FractionTag(
                                            fraction = f,
                                            onClick = onFractionClick?.let { cb -> { cb(f) } },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val uniqueFractions = fractionsByDate[selDate].orEmpty()
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uniqueFractions.forEach { f ->
                                FractionTag(
                                    fraction = f,
                                    onClick = onFractionClick?.let { cb -> { cb(f) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    dayNumText: String,
    isToday: Boolean,
    isSelected: Boolean,
    isPast: Boolean,
    fractions: List<WasteFraction>,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val cellBg = if (isSelected) AppColors.BrandRedSoft else Color.Transparent
    val circleBg = when {
        isSelected -> AppColors.BrandRed
        isToday -> AppColors.SurfaceSoft
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> Color.White
        isToday -> AppColors.BrandRed
        isPast -> AppColors.InkTertiary
        else -> AppColors.InkPrimary
    }
    // Single draw-phase scale animation instead of 3 color animators per cell across 3 pager pages
    val circleScaleState = animateFloatAsState(
        targetValue = if (isSelected && !reduceMotion) 1.06f else 1f,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "circleScale",
    )

    Column(
        modifier = modifier
            .aspectRatio(0.95f)
            .clip(CalendarCellShape)
            .background(cellBg)
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { onSelectDate(date) },
            )
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer {
                    val s = circleScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(circleBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = dayNumText,
                style = AppTextStyle(
                    fontSize = 14.sp,
                    fontWeight = if (isSelected || isToday || fractions.isNotEmpty()) {
                        FontWeight.SemiBold
                    } else FontWeight.Normal,
                    color = textColor,
                ),
            )
        }
        if (fractions.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val count = fractions.size.coerceAtMost(4)
                for (i in 0 until count) {
                    FractionColorDot(fraction = fractions[i], size = 5.5.dp)
                }
            }
        } else {
            Spacer(Modifier.size(5.5.dp))
        }
    }
}
