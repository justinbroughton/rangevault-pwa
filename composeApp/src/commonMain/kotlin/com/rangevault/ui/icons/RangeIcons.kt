package com.rangevault.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight custom vector icon set so the WasmGC PWA stays compact and fast to boot offline.
 */
object RangeIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    val Target: ImageVector by lazy {
        icon("Target") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 2f); lineTo(12f, 6f)
                moveTo(12f, 18f); lineTo(12f, 22f)
                moveTo(2f, 12f); lineTo(6f, 12f)
                moveTo(18f, 12f); lineTo(22f, 12f)
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
                moveTo(12f, 4f)
                arcTo(8f, 8f, 0f, true, true, 11.99f, 4f)
                close()
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, true, true, 11.99f, 9f)
                close()
            }
        }
    }

    val Dashboard: ImageVector by lazy {
        icon("Dashboard") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 3f); lineTo(11f, 3f); lineTo(11f, 13f); lineTo(3f, 13f); close()
                moveTo(13f, 3f); lineTo(21f, 3f); lineTo(21f, 9f); lineTo(13f, 9f); close()
                moveTo(13f, 11f); lineTo(21f, 11f); lineTo(21f, 21f); lineTo(13f, 21f); close()
                moveTo(3f, 15f); lineTo(11f, 15f); lineTo(11f, 21f); lineTo(3f, 21f); close()
            }
        }
    }

    val MapPin: ImageVector by lazy {
        icon("MapPin") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 21f)
                curveTo(12f, 21f, 19f, 14.5f, 19f, 9.5f)
                arcTo(7f, 7f, 0f, true, false, 5f, 9.5f)
                curveTo(5f, 14.5f, 12f, 21f, 12f, 21f)
                close()
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
                moveTo(12f, 7f)
                arcTo(2.5f, 2.5f, 0f, true, true, 11.99f, 7f)
                close()
            }
        }
    }

    val Home: ImageVector by lazy {
        icon("Home") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 10.5f); lineTo(12f, 3f); lineTo(21f, 10.5f)
                moveTo(5.5f, 9.5f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 9.5f)
                moveTo(9.5f, 20f); lineTo(9.5f, 14f); lineTo(14.5f, 14f); lineTo(14.5f, 20f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        icon("Shield") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f)
                lineTo(20f, 5.5f)
                lineTo(20f, 11.5f)
                curveTo(20f, 16.5f, 16.5f, 20.5f, 12f, 22f)
                curveTo(7.5f, 20.5f, 4f, 16.5f, 4f, 11.5f)
                lineTo(4f, 5.5f)
                close()
            }
        }
    }

    val DataTransfer: ImageVector by lazy {
        icon("DataTransfer") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 16f); lineTo(7f, 4f)
                moveTo(3f, 8f); lineTo(7f, 4f); lineTo(11f, 8f)
                moveTo(17f, 8f); lineTo(17f, 20f)
                moveTo(13f, 16f); lineTo(17f, 20f); lineTo(21f, 16f)
            }
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.4f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19f, 12f); lineTo(5f, 12f)
                moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 20f); lineTo(8.5f, 19f); lineTo(19.5f, 8f); lineTo(16f, 4.5f); lineTo(5f, 15.5f); close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(9f, 4f); lineTo(15f, 4f)
                moveTo(6f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(18f, 7f)
                moveTo(10f, 11f); lineTo(10f, 16f)
                moveTo(14f, 11f); lineTo(14f, 16f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 8f); lineTo(7f, 8f); lineTo(9f, 5f); lineTo(15f, 5f); lineTo(17f, 8f); lineTo(21f, 8f)
                lineTo(21f, 19f); lineTo(3f, 19f); close()
                moveTo(12f, 10f)
                arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 10f)
                close()
            }
        }
    }

    val Wrench: ImageVector by lazy {
        icon("Wrench") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.7f, 6.3f)
                arcTo(1f, 1f, 0f, false, false, 14.7f, 7.7f)
                lineTo(16.3f, 9.3f)
                arcTo(1f, 1f, 0f, false, false, 17.7f, 9.3f)
                lineTo(20.5f, 6.5f)
                arcTo(6f, 6f, 0f, false, true, 12.5f, 14.5f)
                lineTo(5.8f, 21.2f)
                arcTo(2.12f, 2.12f, 0f, false, true, 2.8f, 18.2f)
                lineTo(9.5f, 11.5f)
                arcTo(6f, 6f, 0f, false, true, 17.5f, 3.5f)
                close()
            }
        }
    }

    val Sun: ImageVector by lazy {
        icon("Sun") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 2f); lineTo(12f, 4.5f)
                moveTo(12f, 19.5f); lineTo(12f, 22f)
                moveTo(2f, 12f); lineTo(4.5f, 12f)
                moveTo(19.5f, 12f); lineTo(22f, 12f)
                moveTo(4.9f, 4.9f); lineTo(6.7f, 6.7f)
                moveTo(17.3f, 17.3f); lineTo(19.1f, 19.1f)
                moveTo(19.1f, 4.9f); lineTo(17.3f, 6.7f)
                moveTo(6.7f, 17.3f); lineTo(4.9f, 19.1f)
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
                moveTo(12f, 8f)
                arcTo(4f, 4f, 0f, true, true, 11.99f, 8f)
                close()
            }
        }
    }

    val Moon: ImageVector by lazy {
        icon("Moon") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 14.5f)
                arcTo(8f, 8f, 0f, true, true, 9.5f, 4f)
                arcTo(6.2f, 6.2f, 0f, false, false, 20f, 14.5f)
                close()
            }
        }
    }

    val CloudDone: ImageVector by lazy {
        icon("CloudDone") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 19f)
                lineTo(18f, 19f)
                arcTo(4f, 4f, 0f, false, false, 18.5f, 11.1f)
                arcTo(5.5f, 5.5f, 0f, false, false, 7.8f, 9.2f)
                arcTo(4.2f, 4.2f, 0f, false, false, 6.5f, 19f)
                close()
                moveTo(9.5f, 14f); lineTo(11.3f, 15.8f); lineTo(15f, 12f)
            }
        }
    }

    val CloudOff: ImageVector by lazy {
        icon("CloudOff") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); lineTo(21f, 21f)
                moveTo(6.5f, 19f); lineTo(16f, 19f)
                moveTo(19.5f, 16.2f)
                arcTo(4f, 4f, 0f, false, false, 18.5f, 11.1f)
                arcTo(5.5f, 5.5f, 0f, false, false, 9.8f, 7.5f)
                moveTo(6.5f, 11f)
                arcTo(4.2f, 4.2f, 0f, false, false, 6.5f, 19f)
            }
        }
    }

    val SignOut: ImageVector by lazy {
        icon("SignOut") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10f, 4f); lineTo(5f, 4f); lineTo(5f, 20f); lineTo(10f, 20f)
                moveTo(15f, 8f); lineTo(20f, 12f); lineTo(15f, 16f)
                moveTo(20f, 12f); lineTo(9f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.4f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 12.5f); lineTo(9.5f, 17.5f); lineTo(19.5f, 6.5f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 3f); lineTo(22f, 20f); lineTo(2f, 20f); close()
                moveTo(12f, 10f); lineTo(12f, 14f)
                moveTo(12f, 17f); lineTo(12.01f, 17f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); lineTo(12f, 15f)
                moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
                moveTo(4f, 19f); lineTo(20f, 19f)
            }
        }
    }

    val Upload: ImageVector by lazy {
        icon("Upload") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 16f); lineTo(12f, 5f)
                moveTo(7.5f, 9.5f); lineTo(12f, 5f); lineTo(16.5f, 9.5f)
                moveTo(4f, 19f); lineTo(20f, 19f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f)
            }
        }
    }

    val Analytics: ImageVector by lazy {
        icon("Analytics") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); lineTo(3f, 20f); lineTo(21f, 20f)
                moveTo(6.5f, 15.5f); lineTo(10.5f, 11f); lineTo(14.5f, 13.5f); lineTo(19.5f, 7f)
            }
        }
    }

    val Timer: ImageVector by lazy {
        icon("Timer") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 2f); lineTo(15f, 2f)
                moveTo(12f, 6f)
                arcTo(8f, 8f, 0f, true, true, 11.99f, 6f)
                close()
                moveTo(12f, 14f); lineTo(15.5f, 10.5f)
            }
        }
    }

    val Calendar: ImageVector by lazy {
        icon("Calendar") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
                moveTo(8f, 2f); lineTo(8f, 6f)
                moveTo(16f, 2f); lineTo(16f, 6f)
                moveTo(4f, 10f); lineTo(20f, 10f)
            }
        }
    }

    val Mic: ImageVector by lazy {
        icon("Mic") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 5f)
                arcTo(3f, 3f, 0f, false, true, 15f, 5f)
                lineTo(15f, 11f)
                arcTo(3f, 3f, 0f, false, true, 9f, 11f)
                close()
                moveTo(5.5f, 10.5f)
                arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 10.5f)
                moveTo(12f, 17f); lineTo(12f, 21f)
                moveTo(8.5f, 21f); lineTo(15.5f, 21f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                close()
                moveTo(16.2f, 16.2f); lineTo(21f, 21f)
            }
        }
    }

    val SessionLog: ImageVector by lazy {
        icon("SessionLog") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 4f); lineTo(19f, 4f)
                arcTo(1f, 1f, 0f, false, true, 20f, 5f)
                lineTo(20f, 19f)
                arcTo(1f, 1f, 0f, false, true, 19f, 20f)
                lineTo(5f, 20f)
                arcTo(1f, 1f, 0f, false, true, 4f, 19f)
                lineTo(4f, 5f)
                arcTo(1f, 1f, 0f, false, true, 5f, 4f)
                close()
                moveTo(8f, 9f); lineTo(16f, 9f)
                moveTo(8f, 13f); lineTo(16f, 13f)
                moveTo(8f, 17f); lineTo(12.5f, 17f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 8.8f)
                arcTo(3.2f, 3.2f, 0f, true, true, 11.99f, 8.8f)
                close()
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, true, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
                lineTo(14.08f, 21f)
                arcTo(2f, 2f, 0f, true, true, 10.08f, 21f)
                lineTo(10.08f, 20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
                lineTo(7.12f, 19.79f)
                arcTo(2f, 2f, 0f, true, true, 4.29f, 16.96f)
                lineTo(4.35f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
                lineTo(3f, 14.08f)
                arcTo(2f, 2f, 0f, true, true, 3f, 10.08f)
                lineTo(3.09f, 10.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
                lineTo(4.21f, 7.12f)
                arcTo(2f, 2f, 0f, true, true, 7.04f, 4.29f)
                lineTo(7.1f, 4.35f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
                lineTo(9f, 4.68f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
                lineTo(10f, 3f)
                arcTo(2f, 2f, 0f, true, true, 14f, 3f)
                lineTo(14f, 3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, true, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                lineTo(19.32f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                lineTo(21f, 10f)
                arcTo(2f, 2f, 0f, true, true, 21f, 14f)
                lineTo(20.91f, 14f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val Sparkles: ImageVector by lazy {
        icon("Sparkles") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(14.2f, 9.8f); lineTo(21f, 12f); lineTo(14.2f, 14.2f)
                lineTo(12f, 21f); lineTo(9.8f, 14.2f); lineTo(3f, 12f); lineTo(9.8f, 9.8f); close()
                moveTo(19f, 3.5f); lineTo(19f, 6.5f)
                moveTo(17.5f, 5f); lineTo(20.5f, 5f)
            }
        }
    }
}
