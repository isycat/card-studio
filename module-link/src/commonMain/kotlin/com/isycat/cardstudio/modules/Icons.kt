@file:Suppress("MagicNumber") // The numbers name the calls and shapes in a message.

package com.isycat.cardstudio.modules

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter

/** Writes [icon]: its paths in plain colours and its groups. A path filled with a gradient is left out. */
internal fun MessageWriter.icon(icon: ImageVector) {
    string(icon.name)
    float(icon.defaultWidth.value)
    float(icon.defaultHeight.value)
    float(icon.viewportWidth)
    float(icon.viewportHeight)
    long(icon.tintColor.value.toLong())
    boolean(icon.autoMirror)
    group(icon.root)
}

internal fun MessageReader.icon(): ImageVector {
    val icon = ImageVector.Builder(string(), float().dp, float().dp, float(), float(), Color(long().toULong()), autoMirror = boolean())
    group { _, _, _, _, _, _, _, _, _ -> icon }
    return icon.build()
}

private fun MessageWriter.group(group: VectorGroup) {
    string(group.name)
    for (value in listOf(
        group.rotation,
        group.pivotX,
        group.pivotY,
        group.scaleX,
        group.scaleY,
        group.translationX,
        group.translationY,
    )) {
        float(value)
    }
    nodes(group.clipPathData)
    val drawn = group.filter { it is VectorGroup || (it is VectorPath && (it.fill ?: it.stroke) is SolidColor) }
    list(drawn) { node ->
        boolean(node is VectorGroup)
        if (node is VectorGroup) group(node) else path(node as VectorPath)
    }
}

private fun MessageReader.group(start: (String, Float, Float, Float, Float, Float, Float, Float, List<PathNode>) -> ImageVector.Builder) {
    val name = string()
    val icon = start(name, float(), float(), float(), float(), float(), float(), float(), nodes())
    list {
        if (boolean()) {
            group { child, rotation, pivotX, pivotY, scaleX, scaleY, x, y, clip ->
                icon.addGroup(child, rotation, pivotX, pivotY, scaleX, scaleY, x, y, clip)
            }
            icon.clearGroup()
        } else {
            path(icon)
        }
    }
}

private fun MessageWriter.path(path: VectorPath) {
    string(path.name)
    nodes(path.pathData)
    boolean(path.pathFillType == PathFillType.EvenOdd)
    colour((path.fill as? SolidColor)?.value)
    float(path.fillAlpha)
    colour((path.stroke as? SolidColor)?.value)
    float(path.strokeAlpha)
    float(path.strokeLineWidth)
    int(CAPS.indexOf(path.strokeLineCap))
    int(JOINS.indexOf(path.strokeLineJoin))
    float(path.strokeLineMiter)
    float(path.trimPathStart)
    float(path.trimPathEnd)
    float(path.trimPathOffset)
}

private fun MessageReader.path(icon: ImageVector.Builder) {
    val name = string()
    val nodes = nodes()
    val type = if (boolean()) PathFillType.EvenOdd else PathFillType.NonZero
    icon.addPath(
        nodes, type, name, colour()?.let(::SolidColor), float(), colour()?.let(::SolidColor), float(), float(),
        CAPS[int()], JOINS[int()], float(), float(), float(), float(),
    )
}

private val CAPS = listOf(StrokeCap.Butt, StrokeCap.Round, StrokeCap.Square)
private val JOINS = listOf(StrokeJoin.Miter, StrokeJoin.Round, StrokeJoin.Bevel)

private fun MessageWriter.colour(colour: Color?) {
    boolean(colour != null)
    if (colour != null) long(colour.value.toLong())
}

private fun MessageReader.colour(): Color? = if (boolean()) Color(long().toULong()) else null

