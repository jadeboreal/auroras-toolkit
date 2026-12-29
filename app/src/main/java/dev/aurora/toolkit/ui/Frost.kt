package dev.aurora.toolkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal data class WallpaperScene(
    val texture: ImageBitmap?,
    val cardTexture: ImageBitmap?,
    val viewport: IntSize,
    val background: Color,
    val dim: Float,
    val gradient: Brush?
)

internal val LocalWallpaperScene = staticCompositionLocalOf { WallpaperScene(null, null, IntSize.Zero, Color.Black, 0f, null) }

@Composable
internal fun FrostedBackdrop(
    modifier: Modifier = Modifier,
    tint: Float = 0.62f,
    surface: Color = LocalPalette.current.primary,
    card: Boolean = false
) {
    if (LocalThemeName.current.usesSquareCorners) {
        Spacer(modifier.background(surface.copy(alpha = 1f)))
        return
    }
    val scene = LocalWallpaperScene.current
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Spacer(
        modifier.clipToBounds().onGloballyPositioned { coordinates ->
            val position = coordinates.positionInRoot()
            if (position.x.isFinite() && position.y.isFinite()) {
                origin = IntOffset(position.x.roundToInt(), position.y.roundToInt())
            }
        }.drawBehind {
            val viewport = scene.viewport
            val texture = if (card) scene.cardTexture else scene.texture
            drawRect(surface.copy(alpha = 1f))
            if (viewport.width > 0 && viewport.height > 0) {
                if (texture != null) {
                    drawImage(
                        texture,
                        dstOffset = IntOffset(-origin.x, -origin.y),
                        dstSize = viewport,
                        filterQuality = FilterQuality.Medium
                    )
                    drawRect(Color.Black.copy(alpha = scene.dim))
                    drawRect(surface.copy(alpha = tint))
                } else if (scene.gradient != null) {
                    drawRect(scene.background)
                    translate(left = -origin.x.toFloat(), top = -origin.y.toFloat()) {
                        drawRect(scene.gradient, size = Size(viewport.width.toFloat(), viewport.height.toFloat()))
                    }
                    drawRect(surface.copy(alpha = tint))
                }
            }
        }
    )
}

internal fun Modifier.fadeScrollEdges(fromStart: () -> Float, fromEnd: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = 26.dp.toPx().coerceAtMost(size.height / 2f)
            if (edge <= 0f) return@drawWithContent
            val start = (fromStart() / edge).coerceIn(0f, 1f)
            val end = (fromEnd() / edge).coerceIn(0f, 1f)
            if (start > 0f) {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - start), Color.Black), endY = edge),
                    size = Size(size.width, edge),
                    blendMode = BlendMode.DstIn
                )
            }
            if (end > 0f) {
                val top = size.height - edge
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - end)),
                        startY = top, endY = size.height),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, edge),
                    blendMode = BlendMode.DstIn
                )
            }
        }

@Composable
internal fun CloseButton(onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "Close" }) {
        Canvas(Modifier.size(20.dp)) {
            val inset = 4.dp.toPx()
            val far = size.width - inset
            val stroke = 2.dp.toPx()
            drawLine(color, Offset(inset, inset), Offset(far, far), stroke, StrokeCap.Round)
            drawLine(color, Offset(far, inset), Offset(inset, far), stroke, StrokeCap.Round)
        }
    }
}
