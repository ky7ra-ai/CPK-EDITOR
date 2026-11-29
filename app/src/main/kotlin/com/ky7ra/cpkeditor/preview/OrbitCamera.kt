package com.ky7ra.cpkeditor.preview

import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** Turntable camera around a target point. Pure maths so it is unit-testable; the renderer turns it into matrices. */
class OrbitCamera {
    @Volatile var yawDeg = 25f
    @Volatile var pitchDeg = 8f
    @Volatile var distance = 5f
    @Volatile var targetX = 0f
    @Volatile var targetY = 0f
    @Volatile var targetZ = 0f
    @Volatile var fovDeg = 40f
    @Volatile var near = 0.1f
    @Volatile var far = 100f

    private var fitDistance = 5f
    private var fitTarget = floatArrayOf(0f, 0f, 0f)

    /** Frames a bounding box (minX, minY, minZ, maxX, maxY, maxZ) and remembers the view as "home". */
    fun fit(b: FloatArray, aspect: Float = 1f) {
        val cx = (b[0] + b[3]) / 2; val cy = (b[1] + b[4]) / 2; val cz = (b[2] + b[5]) / 2
        val dx = b[3] - b[0]; val dy = b[4] - b[1]; val dz = b[5] - b[2]
        val radius = max(0.001f, 0.5f * kotlin.math.sqrt(dx * dx + dy * dy + dz * dz))
        val half = Math.toRadians((fovDeg / 2f).toDouble())
        // the narrower screen dimension decides how far back we must be
        val effHalf = if (aspect >= 1f) half else kotlin.math.atan(tan(half) * aspect.toDouble())
        fitDistance = (radius / kotlin.math.sin(effHalf)).toFloat() * 1.05f
        fitTarget = floatArrayOf(cx, cy, cz)
        modelRadius = radius
        reset()
    }

    var modelRadius = 1f
        private set

    fun reset() {
        yawDeg = 25f; pitchDeg = 8f
        distance = fitDistance
        targetX = fitTarget[0]; targetY = fitTarget[1]; targetZ = fitTarget[2]
        updateClip()
    }

    /** Re-frames the model but keeps the current viewing angle. */
    fun refit() {
        distance = fitDistance
        targetX = fitTarget[0]; targetY = fitTarget[1]; targetZ = fitTarget[2]
        updateClip()
    }

    fun rotate(dxPixels: Float, dyPixels: Float) {
        yawDeg = (yawDeg - dxPixels * 0.4f) % 360f
        pitchDeg = min(89f, max(-89f, pitchDeg + dyPixels * 0.4f))
    }

    /** [scale] > 1 brings the camera closer (pinch out). */
    fun zoom(scale: Float) {
        if (scale <= 0f || scale.isNaN()) return
        distance = min(fitDistance * 8f, max(modelRadius * 0.15f, distance / scale))
        updateClip()
    }

    /** Moves the target in the screen plane; [viewportHeight] converts pixels to world units at the target's depth. */
    fun pan(dxPixels: Float, dyPixels: Float, viewportHeight: Float) {
        if (viewportHeight <= 0f) return
        val worldPerPixel = (2f * distance * tan(Math.toRadians((fovDeg / 2f).toDouble())).toFloat()) / viewportHeight
        val yaw = Math.toRadians(yawDeg.toDouble()); val pitch = Math.toRadians(pitchDeg.toDouble())
        // camera right and up vectors in world space
        val rx = kotlin.math.cos(yaw).toFloat(); val rz = -kotlin.math.sin(yaw).toFloat()
        val ux = (-kotlin.math.sin(pitch) * kotlin.math.sin(yaw)).toFloat()
        val uy = kotlin.math.cos(pitch).toFloat()
        val uz = (-kotlin.math.sin(pitch) * kotlin.math.cos(yaw)).toFloat()
        targetX += (-dxPixels * rx + dyPixels * ux) * worldPerPixel
        targetY += (dyPixels * uy) * worldPerPixel
        targetZ += (-dxPixels * rz + dyPixels * uz) * worldPerPixel
    }

    /** Eye position in world space. */
    fun eye(out: FloatArray) {
        val yaw = Math.toRadians(yawDeg.toDouble()); val pitch = Math.toRadians(pitchDeg.toDouble())
        out[0] = targetX + distance * (kotlin.math.cos(pitch) * kotlin.math.sin(yaw)).toFloat()
        out[1] = targetY + distance * kotlin.math.sin(pitch).toFloat()
        out[2] = targetZ + distance * (kotlin.math.cos(pitch) * kotlin.math.cos(yaw)).toFloat()
    }

    private fun updateClip() {
        near = max(0.01f, distance - modelRadius * 3f).coerceAtMost(distance * 0.5f)
        far = distance + modelRadius * 4f
    }
}
