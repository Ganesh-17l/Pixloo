package com.framewall.app.ui.crop

import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.NormalizedCropRect
import kotlin.math.max

/**
 * Immutable user pan/zoom transform inside the widget crop viewport.
 */
data class CropTransformState(
    val userZoom: Float = MIN_ZOOM,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    companion object {
        const val MIN_ZOOM: Float = 1f
        const val MAX_ZOOM: Float = 4f
    }
}

/**
 * Exact, strictly uniform scale & bounds metrics guaranteeing zero stretching for any
 * aspect ratio or orthogonal rotation.
 */
data class CropLayoutMetrics(
    val effWidth: Float,
    val effHeight: Float,
    val baseCoverScale: Float,
    val totalScale: Float,
    val scaleX: Float,
    val scaleY: Float,
    val displayedWidth: Float,
    val displayedHeight: Float,
    val maxPanX: Float,
    val maxPanY: Float,
    val clampedPanX: Float,
    val clampedPanY: Float,
)

/**
 * Pure Kotlin bidirectional crop & viewport math (`NormalizedCropRect` <-> `(userZoom, panX, panY)`).
 */
object CropViewportMath {

    fun effectiveDimensions(
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
    ): Pair<Float, Float> {
        val safeW = srcWidth.coerceAtLeast(1).toFloat()
        val safeH = srcHeight.coerceAtLeast(1).toFloat()
        val rot = FramePhotoItem.normalizeRotationDegrees(rotationDegrees)
        return if (rot % 180 == 0) {
            safeW to safeH
        } else {
            safeH to safeW
        }
    }

    fun computeMetrics(
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
        userZoom: Float,
        panX: Float = 0f,
        panY: Float = 0f,
    ): CropLayoutMetrics {
        val (effW, effH) = effectiveDimensions(srcWidth, srcHeight, rotationDegrees)
        val safeViewW = viewportWidth.coerceAtLeast(1f)
        val safeViewH = viewportHeight.coerceAtLeast(1f)

        val baseCoverScale = max(safeViewW / effW, safeViewH / effH)
        val clampedZoom = userZoom.coerceIn(CropTransformState.MIN_ZOOM, CropTransformState.MAX_ZOOM)
        val totalScale = baseCoverScale * clampedZoom

        val displayedW = effW * totalScale
        val displayedH = effH * totalScale
        val maxPanX = max(0f, (displayedW - safeViewW) / 2f)
        val maxPanY = max(0f, (displayedH - safeViewH) / 2f)

        return CropLayoutMetrics(
            effWidth = effW,
            effHeight = effH,
            baseCoverScale = baseCoverScale,
            totalScale = totalScale,
            scaleX = totalScale,
            scaleY = totalScale,
            displayedWidth = displayedW,
            displayedHeight = displayedH,
            maxPanX = maxPanX,
            maxPanY = maxPanY,
            clampedPanX = panX.coerceIn(-maxPanX, maxPanX),
            clampedPanY = panY.coerceIn(-maxPanY, maxPanY),
        )
    }

    fun clampTransform(
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
        userZoom: Float,
        panX: Float,
        panY: Float,
    ): CropTransformState {
        val m = computeMetrics(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = userZoom,
            panX = panX,
            panY = panY,
        )
        return CropTransformState(
            userZoom = userZoom.coerceIn(CropTransformState.MIN_ZOOM, CropTransformState.MAX_ZOOM),
            panX = m.clampedPanX,
            panY = m.clampedPanY,
        )
    }

    fun applyGesture(
        current: CropTransformState,
        centroidRelX: Float,
        centroidRelY: Float,
        panDeltaX: Float,
        panDeltaY: Float,
        zoomChange: Float,
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
    ): CropTransformState {
        val oldZoom = current.userZoom.coerceIn(CropTransformState.MIN_ZOOM, CropTransformState.MAX_ZOOM)
        val newZoom = (oldZoom * zoomChange).coerceIn(
            CropTransformState.MIN_ZOOM,
            CropTransformState.MAX_ZOOM,
        )
        val ratio = newZoom / oldZoom
        val rawPanX = (current.panX - centroidRelX) * ratio + centroidRelX + panDeltaX
        val rawPanY = (current.panY - centroidRelY) * ratio + centroidRelY + panDeltaY
        return clampTransform(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = newZoom,
            panX = rawPanX,
            panY = rawPanY,
        )
    }

