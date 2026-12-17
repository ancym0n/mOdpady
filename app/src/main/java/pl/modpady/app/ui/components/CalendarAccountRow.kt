package pl.modpady.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable

/** Clean iOS-style calendar account row with snappy color/border transitions and spring checkmark. */
@Composable
fun CalendarAccountRow(
    calendar: DeviceCalendarInfo,
    selected: Boolean,
    showProviderSubtitle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current

    val primaryText = when {
        calendar.accountName.contains("@") &&
            (calendar.isPrimary || calendar.displayName.equals(calendar.accountName, ignoreCase = true)) ->
            calendar.accountName
        else -> calendar.displayName
    }

    val secondaryText = buildList {
        if (calendar.accountName.contains("@") && !primaryText.equals(calendar.accountName, ignoreCase = true)) {
            add(calendar.accountName)
        }
        if (showProviderSubtitle) {
            add(calendar.providerShort)
        }
    }.joinToString(", ").takeIf { it.isNotBlank() }

    val rowBg by animateColorAsState(
        targetValue = if (selected) AppColors.BrandRedSoft else AppColors.SurfaceSubtle,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "calRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) AppColors.BrandRed else AppColors.Hairline,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "calRowBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 1.dp else 0.5.dp,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "calRowBorderWidth",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) AppColors.InkPrimary else AppColors.InkPrimary.copy(alpha = 0.92f),
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "calRowTitleColor",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .bouncyClickable(hapticTick = true, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(
                width = borderWidth,
                color = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = primaryText,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (secondaryText != null) {
                Text(
                    text = secondaryText,
                    fontSize = 12.sp,
                    color = AppColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                (scaleIn(initialScale = 0.6f, animationSpec = AppMotion.snappySpring(reduceMotion)) +
                    fadeIn(AppMotion.gentleFade(reduceMotion))) togetherWith
                    (scaleOut(targetScale = 0.6f, animationSpec = AppMotion.snappySpring(reduceMotion)) +
                        fadeOut(AppMotion.gentleFade(reduceMotion, 120)))
            },
            label = "calCheckState",
        ) { isSel ->
            if (isSel) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = LocalAppStrings.current.common.selected,
                    tint = AppColors.BrandRed,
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
