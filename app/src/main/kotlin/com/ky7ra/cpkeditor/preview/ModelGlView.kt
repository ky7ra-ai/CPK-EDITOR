package com.ky7ra.cpkeditor.preview

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import com.ky7ra.cpkeditor.xfbin.XfbinModel

/**
 * GLSurfaceView with turntable gestures: one finger rotates, pinch zooms, two fingers pan.
 * Render mode stays continuous so auto-rotate is smooth; the work per frame is small.
 */
class ModelGlView(context: Context) : GLSurfaceView(context) {
    val camera = OrbitCamera()
    private val renderer = ModelRenderer(camera)

    private var lastX = 0f
    private var lastY = 0f
    private var lastPointers = 0

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            camera.zoom(d.scaleFactor)
            return true
        }
    })

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun setModel(model: XfbinModel?) = renderer.setModel(model)

    fun setSettings(s: ViewSettings) { renderer.settings = s }

    fun setHidden(hidden: Set<Int>) { renderer.hiddenMeshes = hidden }

    fun resetCamera() = camera.reset()

    fun fitModel() = camera.refit()

    /** Called on the main thread once the model has been uploaded to the GPU. */
    fun setOnUploaded(cb: () -> Unit) {
        renderer.onUploaded = { post(cb) }
    }

    /** Frees GPU objects on the GL thread; call before the view leaves the screen for good. */
    fun dispose() {
        queueEvent { renderer.release() }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        val skip = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        var n = 0
        var cx = 0f
        var cy = 0f
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            cx += e.getX(i); cy += e.getY(i); n++
        }
        if (n > 0) { cx /= n; cy /= n }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                renderer.userTouching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = cx; lastY = cy; lastPointers = 1
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                // the centroid jumps when a finger is added or removed: restart from the new one
                lastX = cx; lastY = cy; lastPointers = n
            }
            MotionEvent.ACTION_MOVE -> {
                if (n == 1 && lastPointers == 1) {
                    camera.rotate(cx - lastX, cy - lastY)
                } else if (n >= 2) {
                    camera.pan(cx - lastX, cy - lastY, height.toFloat())
                }
                lastX = cx; lastY = cy; lastPointers = n
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                renderer.userTouching = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
