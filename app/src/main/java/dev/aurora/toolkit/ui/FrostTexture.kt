package dev.aurora.toolkit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class FrostTexture(val wallpaper: Any, val viewport: IntSize, val bitmap: ImageBitmap)

@Composable
internal fun rememberFrostTexture(
    wallpaper: Any?,
    viewport: IntSize,
    background: Color,
    wallpaperBlur: Float,
    surfaceBlur: Float = 32f
): ImageBitmap? {
    val context = LocalContext.current
    val blurPixels = with(LocalDensity.current) {
        sqrt((surfaceBlur * surfaceBlur + wallpaperBlur * wallpaperBlur)).dp.toPx()
    }
    val texture by produceState<FrostTexture?>(null, wallpaper, viewport, background, blurPixels) {
        if (wallpaper == null || viewport.width <= 0 || viewport.height <= 0) {
            value = null
            return@produceState
        }
        // Every frosted surface samples the same small, screen-aligned image.
        val scale = (512f / max(viewport.width, viewport.height)).coerceAtMost(1f)
        val width = (viewport.width * scale).roundToInt().coerceAtLeast(1)
        val height = (viewport.height * scale).roundToInt().coerceAtLeast(1)
        val request = ImageRequest.Builder(context)
            .data(wallpaper)
            .size(width, height)
            .scale(Scale.FILL)
            .allowHardware(false)
            .build()
        val loaded = context.imageLoader.execute(request) as? SuccessResult ?: return@produceState
        val bitmap = withContext(Dispatchers.Default) {
            val drawable = (loaded.drawable.constantState?.newDrawable(context.resources) ?: loaded.drawable).mutate()
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            canvas.drawColor(background.toArgb())
            val originalWidth = drawable.intrinsicWidth.coerceAtLeast(1)
            val originalHeight = drawable.intrinsicHeight.coerceAtLeast(1)
            val crop = max(width.toFloat() / originalWidth, height.toFloat() / originalHeight)
            val drawnWidth = (originalWidth * crop).roundToInt()
            val drawnHeight = (originalHeight * crop).roundToInt()
            val left = (width - drawnWidth) / 2
            val top = (height - drawnHeight) / 2
            drawable.setBounds(left, top, left + drawnWidth, top + drawnHeight)
            drawable.draw(canvas)
            val pixels = IntArray(width * height)
            image.getPixels(pixels, 0, width, 0, 0, width, height)
            blurArgb(pixels, width, height, (blurPixels * scale * 0.55f).roundToInt().coerceAtLeast(1))
            image.setPixels(pixels, 0, width, 0, 0, width, height)
            image.asImageBitmap()
        }
        value = FrostTexture(wallpaper, viewport, bitmap)
    }
    return texture?.takeIf { it.wallpaper == wallpaper && it.viewport == viewport }?.bitmap
}

/** Three separable box passes approximate a smooth blur with work proportional to the image size. */
internal fun blurArgb(pixels: IntArray, width: Int, height: Int, radius: Int) {
    require(width > 0 && height > 0 && pixels.size == width * height)
    if (radius <= 0) return
    val scratch = IntArray(pixels.size)
    repeat(3) {
        blurRows(pixels, scratch, width, height, radius.coerceAtMost(width - 1), rowStride = width, step = 1)
        blurRows(scratch, pixels, height, width, radius.coerceAtMost(height - 1), rowStride = 1, step = width)
    }
}

private fun blurRows(
    source: IntArray,
    destination: IntArray,
    length: Int,
    rows: Int,
    radius: Int,
    rowStride: Int,
    step: Int
) {
    val samples = radius * 2 + 1
    for (row in 0 until rows) {
        val start = row * rowStride
        var red = 0
        var green = 0
        var blue = 0
        for (sample in -radius..radius) {
            val pixel = source[start + sample.coerceIn(0, length - 1) * step]
            red += pixel shr 16 and 255
            green += pixel shr 8 and 255
            blue += pixel and 255
        }
        for (column in 0 until length) {
            destination[start + column * step] = 0xff000000.toInt() or
                ((red / samples) shl 16) or ((green / samples) shl 8) or (blue / samples)
            val leaving = source[start + (column - radius).coerceIn(0, length - 1) * step]
            val entering = source[start + (column + radius + 1).coerceIn(0, length - 1) * step]
            red += (entering shr 16 and 255) - (leaving shr 16 and 255)
            green += (entering shr 8 and 255) - (leaving shr 8 and 255)
            blue += (entering and 255) - (leaving and 255)
        }
    }
}
