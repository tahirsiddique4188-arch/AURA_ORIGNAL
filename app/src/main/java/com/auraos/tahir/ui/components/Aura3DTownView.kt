package com.auraos.tahir.ui.components

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Interactive Compose host for AURA OS v9.0 Native OpenGL ES 3.0 Ultra 3D Town.
 * Supports 360-degree touch orbit, pitch tilt, pinch-to-zoom, and 1-tap district focus.
 */
@Composable
fun Aura3DTownView(
    isApiActive: Boolean,
    focusZone: String,
    activeAgentId: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember { Aura3DTownRenderer() }

    val glView = remember {
        var lastX = 0f
        var lastY = 0f
        var isDragging = false

        val scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    renderer.onPinchZoom(detector.scaleFactor)
                    return true
                }
            }
        )

        var downX = 0f
        var downY = 0f
        var lockedHorizontal = false
        object : GLSurfaceView(context) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                scaleDetector.onTouchEvent(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        lastX = event.x
                        lastY = event.y
                        isDragging = true
                        lockedHorizontal = false
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        lockedHorizontal = true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.pointerCount >= 2 || scaleDetector.isInProgress) {
                            parent?.requestDisallowInterceptTouchEvent(true)
                        } else if (isDragging) {
                            val totalDx = kotlin.math.abs(event.x - downX)
                            val totalDy = kotlin.math.abs(event.y - downY)
                            if (!lockedHorizontal && totalDy > 18f && totalDy > totalDx * 1.2f) {
                                parent?.requestDisallowInterceptTouchEvent(false)
                                isDragging = false
                                return false
                            }
                            if (totalDx > 12f) {
                                lockedHorizontal = true
                                parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            val dx = event.x - lastX
                            val dy = event.y - lastY
                            renderer.onOrbitDrag(dx, dy)
                            lastX = event.x
                            lastY = event.y
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDragging = false
                        lockedHorizontal = false
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                return true
            }
        }.apply {
            setEGLContextClientVersion(3)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    LaunchedEffect(isApiActive) {
        renderer.isApiActive = isApiActive
    }

    LaunchedEffect(activeAgentId) {
        renderer.activeAgentId = activeAgentId
    }

    LaunchedEffect(focusZone) {
        renderer.setFocusZone(focusZone)
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}
