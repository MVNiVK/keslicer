package cz.keslicer.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.cos
import kotlin.math.sin

/** GLSurfaceView with orbit (1 finger), zoom (pinch) and pan (2 fingers) gestures. */
@SuppressLint("ViewConstructor")
class SceneView(context: Context, val renderer: SceneRenderer) : GLSurfaceView(context) {

    private var lastX = 0f
    private var lastY = 0f
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var pointers = 0

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            renderer.distance = (renderer.distance / d.scaleFactor).coerceIn(40f, 1500f)
            requestRender()
            return true
        }
    })

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointers = 1; lastX = e.x; lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                pointers = e.pointerCount
                if (e.pointerCount >= 2) { lastMidX = (e.getX(0) + e.getX(1)) / 2; lastMidY = (e.getY(0) + e.getY(1)) / 2 }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                pointers = e.pointerCount - 1
                // continue rotating with the remaining finger without a jump
                val remaining = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(remaining); lastY = e.getY(remaining)
            }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) {
                    val mx = (e.getX(0) + e.getX(1)) / 2
                    val my = (e.getY(0) + e.getY(1)) / 2
                    pan(mx - lastMidX, my - lastMidY)
                    lastMidX = mx; lastMidY = my
                } else if (pointers == 1 && !scaleDetector.isInProgress) {
                    val dx = e.x - lastX
                    val dy = e.y - lastY
                    renderer.yaw += dx * 0.35f
                    renderer.pitch = (renderer.pitch + dy * 0.3f).coerceIn(-10f, 89f)
                    lastX = e.x; lastY = e.y
                }
                requestRender()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pointers = 0
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun pan(dx: Float, dy: Float) {
        val k = renderer.distance / height.coerceAtLeast(1) * 0.75f
        val yw = Math.toRadians(renderer.yaw.toDouble())
        // screen right vector projected on the bed, and screen up ~ forward on the bed
        val rx = cos(yw).toFloat(); val ry = sin(yw).toFloat()
        val fx = -sin(yw).toFloat(); val fy = cos(yw).toFloat()
        renderer.targetX -= (dx * rx - dy * fx) * k
        renderer.targetY -= (dx * ry - dy * fy) * k
    }
}
