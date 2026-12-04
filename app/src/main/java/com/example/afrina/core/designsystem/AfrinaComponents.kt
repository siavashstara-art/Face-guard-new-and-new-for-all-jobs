package com.example.afrina.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.afrina.core.i18n.LocalAfrinaStrings
import com.example.afrina.core.model.ImplementationOrigin
import com.example.afrina.core.model.PipelineStatus
import com.example.afrina.core.model.ProjectHealthStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun goldMetallicBrush(): Brush = Brush.linearGradient(
    colors = listOf(
        AfrinaPalette.GoldLeafBright,
        AfrinaPalette.GoldRoyal,
        AfrinaPalette.GoldBurnished,
        AfrinaPalette.GoldRoyal,
    )
)

@Composable
fun AfrinaGoldCrest(
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) * 0.44f

        val hexPath = Path().apply {
            for (i in 0 until 6) {
                val angleRad = (60.0 * i - 90.0) * PI / 180.0
                val x = cx + (radius * cos(angleRad)).toFloat()
                val y = cy + (radius * sin(angleRad)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        drawPath(
            path = hexPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    AfrinaPalette.GoldRoyal.copy(alpha = 0.28f),
                    AfrinaPalette.ObsidianVoid,
                ),
                center = Offset(cx, cy),
                radius = radius,
            ),
        )

        val metallicStroke = Brush.linearGradient(
            colors = listOf(
                AfrinaPalette.GoldLeafBright,
                AfrinaPalette.GoldRoyal,
                AfrinaPalette.GoldBurnished,
                AfrinaPalette.GoldLeafBright,
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )

        drawPath(
            path = hexPath,
            brush = metallicStroke,
            style = Stroke(width = w * 0.065f, join = StrokeJoin.Round),
        )

        // Geometric "A" monogram inside crest
        val aPath = Path().apply {
            moveTo(cx, cy - radius * 0.56f)
            lineTo(cx - radius * 0.42f, cy + radius * 0.44f)
            moveTo(cx, cy - radius * 0.56f)
            lineTo(cx + radius * 0.42f, cy + radius * 0.44f)
            moveTo(cx - radius * 0.24f, cy + radius * 0.10f)
            lineTo(cx + radius * 0.24f, cy + radius * 0.10f)
        }
        drawPath(
            path = aPath,
            brush = metallicStroke,
            style = Stroke(width = w * 0.06f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AfrinaPalette.GoldLeafBright, AfrinaPalette.GoldRoyal),
            ),
            radius = w * 0.065f,
            center = Offset(cx, cy - radius * 0.12f),
        )
    }
}

@Composable
fun AfrinaStudioHeroBanner(
    title: String,
    subtitle: String,
    badgeOrigin: ImplementationOrigin,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.3.dp, goldMetallicBrush()),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AfrinaPalette.GoldRoyal.copy(alpha = 0.20f),
                                AfrinaPalette.GoldBurnished.copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.16f, size.height * 0.25f),
                            radius = size.maxDimension * 0.58f,
                        ),
                        radius = size.maxDimension * 0.58f,
                        center = Offset(size.width * 0.16f, size.height * 0.25f),
                    )
                }
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            AfrinaPalette.GoldRoyal.copy(alpha = 0.16f),
                            AfrinaPalette.OnyxCard,
                            Color.Transparent,
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AfrinaGoldCrest(size = 36.dp)
                        MonoChip(text = "AFRINA • GOLD EDITION")
                    }
                    OriginBadge(origin = badgeOrigin)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun AfrinaSurfaceCard(
    modifier: Modifier = Modifier,
    highlightColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val targetBorder = highlightColor?.copy(alpha = 0.45f)
        ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.78f)
    val borderColor by animateColorAsState(
        targetValue = targetBorder,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "afrinaCardBorder",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            (highlightColor ?: AfrinaPalette.GoldRoyal).copy(alpha = if (highlightColor != null) 0.08f else 0.03f),
                            Color.Transparent,
                        )
                    )
                )
                .padding(horizontal = 18.dp, vertical = 16.dp),
            content = content,
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = if (mono) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun OriginBadge(origin: ImplementationOrigin, modifier: Modifier = Modifier) {
    val strings = LocalAfrinaStrings.current
    val (label, color) = when (origin) {
        ImplementationOrigin.LOCAL_PERSISTED -> strings.badgeLocalRoom to AfrinaPalette.SageHealthy
        ImplementationOrigin.SIMULATED_PHASE_0 -> strings.badgeSimulated to AfrinaPalette.BronzeSimulated
        ImplementationOrigin.PLANNED_REMOTE -> strings.badgePlanned to AfrinaPalette.OchreWarning
    }
    StatusPill(label = label, color = color, modifier = modifier)
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    origin: ImplementationOrigin? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Surface(
                modifier = Modifier.size(32.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (origin != null) {
                OriginBadge(origin = origin)
            }
        }
        if (actionLabel != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun KpiMetricTile(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.minimumInteractiveComponentSize(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
        border = BorderStroke(1.1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent.copy(alpha = 0.12f),
                            Color.Transparent,
                        )
                    )
                )
                .padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    modifier = Modifier.size(32.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.18f),
                    border = BorderStroke(0.8.dp, accent.copy(alpha = 0.45f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun healthColor(status: ProjectHealthStatus): Color =
    when (status) {
        ProjectHealthStatus.HEALTHY -> AfrinaPalette.SageHealthy
        ProjectHealthStatus.WARNING -> AfrinaPalette.OchreWarning
        ProjectHealthStatus.DEGRADED -> AfrinaPalette.RustAlert
        ProjectHealthStatus.IDLE -> AfrinaPalette.WarmTaupe
    }

@Composable
fun pipelineColor(status: PipelineStatus): Color =
    when (status) {
        PipelineStatus.PASSED -> AfrinaPalette.SageHealthy
        PipelineStatus.RUNNING -> AfrinaPalette.TerracottaCopper
        PipelineStatus.FAILED -> AfrinaPalette.RustAlert
        PipelineStatus.QUEUED -> AfrinaPalette.OchreWarning
    }

@Composable
fun MonoChip(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
