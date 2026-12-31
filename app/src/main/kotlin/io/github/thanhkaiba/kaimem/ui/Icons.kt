package io.github.thanhkaiba.kaimem.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The app's own icons: plain two-pixel pen strokes with round ends, on a 24 grid, so they sit
 * with the hand-drawn checkbox that is the app's mark.
 */
object KaiIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.stroke(width: Float = 2f, block: PathBuilder.() -> Unit) = path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )

    private fun ImageVector.Builder.fill(block: PathBuilder.() -> Unit) = path(
        fill = SolidColor(Color.Black),
        pathBuilder = block,
    )

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, false, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, false, -2 * r, 0f)
    }

    private fun PathBuilder.roundRect(left: Float, top: Float, right: Float, bottom: Float, r: Float) {
        moveTo(left + r, top)
        lineTo(right - r, top)
        arcToRelative(r, r, 0f, false, true, r, r)
        lineTo(right, bottom - r)
        arcToRelative(r, r, 0f, false, true, -r, r)
        lineTo(left + r, bottom)
        arcToRelative(r, r, 0f, false, true, -r, -r)
        lineTo(left, top + r)
        arcToRelative(r, r, 0f, false, true, r, -r)
        close()
    }

    private fun PathBuilder.dot(x: Float, y: Float) {
        moveTo(x, y)
        lineToRelative(0.01f, 0f)
    }

    val Check = icon("check") { stroke(2.4f) { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) } }

    val Close = icon("close") { stroke { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) } }

    val Back = icon("back") { stroke { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) } }

    val Plus = icon("plus") { stroke { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }

    val ChevronRight = icon("chevron") { stroke { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) } }

    val List = icon("list") {
        stroke {
            moveTo(9f, 7f); lineTo(20f, 7f)
            moveTo(9f, 12f); lineTo(20f, 12f)
            moveTo(9f, 17f); lineTo(20f, 17f)
        }
        stroke(2.6f) { dot(4.5f, 7f); dot(4.5f, 12f); dot(4.5f, 17f) }
    }

    /** Two sliders: settings without the fuss of a gear. */
    val Settings = icon("settings") {
        stroke {
            moveTo(4f, 8f); lineTo(11f, 8f)
            moveTo(17f, 8f); lineTo(20f, 8f)
            circle(14f, 8f, 2.5f)
            moveTo(4f, 16f); lineTo(7f, 16f)
            moveTo(13f, 16f); lineTo(20f, 16f)
            circle(10f, 16f, 2.5f)
        }
    }

    val Camera = icon("camera") {
        stroke {
            moveTo(6f, 7f)
            lineTo(8.2f, 7f)
            lineTo(9.5f, 5f)
            lineTo(14.5f, 5f)
            lineTo(15.8f, 7f)
            lineTo(18f, 7f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
            lineTo(20f, 17f)
            arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
            lineTo(6f, 19f)
            arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
            lineTo(4f, 9f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
            close()
            circle(12f, 13f, 3.2f)
        }
    }

    val Mic = icon("mic") {
        stroke {
            roundRect(9f, 3f, 15f, 14f, 3f)
            moveTo(6f, 11f)
            arcToRelative(6f, 6f, 0f, false, false, 12f, 0f)
            moveTo(12f, 17f); lineTo(12f, 21f)
        }
    }

    val Pencil = icon("pencil") {
        stroke {
            moveTo(5f, 19f); lineTo(6f, 15f); lineTo(16f, 5f); lineTo(19f, 8f); lineTo(9f, 18f); close()
            moveTo(14f, 7f); lineTo(17f, 10f)
        }
    }

    val Clock = icon("clock") { stroke { circle(12f, 12f, 8f); moveTo(12f, 8f); lineTo(12f, 12f); lineTo(15f, 14f) } }

    val Calendar = icon("calendar") {
        stroke {
            roundRect(4f, 6f, 20f, 20f, 2.5f)
            moveTo(4f, 10.5f); lineTo(20f, 10.5f)
            moveTo(8f, 4f); lineTo(8f, 7f)
            moveTo(16f, 4f); lineTo(16f, 7f)
        }
    }

    val Play = icon("play") { fill { moveTo(8.5f, 5.5f); lineTo(18.5f, 12f); lineTo(8.5f, 18.5f); close() } }

    val Bell = icon("bell") {
        stroke {
            moveTo(6f, 17f)
            lineTo(6f, 11f)
            arcToRelative(6f, 6f, 0f, false, true, 12f, 0f)
            lineTo(18f, 17f)
            moveTo(4f, 17f); lineTo(20f, 17f)
            moveTo(10.5f, 20.5f); lineTo(13.5f, 20.5f)
        }
    }

    val Image = icon("image") {
        stroke {
            roundRect(4f, 5f, 20f, 19f, 2.5f)
            moveTo(4.5f, 16f); lineTo(9f, 11.5f); lineTo(12.5f, 15f); lineTo(15f, 12.5f); lineTo(19.5f, 17f)
            circle(15.5f, 9.3f, 1.1f)
        }
    }

    val Key = icon("key") {
        stroke {
            circle(8f, 15.5f, 3.5f)
            moveTo(10.5f, 13f); lineTo(19f, 4.5f)
            moveTo(15.5f, 8f); lineTo(18f, 10.5f)
        }
    }

    /** A four-point spark for things a model wrote. */
    val Spark = icon("spark") {
        stroke(1.8f) {
            moveTo(12f, 4f)
            lineTo(13.7f, 10.3f); lineTo(20f, 12f); lineTo(13.7f, 13.7f)
            lineTo(12f, 20f); lineTo(10.3f, 13.7f); lineTo(4f, 12f); lineTo(10.3f, 10.3f)
            close()
        }
    }

    /** The empty checkbox as drawn in the notebook. */
    val Box = icon("box") { stroke { roundRect(4.5f, 4.5f, 19.5f, 19.5f, 3.5f) } }
}
