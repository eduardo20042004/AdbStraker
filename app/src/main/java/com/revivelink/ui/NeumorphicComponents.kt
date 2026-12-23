package com.revivelink.ui

import android.graphics.Paint as AndroidPaint
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.ui.theme.AppThemePreset
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuAccentCoralBorder
import com.revivelink.ui.theme.NeuAccentCoralLight
import com.revivelink.ui.theme.NeuAccentCoralSoft
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuBorderSoft
import com.revivelink.ui.theme.NeuDarkShadow
import com.revivelink.ui.theme.NeuLightShadow
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSuccessBright
import com.revivelink.ui.theme.NeuSurface
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuSurfaceSunken
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary

/**
 * Draws realistic dual Neumorphic outer shadows (top-left light highlight + bottom-right cool shadow).
 * Uses hardware-accelerated Paint.setShadowLayer on API 28+ with soft layered fallback on API 26-27.
 */
@Composable
fun Modifier.neumorphicRaised(
    cornerRadius: Dp = 18.dp,
    shadowOffset: Dp = 5.dp,
    shadowBlur: Dp = 10.dp,
    backgroundColor: Color = NeuSurface,
    lightShadowColor: Color = NeuLightShadow.copy(alpha = 0.88f),
    darkShadowColor: Color = NeuDarkShadow.copy(alpha = 0.72f),
    isCircle: Boolean = false
): Modifier = this.drawBehind {
    val offsetPx = shadowOffset.toPx()
    val blurPx = shadowBlur.toPx()
    val radiusPx = if (isCircle) size.minDimension / 2f else cornerRadius.toPx()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas

            // Bottom-right dark shadow
            val darkPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = backgroundColor.toArgb()
                setShadowLayer(blurPx, offsetPx, offsetPx, darkShadowColor.toArgb())
            }
            nativeCanvas.drawRoundRect(
                0f, 0f, size.width, size.height, radiusPx, radiusPx, darkPaint
            )

            // Top-left bright light highlight
            val lightPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = backgroundColor.toArgb()
                setShadowLayer(blurPx, -offsetPx, -offsetPx, lightShadowColor.toArgb())
            }
            nativeCanvas.drawRoundRect(
                0f, 0f, size.width, size.height, radiusPx, radiusPx, lightPaint
            )
        }
    } else {
        drawRoundRect(
            color = darkShadowColor.copy(alpha = 0.35f),
            topLeft = Offset(offsetPx * 0.8f, offsetPx * 0.8f),
            size = size,
            cornerRadius = CornerRadius(radiusPx, radiusPx)
        )
        drawRoundRect(
            color = lightShadowColor.copy(alpha = 0.55f),
            topLeft = Offset(-offsetPx * 0.6f, -offsetPx * 0.6f),
            size = size,
            cornerRadius = CornerRadius(radiusPx, radiusPx)
        )
    }

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(backgroundColor, backgroundColor)
        ),
        size = size,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )
}

/**
 * Draws a recessed / sunken Neumorphic surface (ideal for text fields, tracks, and pressed buttons).
 */
@Composable
fun Modifier.neumorphicSunken(
    cornerRadius: Dp = 14.dp,
    backgroundColor: Color = NeuSurfaceSunken,
    lightShadowColor: Color = NeuLightShadow.copy(alpha = 0.85f),
    darkShadowColor: Color = NeuDarkShadow.copy(alpha = 0.58f)
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(backgroundColor)
    .drawWithContent {
        drawContent()
        val radiusPx = cornerRadius.toPx()
        val stroke = 2.dp.toPx()

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(darkShadowColor, Color.Transparent),
                start = Offset(0f, 0f),
                end = Offset(size.width * 0.35f, size.height * 0.55f)
            ),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = stroke * 1.4f)
        )

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, lightShadowColor),
                start = Offset(size.width * 0.55f, size.height * 0.45f),
                end = Offset(size.width, size.height)
            ),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = stroke)
        )
    }