private fun MessageWriter.nodes(nodes: List<PathNode>) = list(nodes) { node ->
    val (kind, values) = when (node) {
        is PathNode.Close -> 0 to floatArrayOf()
        is PathNode.RelativeMoveTo -> 1 to floatArrayOf(node.dx, node.dy)
        is PathNode.MoveTo -> 2 to floatArrayOf(node.x, node.y)
        is PathNode.RelativeLineTo -> 3 to floatArrayOf(node.dx, node.dy)
        is PathNode.LineTo -> 4 to floatArrayOf(node.x, node.y)
        is PathNode.RelativeHorizontalTo -> 5 to floatArrayOf(node.dx)
        is PathNode.HorizontalTo -> 6 to floatArrayOf(node.x)
        is PathNode.RelativeVerticalTo -> 7 to floatArrayOf(node.dy)
        is PathNode.VerticalTo -> 8 to floatArrayOf(node.y)
        is PathNode.RelativeCurveTo -> 9 to floatArrayOf(node.dx1, node.dy1, node.dx2, node.dy2, node.dx3, node.dy3)
        is PathNode.CurveTo -> 10 to floatArrayOf(node.x1, node.y1, node.x2, node.y2, node.x3, node.y3)
        is PathNode.RelativeReflectiveCurveTo -> 11 to floatArrayOf(node.dx1, node.dy1, node.dx2, node.dy2)
        is PathNode.ReflectiveCurveTo -> 12 to floatArrayOf(node.x1, node.y1, node.x2, node.y2)
        is PathNode.RelativeQuadTo -> 13 to floatArrayOf(node.dx1, node.dy1, node.dx2, node.dy2)
        is PathNode.QuadTo -> 14 to floatArrayOf(node.x1, node.y1, node.x2, node.y2)
        is PathNode.RelativeReflectiveQuadTo -> 15 to floatArrayOf(node.dx, node.dy)
        is PathNode.ReflectiveQuadTo -> 16 to floatArrayOf(node.x, node.y)
        is PathNode.RelativeArcTo -> 17 to floatArrayOf(
            node.horizontalEllipseRadius,
            node.verticalEllipseRadius,
            node.theta,
            node.isMoreThanHalf.toFloat(),
            node.isPositiveArc.toFloat(),
            node.arcStartDx,
            node.arcStartDy,
        )
        is PathNode.ArcTo -> 18 to floatArrayOf(
            node.horizontalEllipseRadius,
            node.verticalEllipseRadius,
            node.theta,
            node.isMoreThanHalf.toFloat(),
            node.isPositiveArc.toFloat(),
            node.arcStartX,
            node.arcStartY,
        )
    }
    int(kind)
    for (value in values) float(value)
}

private fun MessageReader.nodes(): List<PathNode> = list {
    when (val kind = int()) {
        0 -> PathNode.Close
        1 -> PathNode.RelativeMoveTo(float(), float())
        2 -> PathNode.MoveTo(float(), float())
        3 -> PathNode.RelativeLineTo(float(), float())
        4 -> PathNode.LineTo(float(), float())
        5 -> PathNode.RelativeHorizontalTo(float())
        6 -> PathNode.HorizontalTo(float())
        7 -> PathNode.RelativeVerticalTo(float())
        8 -> PathNode.VerticalTo(float())
        9 -> PathNode.RelativeCurveTo(float(), float(), float(), float(), float(), float())
        10 -> PathNode.CurveTo(float(), float(), float(), float(), float(), float())
        11 -> PathNode.RelativeReflectiveCurveTo(float(), float(), float(), float())
        12 -> PathNode.ReflectiveCurveTo(float(), float(), float(), float())
        13 -> PathNode.RelativeQuadTo(float(), float(), float(), float())
        14 -> PathNode.QuadTo(float(), float(), float(), float())
        15 -> PathNode.RelativeReflectiveQuadTo(float(), float())
        16 -> PathNode.ReflectiveQuadTo(float(), float())
        17 -> PathNode.RelativeArcTo(float(), float(), float(), float() != 0f, float() != 0f, float(), float())
        18 -> PathNode.ArcTo(float(), float(), float(), float() != 0f, float() != 0f, float(), float())
        else -> throw IllegalArgumentException("the path step $kind is not known")
    }
}

private fun Boolean.toFloat() = if (this) 1f else 0f

internal fun MessageWriter.float(value: Float) = int(value.toRawBits())

internal fun MessageReader.float(): Float = Float.fromBits(int())
