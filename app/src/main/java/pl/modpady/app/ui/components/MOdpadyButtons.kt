package pl.modpady.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.ui.theme.AppTextStyle
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.bouncyPress
import pl.modpady.app.ui.theme.rememberAppHaptics

private val PrimaryBtnShape = RoundedCornerShape(14.dp)
private val SecondaryBtnShape = RoundedCornerShape(13.dp)

/**
 * Primary Apple-grade tactile CTA button (50dp height, 14dp squircle radius,
 * smooth loading crossfade, press compression, zero text wrapping).
 */
@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    painter: Painter? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = AppColors.BrandRed,
    contentColor: Color = Color.White,
    height: Dp = 50.dp,
) {
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val active = enabled && !loading

    Button(
        onClick = {
            if (active) {
                haptics.tick()
                onClick()
            }
        },
        enabled = active,
        interactionSource = interaction,
        modifier = modifier
            .height(height)
            .bouncyPress(interaction, enabled = active, pressedScale = 0.975f),
        shape = PrimaryBtnShape,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.42f),
            disabledContentColor = contentColor.copy(alpha = 0.85f),
        ),
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = {
                fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                    fadeOut(AppMotion.gentleFade(reduceMotion, 120))
            },
            label = "primaryBtnLoad",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (painter != null) {
                        Icon(
                            painter = painter,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                    } else if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        text = text,
                        style = AppTextStyle(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            letterSpacing = (-0.1).sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Calm iOS soft-tinted secondary button (46dp height, subtle tinted fill, zero heavy borders).
 */
@Composable
fun TintedActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    painter: Painter? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = AppColors.SurfaceSoft,
    contentColor: Color = AppColors.InkPrimary,
    height: Dp = 46.dp,
) {
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val active = enabled && !loading

    Button(
        onClick = {
            if (active) {
                haptics.tick()
                onClick()
            }
        },
        enabled = active,
        interactionSource = interaction,
        modifier = modifier
            .height(height)
            .bouncyPress(interaction, enabled = active, pressedScale = 0.975f),
        shape = SecondaryBtnShape,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.55f),
            disabledContentColor = contentColor.copy(alpha = 0.45f),
        ),
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = {
                fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                    fadeOut(AppMotion.gentleFade(reduceMotion, 120))
            },
            label = "tintedBtnLoad",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (painter != null) {
                        Icon(
                            painter = painter,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    } else if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = text,
                        style = AppTextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            letterSpacing = (-0.1).sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Crisp white hairline-bordered secondary button for calm settings and sheet actions.
 */
@Composable
fun SubtleOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    contentColor: Color = AppColors.InkPrimary,
    iconTint: Color = contentColor,
    height: Dp = 46.dp,
) {
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val active = enabled && !loading

    OutlinedButton(
        onClick = {
            if (active) {
                haptics.tick()
                onClick()
            }
        },
        enabled = active,
        interactionSource = interaction,
        modifier = modifier
            .height(height)
            .bouncyPress(interaction, enabled = active, pressedScale = 0.975f),
        shape = SecondaryBtnShape,
        border = BorderStroke(0.75.dp, AppColors.BorderStrong),
        contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AppColors.Surface,
            contentColor = contentColor,
        ),
    ) {
        AnimatedContent(
            targetState = loading,
            transitionSpec = {
                fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                    fadeOut(AppMotion.gentleFade(reduceMotion, 120))
            },
            label = "outlineBtnLoad",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = AppColors.BrandRed,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = text,
                        style = AppTextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            letterSpacing = (-0.1).sp,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Refined compact capsule pill for inline section header actions ("Edytuj", "Dodaj"). */
@Composable
fun CompactPillAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = AppColors.InkPrimary,
    iconTint: Color = AppColors.BrandRed,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(AppColors.Surface)
            .bouncyClickable(pressedScale = 0.95f, hapticTick = true, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            style = AppTextStyle(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = tint,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Apple iOS semantic rounded squircle icon badge for settings cards and sheet headers. */
@Composable
fun SquircleIconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tileSize: Dp = 34.dp,
    tint: Color = AppColors.BrandRed,
    background: Color = AppColors.BrandRedSoft,
) {
    val shape = RoundedCornerShape(tileSize * 0.30f)
    Box(
        modifier = modifier
            .size(tileSize)
            .clip(shape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(tileSize * 0.54f),
        )
    }
}

/** Painter overload of SquircleIconTile for custom 1.75dp-stroke vector icons. */
@Composable
fun SquircleIconTile(
    painter: Painter,
    modifier: Modifier = Modifier,
    tileSize: Dp = 34.dp,
    tint: Color = AppColors.BrandRed,
    background: Color = AppColors.BrandRedSoft,
) {
    val shape = RoundedCornerShape(tileSize * 0.30f)
    Box(
        modifier = modifier
            .size(tileSize)
            .clip(shape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(tileSize * 0.56f),
        )
    }
}
