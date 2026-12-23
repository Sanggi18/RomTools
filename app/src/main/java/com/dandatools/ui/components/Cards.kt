package com.dandatools.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dandatools.ui.theme.Dimens
import com.dandatools.ui.theme.springPress
import kotlin.math.roundToInt

enum class ItemPosition { TOP, MIDDLE, BOTTOM, SINGLE }

fun positionOf(index: Int, count: Int): ItemPosition = when {
    count <= 1 -> ItemPosition.SINGLE
    index == 0 -> ItemPosition.TOP
    index == count - 1 -> ItemPosition.BOTTOM
    else -> ItemPosition.MIDDLE
}

fun groupItemShape(position: ItemPosition, cornerRadius: Dp = Dimens.card, innerRadius: Dp = 4.dp): RoundedCornerShape = when (position) {
    ItemPosition.SINGLE -> RoundedCornerShape(cornerRadius)
    ItemPosition.TOP -> RoundedCornerShape(cornerRadius, cornerRadius, innerRadius, innerRadius)
    ItemPosition.MIDDLE -> RoundedCornerShape(innerRadius)
    ItemPosition.BOTTOM -> RoundedCornerShape(innerRadius, innerRadius, cornerRadius, cornerRadius)
}

@Composable
fun FlatCard(
    position: ItemPosition,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dimens.card,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = groupItemShape(position, cornerRadius)
    val press = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .springPress(press)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(interactionSource = press, indication = ripple(), onClick = onClick) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = color),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) { content() }
}

@Composable
fun CardGroup(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.group)) { content() }
}

@Composable
fun IconBadge(icon: ImageVector, highlighted: Boolean = false, compact: Boolean = false, plain: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (plain) {
        Icon(imageVector = icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(Dimens.plainIcon))
        return
    }
    Surface(
        shape = RoundedCornerShape(Dimens.small),
        color = if (highlighted) colors.primaryContainer else colors.surfaceVariant,
        modifier = Modifier.size(if (compact) Dimens.badgeSmall else Dimens.badge)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) colors.onPrimaryContainer else colors.primary,
                modifier = Modifier.size(if (compact) Dimens.mark else Dimens.icon)
            )
        }
    }
}

@Composable
fun ActionRow(
    position: ItemPosition,
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    opensScreen: Boolean = false,
    plain: Boolean = false,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = { RowMark(opensScreen) }
) {
    FlatCard(position = position, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (subtitle == null) Dimens.row else Dimens.rowTall)
                .padding(horizontal = Dimens.inner, vertical = Dimens.item),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon, highlighted, plain = plain)
            Spacer(Modifier.width(Dimens.iconGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(Dimens.item))
            trailing()
        }
    }
}

@Composable
fun ToolTile(
    position: ItemPosition,
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    opensScreen: Boolean = false,
    fill: Boolean = false,
    onClick: () -> Unit
) {
    FlatCard(position = position, modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fill) Modifier.fillMaxHeight() else Modifier)
                .heightIn(min = Dimens.row)
                .padding(horizontal = Dimens.gap, vertical = Dimens.item),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon, compact = true)
            Spacer(Modifier.width(Dimens.tileGap))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            RowMark(opensScreen)
        }
    }
}

@Composable
fun RowMark(opensScreen: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (opensScreen) {
        Icon(imageVector = Icons.Rounded.ChevronRight, contentDescription = null, tint = color, modifier = Modifier.size(Dimens.mark))
    } else {
        Box(modifier = Modifier.size(Dimens.mark), contentAlignment = Alignment.Center) { Box(Modifier.size(Dimens.dot).clip(CircleShape).background(color)) }
    }
}

@Composable
fun SelectRow(
    position: ItemPosition,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    detail: String? = null,
    cornerRadius: Dp = Dimens.card,
    inDialog: Boolean = false,
    plain: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    FlatCard(
        position = position,
        cornerRadius = cornerRadius,
        color = if (inDialog && selected) colors.primaryContainer else colors.surfaceContainer,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.row)
                .padding(horizontal = Dimens.inner, vertical = Dimens.item),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                IconBadge(icon, selected, plain = plain)
                Spacer(Modifier.width(Dimens.iconGap))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) colors.primary else colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail != null) {
                    Text(text = detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            if (selected) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                )
            }
        }
    }
}

@Composable
fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() <= 0.5f
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = if (dark) Color(0xFFD4D4D8) else Color(0xFF71717A),
            uncheckedTrackColor = if (dark) Color(0xFF27272A) else Color(0xFFE4E4E7),
            uncheckedBorderColor = if (dark) Color(0xFF52525B) else Color(0xFFA1A1AA)
        )
    )
}

@Composable
fun SwitchRow(position: ItemPosition, title: String, checked: Boolean, onChange: (Boolean) -> Unit, inDialog: Boolean = false) {
    FlatCard(position = position, cornerRadius = if (inDialog) Dimens.dialogCard else Dimens.card, onClick = { onChange(!checked) }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.row)
                .padding(horizontal = Dimens.inner, vertical = Dimens.item),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.width(Dimens.item))
            AppSwitch(checked, onChange)
        }
    }
}

@Composable
fun OptionCard(position: ItemPosition, title: String, inDialog: Boolean = false, value: String? = null, content: @Composable () -> Unit) {
    FlatCard(position = position, cornerRadius = if (inDialog) Dimens.dialogCard else Dimens.card) {
        Column(
            modifier = Modifier.padding(Dimens.inner),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (value != null) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            content()
        }
    }
}

@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.item)) {
        options.forEach { (value, label) ->
            val active = value == selected
            Surface(
                onClick = { onSelect(value) },
                shape = RoundedCornerShape(Dimens.small),
                color = if (active) colors.primary else colors.surfaceVariant,
                contentColor = if (active) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .height(Dimens.segment)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val sliderColors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary, inactiveTrackColor = colors.surfaceVariant)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            interactionSource = source,
            colors = sliderColors,
            thumb = { SliderDefaults.Thumb(interactionSource = source, colors = sliderColors, thumbSize = DpSize(4.dp, 18.dp)) },
            modifier = Modifier.fillMaxWidth().height(28.dp)
        )
    }
}

@Composable
fun LevelSlider(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    AppSlider(value.toFloat(), range.first.toFloat()..range.last.toFloat(), (range.last - range.first - 1).coerceAtLeast(0)) { onChange(it.roundToInt()) }
}
