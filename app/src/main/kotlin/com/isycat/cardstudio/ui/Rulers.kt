package com.isycat.cardstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import com.isycat.cardstudio.core.Units
import com.isycat.compose.components.RulerDefaults
import com.isycat.compose.components.Rulers as LibRulers

/** How thick the rulers along the top and left of the sheet are. */
val RulerSize: Dp = RulerDefaults.Thickness

/**
 * Millimetre rulers along the top and left edges of the preview, reading 0,0 at the page's top-left corner (negative
 * to the left of and above it, drawn faded). The page's extent is a lighter band, and [pointer], the pointer's
 * position over the preview, is marked on both.
 */
@Composable
fun Rulers(view: SheetView, pointer: Offset?, modifier: Modifier = Modifier) {
    LibRulers(
        origin = view.origin,
        pxPerUnit = view.scale * Units.PX_PER_MM.toFloat(),
        modifier = modifier,
        extent = Size(Units.pxToMm(view.page.width).toFloat(), Units.pxToMm(view.page.height).toFloat()),
        pointer = pointer,
        thickness = RulerSize,
    )
}
