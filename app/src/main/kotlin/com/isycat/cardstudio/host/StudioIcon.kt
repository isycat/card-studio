package com.isycat.cardstudio.host

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * cardSTUDIO's icon (studio-shell's app-icon-128.png, the exe's icon) as a vector, in the picture's pixels: a card
 * with a layers mark in front of a second card. The editor host draws it in the title bar, on every window and in the
 * taskbar. Its square is the picture's less [STUDIO_ICON_MARGIN] units on each side (coordinates are the picture's less
 * that margin), so the glyph fills it as other icons fill theirs.
 * StudioIconTest checks it against the picture.
 */
val StudioIcon: ImageVector =
    ImageVector.Builder("cardSTUDIO", 24.dp, 24.dp, VIEWPORT, VIEWPORT).apply {
        // The front card's outline.
        stroked(CARD_STROKE) {
            moveTo(26.5f, 26.75f)
            horizontalLineTo(68.5f)
            arcToRelative(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 5f)
            verticalLineTo(96.75f)
            arcToRelative(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, -5f, 5f)
            horizontalLineTo(26.5f)
            arcToRelative(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, -5f, -5f)
            verticalLineTo(31.75f)
            arcToRelative(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, -5f)
            close()
        }
        // The card behind: its top, right and bottom edges, where the front card leaves them showing.
        stroked(CARD_STROKE) {
            moveTo(40.6f, 14.25f)
            horizontalLineTo(89.3f)
            arcToRelative(5.35f, 5.35f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5.35f, 5.35f)
            verticalLineTo(84.05f)
            arcToRelative(5.35f, 5.35f, 0f, isMoreThanHalf = false, isPositiveArc = true, -5.35f, 5.35f)
            horizontalLineTo(82.4f)
        }
        // The layers mark: a filled diamond over two chevrons.
        path(fill = SolidColor(Color.Black)) {
            moveTo(47.4f, 50.25f)
            lineTo(64.95f, 59.3f)
            lineTo(47.4f, 68.35f)
            lineTo(29.9f, 59.3f)
            close()
        }
        for (top in listOf(69.95f, 80.55f)) {
            stroked(CHEVRON_STROKE, StrokeCap.Round) {
                moveTo(29.8f, top)
                lineTo(47.4f, top + 9.05f)
                lineTo(65f, top)
            }
        }
    }.build()

// The picture's margin round the glyph that the vector's square leaves out, on each side.
const val STUDIO_ICON_MARGIN = 6

private const val MARGIN = STUDIO_ICON_MARGIN.toFloat()
private const val VIEWPORT = 128f - 2 * MARGIN
private const val CARD_STROKE = 7f
private const val CHEVRON_STROKE = 5f

private fun ImageVector.Builder.stroked(width: Float, cap: StrokeCap = StrokeCap.Butt, lines: PathBuilder.() -> Unit) = path(
    stroke = SolidColor(Color.Black),
    strokeLineWidth = width,
    strokeLineCap = cap,
    strokeLineJoin = StrokeJoin.Round,
    pathBuilder = lines,
)
