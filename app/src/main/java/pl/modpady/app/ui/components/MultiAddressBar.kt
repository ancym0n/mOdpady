package pl.modpady.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable

@Immutable
data class MultiAddressPillItem(
    val id: String,
    val label: String,
    val countBadge: Int? = null,
    val isUrgent: Boolean = false,
)

/**
 * Unified Apple-style multi-address capsule rail:
 * - Scales cleanly from 1 to 10+ saved addresses without ever squishing or truncating city names
 * - Auto-scrolls smoothly to keep the active selection centered/visible
 * - Shows subtle 6dp crimson urgency dot on addresses with a pickup today or tomorrow
 * - Keeps adding another address 1 tap away via trailing "+ Dodaj adres" (1 addr) or "+" capsule (2+ addrs)
 */
@Composable
fun MultiAddressBar(
    items: List<MultiAddressPillItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val common = LocalAppStrings.current.common

    val selectedIndex = items.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex, items.size) {
        if (selectedIndex >= 0) {
            if (reduceMotion) {
                listState.scrollToItem(selectedIndex)
            } else {
                listState.animateScrollToItem(selectedIndex)
            }
        }
    }

    val isSingleAddress = items.size == 1

    if (isSingleAddress) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AddressCapsulePill(
                item = items.first(),
                selected = items.first().id == selectedId,
                onClick = { onSelect(items.first().id) },
            )
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(AppColors.Surface)
                    .bouncyClickable(pressedScale = 0.95f, hapticTick = true, onClick = onAdd)
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = common.addNextAddress,
                    tint = AppColors.BrandRed,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = common.addAddress,
                    style = AppTextStyle(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.InkPrimary,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        return
    }

    // 2+ addresses: horizontally scrollable pills + pinned trailing '+' button always reachable in 1 tap
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(items, key = { it.id }) { item ->
                AddressCapsulePill(
                    item = item,
                    selected = item.id == selectedId,
                    onClick = { onSelect(item.id) },
                )
            }
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(AppColors.Surface)
                .bouncyClickable(pressedScale = 0.93f, hapticTick = true, onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = common.addAddress,
                tint = AppColors.BrandRed,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AddressCapsulePill(
    item: MultiAddressPillItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) AppColors.BrandRedSoft else AppColors.Surface,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "addrPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) AppColors.BrandRed else AppColors.InkPrimary,
        animationSpec = AppMotion.snappySpring(reduceMotion),
        label = "addrPillFg",
    )

    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(bg)
            .bouncyClickable(pressedScale = 0.96f, hapticTick = true, onClick = onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (item.isUrgent) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(AppColors.BrandRed),
            )
        }
        Text(
            text = item.label,
            style = AppTextStyle(
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.countBadge != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (selected) AppColors.BrandRed.copy(alpha = 0.13f)
                        else AppColors.SurfaceSoft,
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.countBadge.toString(),
                    style = AppTextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) AppColors.BrandRed else AppColors.InkSecondary,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
