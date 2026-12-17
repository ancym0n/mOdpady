package pl.modpady.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.domain.model.FractionSegregationGuide
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.bouncyPress

/** Clean Apple iOS Light quick-reference sheet showing what goes in / stays out of a waste bin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FractionGuideSheet(
    fraction: WasteFraction,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val info = remember(fraction, strings) { FractionSegregationGuide.forFraction(fraction) }
    val indicator = Color(fraction.indicatorHex)
    val softBg = Color(fraction.tagBgHex)
    val closeInteraction = remember { MutableInteractionSource() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Fraction header card
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(indicator),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = fractionIcon(fraction),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = fraction.officialName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = AppColors.InkPrimary,
                    )
                    Text(
                        text = info.containerLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.InkSecondary,
                    )
                }
            }

            GuideListCard(
                title = strings.fractions.putInTitle,
                items = info.putIn,
                isPositive = true,
            )

            GuideListCard(
                title = strings.fractions.doNotPutInTitle,
                items = info.doNotPutIn,
                isPositive = false,
            )

            Spacer(Modifier.height(2.dp))

            Button(
                onClick = onDismiss,
                interactionSource = closeInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .bouncyPress(closeInteraction),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.BrandRed,
                    contentColor = Color.White,
                ),
            ) {
                Text(
                    text = strings.common.close,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun GuideListCard(
    title: String,
    items: List<String>,
    isPositive: Boolean,
) {
    val accent = if (isPositive) AppColors.SuccessGreen else AppColors.BrandRed
    val icon = if (isPositive) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            modifier = Modifier.padding(start = 6.dp),
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(18.dp)),
            shape = RoundedCornerShape(18.dp),
            color = AppColors.Surface,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { idx, line ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = AppColors.Hairline,
                            modifier = Modifier.padding(start = 44.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent.copy(alpha = 0.88f),
                            modifier = Modifier.padding(top = 1.dp).size(18.dp),
                        )
                        Text(
                            text = line,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = AppColors.InkPrimary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
