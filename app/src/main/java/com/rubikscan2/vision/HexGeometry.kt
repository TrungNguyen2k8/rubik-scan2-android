package com.rubikscan2.vision

import kotlin.math.max

data class Point2D(val x: Float, val y: Float)

/**
 * Exact coordinate conversion matching CameraX PreviewView.ScaleType.FILL_CENTER.
 */
object CoordinateMapper {
    fun imageToView(pt: Point2D, imgW: Float, imgH: Float, viewW: Float, viewH: Float): Point2D {
        if (imgW <= 0f || imgH <= 0f || viewW <= 0f || viewH <= 0f) return pt
        val scale = max(viewW / imgW, viewH / imgH)
        val offsetX = (viewW - imgW * scale) / 2f
        val offsetY = (viewH - imgH * scale) / 2f
        return Point2D(pt.x * scale + offsetX, pt.y * scale + offsetY)
    }

    fun viewToImage(pt: Point2D, imgW: Float, imgH: Float, viewW: Float, viewH: Float): Point2D {
        if (imgW <= 0f || imgH <= 0f || viewW <= 0f || viewH <= 0f) return pt
        val scale = max(viewW / imgW, viewH / imgH)
        val offsetX = (viewW - imgW * scale) / 2f
        val offsetY = (viewH - imgH * scale) / 2f
        return Point2D(
            ((pt.x - offsetX) / scale).coerceIn(0f, imgW - 1f),
            ((pt.y - offsetY) / scale).coerceIn(0f, imgH - 1f),
        )
    }
}