@Composable
fun NeumorphicCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    shadowOffset: Dp = 5.dp,
    shadowBlur: Dp = 10.dp,
    backgroundColor: Color = NeuSurface,
    borderColor: Color = NeuBorderSoft,
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .neumorphicRaised(
                cornerRadius = cornerRadius,
                shadowOffset = shadowOffset,
                shadowBlur = shadowBlur,
                backgroundColor = backgroundColor
            )
            .clip(RoundedCornerShape(cornerRadius))
            .border(
                width = borderWidth,
                color = borderColor,
                shape = RoundedCornerShape(cornerRadius)
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun NeumorphicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    isAccentCoral: Boolean = false,
    isOutlinedCoral: Boolean = false,
    isSuccessTint: Boolean = false,
    cornerRadius: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "NeuBtnScale"
    )
    val shadowOffset by animateDpAsState(
        targetValue = if (isPressed || !enabled) 1.dp else 4.dp,
        animationSpec = spring(stiffness = 650f),
        label = "NeuBtnOffset"
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> NeuSurfaceSunken
            isAccentCoral -> NeuAccentCoral
            isSuccessTint -> NeuSuccess.copy(alpha = 0.14f)
            isPressed -> NeuSurfaceSunken
            isOutlinedCoral -> NeuSurfaceBright
            isSelected -> NeuSurfaceBright
            else -> NeuSurface
        },
        label = "NeuBtnBg"
    )

    val borderStroke = when {
        !enabled -> BorderStroke(1.dp, NeuDarkShadow.copy(alpha = 0.25f))
        isAccentCoral -> BorderStroke(1.dp, NeuAccentCoralLight.copy(alpha = 0.65f))
        isOutlinedCoral || (isSelected && !isSuccessTint) -> BorderStroke(1.5.dp, NeuAccentCoralBorder)
        isSuccessTint -> BorderStroke(1.5.dp, NeuSuccess.copy(alpha = 0.45f))
        else -> BorderStroke(1.dp, NeuBorderSoft)
    }

    val contentColor = when {
        !enabled -> NeuTextMuted
        isAccentCoral -> Color.White
        isOutlinedCoral -> NeuAccentCoral
        isSuccessTint -> NeuSuccess
        else -> NeuTextPrimary
    }

    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = if (isPressed || !enabled) {
        modifier
            .scale(scale)
            .defaultMinSize(minHeight = 48.dp)
            .neumorphicSunken(cornerRadius = cornerRadius, backgroundColor = bgColor)
    } else {
        modifier
            .scale(scale)
            .defaultMinSize(minHeight = 48.dp)
            .neumorphicRaised(
                cornerRadius = cornerRadius,
                shadowOffset = shadowOffset,
                shadowBlur = if (isAccentCoral) 12.dp else 8.dp,
                backgroundColor = bgColor,
                darkShadowColor = if (isAccentCoral) NeuAccentCoral.copy(alpha = 0.42f) else NeuDarkShadow.copy(alpha = 0.68f),
                lightShadowColor = NeuLightShadow.copy(alpha = 0.90f)
            )
    }

    Row(
        modifier = baseModifier
            .clip(shape)
            .border(borderStroke, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .then(
                if (isAccentCoral && enabled) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            colors = listOf(NeuAccentCoralLight, NeuAccentCoral)
                        )
                    )
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
fun NeumorphicIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isActive: Boolean = false,
    activeColor: Color = NeuAccentCoral,
    tint: Color = NeuTextSecondary,
    visualSize: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    isCircle: Boolean = false,
    cornerRadius: Dp = 13.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.93f else 1f,
        animationSpec = spring(stiffness = 750f),
        label = "NeuIconScale"
    )
    val shape: Shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)
    val effectiveTint = when {
        !enabled -> NeuTextMuted.copy(alpha = 0.55f)
        isActive -> activeColor
        else -> tint
    }
    val border = if (isActive) {
        BorderStroke(1.5.dp, activeColor.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, NeuBorderSoft)
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .scale(scale)
                .size(visualSize)
                .then(
                    if (isPressed) {
                        Modifier.neumorphicSunken(
                            cornerRadius = if (isCircle) visualSize / 2 else cornerRadius,
                            backgroundColor = NeuSurfaceSunken
                        )
                    } else {
                        Modifier.neumorphicRaised(
                            cornerRadius = cornerRadius,
                            shadowOffset = 3.5.dp,
                            shadowBlur = 7.dp,
                            backgroundColor = if (isActive) NeuSurfaceBright else NeuSurface,
                            isCircle = isCircle
                        )
                    }
                )
                .clip(shape)
                .border(border, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = effectiveTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun NeumorphicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .neumorphicSunken(cornerRadius = 14.dp, backgroundColor = NeuSurfaceSunken)
            .border(
                width = 1.dp,
                color = NeuBorderSoft,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = NeuTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = NeuTextMuted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                keyboardOptions = keyboardOptions,
                textStyle = LocalTextStyle.current.copy(
                    color = if (enabled) NeuTextPrimary else NeuTextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(NeuAccentCoral),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingContent()
        }
    }
}

@Composable
fun <T> NeumorphicSegmentedControl(
    options: List<T>,
    selectedOption: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    useCoralHighlight: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .neumorphicSunken(cornerRadius = 14.dp, backgroundColor = NeuBackground)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { option ->
            val selected = option == selectedOption
            val shape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .then(
                        if (selected) {
                            Modifier.neumorphicRaised(
                                cornerRadius = 11.dp,
                                shadowOffset = 2.5.dp,
                                shadowBlur = 5.dp,
                                backgroundColor = NeuSurfaceBright
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(shape)
                    .then(
                        if (selected && useCoralHighlight) {
                            Modifier.border(1.2.dp, NeuAccentCoralBorder, shape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = enabled) { onSelect(option) }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelProvider(option),
                    color = when {
                        selected && useCoralHighlight -> NeuAccentCoral
                        selected -> NeuTextPrimary
                        else -> NeuTextSecondary
                    },
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun NeumorphicToggleChip(
    label: String,
    isOn: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(999.dp)
    val dotColor = if (isOn) NeuSuccessBright else NeuTextMuted
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .neumorphicRaised(
                cornerRadius = 999.dp,
                shadowOffset = 3.dp,
                shadowBlur = 6.dp,
                backgroundColor = NeuSurface
            )
            .clip(shape)
            .border(1.dp, NeuBorderSoft, shape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$label: ",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = NeuTextPrimary,
            maxLines = 1
        )
        Text(
            text = if (isOn) "LIG." else "DESL.",
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (isOn) NeuSuccess else NeuTextMuted,
            maxLines = 1
        )
    }
}

@Composable
fun NeumorphicStatusPill(
    text: String,
    dotColor: Color,
    backgroundColor: Color = NeuSurface,
    textColor: Color = NeuTextPrimary,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, dotColor.copy(alpha = 0.25f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun NeumorphicSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            color = NeuTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
        trailing?.invoke()
    }
}

@Composable
fun ThemePresetSelector(
    selected: AppThemePreset,
    onSelect: (AppThemePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = AppThemePreset.entries.chunked(2)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { preset ->
                    val isSelected = preset == selected
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .neumorphicRaised(
                                cornerRadius = 14.dp,
                                shadowOffset = if (isSelected) 2.5.dp else 3.5.dp,
                                shadowBlur = 7.dp,
                                backgroundColor = if (isSelected) NeuSurfaceBright else NeuSurface
                            )
                            .clip(shape)
                            .border(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = if (isSelected) NeuAccentCoral else NeuBorderSoft,
                                shape = shape
                            )
                            .clickable { onSelect(preset) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(preset.swatchPrimary)
                                .border(1.5.dp, NeuBorderSoft, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(preset.swatchAccent)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.displayName,
                                color = if (isSelected) NeuAccentCoral else NeuTextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (preset.isDark) "Escuro" else "Claro",
                                color = NeuTextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