    fun rotateAndClampTransform(
        current: CropTransformState,
        clockwise: Boolean,
        srcWidth: Int,
        srcHeight: Int,
        nextRotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
    ): CropTransformState {
        val rotatedPanX = if (clockwise) -current.panY else current.panY
        val rotatedPanY = if (clockwise) current.panX else -current.panX
        return clampTransform(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = nextRotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = current.userZoom,
            panX = rotatedPanX,
            panY = rotatedPanY,
        )
    }

    fun toNormalizedCropRect(
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
        userZoom: Float,
        panX: Float,
        panY: Float,
    ): NormalizedCropRect {
        if (srcWidth <= 0 || srcHeight <= 0 || viewportWidth <= 0f || viewportHeight <= 0f) {
            return NormalizedCropRect()
        }
        val m = computeMetrics(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = userZoom,
            panX = panX,
            panY = panY,
        )
        val imgLeft = viewportWidth * 0.5f - m.displayedWidth * 0.5f + m.clampedPanX
        val imgTop = viewportHeight * 0.5f - m.displayedHeight * 0.5f + m.clampedPanY

        val normLeft = ((0f - imgLeft) / m.displayedWidth).coerceIn(0f, 1f)
        val normTop = ((0f - imgTop) / m.displayedHeight).coerceIn(0f, 1f)
        val normRight = ((viewportWidth - imgLeft) / m.displayedWidth).coerceIn(0f, 1f)
        val normBottom = ((viewportHeight - imgTop) / m.displayedHeight).coerceIn(0f, 1f)

        return NormalizedCropRect(
            left = normLeft,
            top = normTop,
            right = normRight,
            bottom = normBottom,
        ).sanitized()
    }

    fun fromNormalizedCropRect(
        crop: NormalizedCropRect?,
        fallbackAnchor: CropAnchor,
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int,
        viewportWidth: Float,
        viewportHeight: Float,
    ): CropTransformState {
        if (srcWidth <= 0 || srcHeight <= 0 || viewportWidth <= 0f || viewportHeight <= 0f) {
            return CropTransformState()
        }
        if (crop == null) {
            val base = computeMetrics(
                srcWidth = srcWidth,
                srcHeight = srcHeight,
                rotationDegrees = rotationDegrees,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                userZoom = CropTransformState.MIN_ZOOM,
            )
            val initialPanY = when (fallbackAnchor) {
                CropAnchor.TOP -> base.maxPanY * 0.76f
                CropAnchor.CENTER -> 0f
                CropAnchor.BOTTOM -> -base.maxPanY * 0.76f
            }
            return CropTransformState(
                userZoom = CropTransformState.MIN_ZOOM,
                panX = 0f,
                panY = initialPanY,
            )
        }

        val c = crop.sanitized()
        val base = computeMetrics(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = CropTransformState.MIN_ZOOM,
        )
        val zoomFromW = viewportWidth / (c.width * base.effWidth * base.baseCoverScale).coerceAtLeast(1f)
        val zoomFromH = viewportHeight / (c.height * base.effHeight * base.baseCoverScale).coerceAtLeast(1f)
        val resolvedZoom = max(zoomFromW, zoomFromH).coerceIn(
            CropTransformState.MIN_ZOOM,
            CropTransformState.MAX_ZOOM,
        )

        val resolvedMetrics = computeMetrics(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = resolvedZoom,
        )
        val centerNormX = (c.left + c.right) * 0.5f
        val centerNormY = (c.top + c.bottom) * 0.5f
        val rawPanX = (0.5f - centerNormX) * resolvedMetrics.displayedWidth
        val rawPanY = (0.5f - centerNormY) * resolvedMetrics.displayedHeight

        return clampTransform(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            rotationDegrees = rotationDegrees,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            userZoom = resolvedZoom,
            panX = rawPanX,
            panY = rawPanY,
        )
    }
}
