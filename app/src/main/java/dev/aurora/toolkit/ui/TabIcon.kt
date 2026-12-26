package dev.aurora.toolkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp

@Composable
internal fun TabIcon(page: Page?, color: Color, size: Dp) {
    val path = remember(page) {
        val data = when (page) {
            Page.HOME -> "M3 11 L12 3 L21 11 M5 9 V21 H19 V9 M10 21 V15 H14 V21"
            Page.DEVICE -> "M8 2 H16 Q18 2 18 4 V20 Q18 22 16 22 H8 Q6 22 6 20 V4 Q6 2 8 2 Z M10 5 H14 M11 19 H13"
            Page.SHIZUKU -> "M3 9 Q12 1 21 9 M6 12 Q12 7 18 12 M9 15 Q12 12 15 15 M12 18 V19"
            Page.BATTERY -> "M8 5 H10 V2 H14 V5 H16 V22 H8 Z M10 16 H14 M12 10 V13 M10.5 11.5 H13.5"
            Page.APPS -> "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z"
            Page.IMEI -> "M3 6 H21 V18 H3 Z M6 10 H10 M6 14 H10 M14 9 V15 M17 9 V15"
            Page.FLASH -> "M14 2 L4 14 H11 L10 22 L20 10 H13 Z"
            Page.INSTALL -> "M4 13 V20 H20 V13 M12 3 V15 M8 11 L12 15 L16 11"
            Page.POWER -> "M12 2 V11 M7 5 Q3 8 3 12 A9 9 0 0 0 21 12 Q21 8 17 5"
            Page.MIRROR -> "M3 4 H21 V17 H3 Z M8 21 H16 M12 17 V21 M7 13 L11 9 M11 13 L15 9"
            Page.VERIFY -> "M12 2 L20 5 V11 Q20 18 12 22 Q4 18 4 11 V5 Z M8 12 L11 15 L16 9"
            Page.FONT -> "M4 19 L10 5 L16 19 M6 15 H14 M16 12 H21 M18.5 12 V19"
            Page.SCREENTEST -> "M4 3 H20 V21 H4 Z M9 12 H15 M12 9 V15 M7 6 V7 M17 17 V18"
            Page.WATEREJECT -> "M12 2 C9 8 5 11 5 15 A7 7 0 0 0 19 15 C19 11 15 8 12 2 M9 16 Q10 19 13 18"
            Page.TERMINAL -> "M3 5 H21 V19 H3 Z M7 9 L10 12 L7 15 M13 15 H17"
            Page.SETTINGS -> "M9 3 H15 L16 6 L19 7 L21 10 L19 12 L20 15 L18 18 L15 18 L14 21 H10 L9 18 L6 18 L4 15 L5 12 L3 10 L5 7 L8 6 Z M15 12 A3 3 0 1 1 9 12 A3 3 0 1 1 15 12"
            Page.SOFTWARE_UPDATE -> "M12 3 V15 M8 11 L12 15 L16 11 M4 15 V21 H20 V15"
            Page.ABOUT_VERSION -> "M21 12 A9 9 0 1 1 3 12 A9 9 0 1 1 21 12 M12 11 V17 M12 7 V7.3"
            Page.APP_MANAGER -> "M3 5 H21 V19 H3 Z M7 9 H17 M7 13 H11 M15 15 H19"
            Page.APP_LAUNCHER -> "M11 5 H5 V19 H19 V13 M13 5 H19 V11 M19 5 L10 14"
            null -> "M5 12 H5.3 M12 12 H12.3 M19 12 H19.3"
        }
        PathParser().parsePathString(data).toPath()
    }
    Canvas(Modifier.size(size)) {
        scale(this.size.minDimension / 24f, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
