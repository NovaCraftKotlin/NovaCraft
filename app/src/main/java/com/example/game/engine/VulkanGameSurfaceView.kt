package com.example.game.engine

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * Native Vulkan 1.0 SurfaceView host with a dedicated render thread.
 * Automatically falls back to OpenGL ES via [onVulkanFallback] if native swapchain creation fails.
 */
class VulkanGameSurfaceView(
    context: Context,
    private val renderer: GameRenderer,
    private val onVulkanFallback: () -> Unit
) : SurfaceView(context), SurfaceHolder.Callback {

    @Volatile
    var renderContinuous: Boolean = false
        set(value) {
            field = value
            synchronized(threadLock) {
                (threadLock as Object).notifyAll()
            }
        }

    @Volatile
    var resolutionScale: Float = 0.75f
        set(value) {
            val clamped = value.coerceIn(0.45f, 1.0f)
            if (field != clamped) {
                field = clamped
                post { applyResolutionScale() }
            }
        }

    @Volatile
    private var activityResumed: Boolean = true

    @Volatile
    private var surfaceAvailable: Boolean = false

    @Volatile
    private var surfaceInitialized: Boolean = false

    @Volatile
    private var pendingResizeWidth: Int = 0

    @Volatile
    private var pendingResizeHeight: Int = 0

    @Volatile
    private var running: Boolean = false

    private val threadLock = Any()
    private var renderThread: Thread? = null

    init {
        holder.addCallback(this)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            renderer.touchViewWidth = w
            renderer.touchViewHeight = h
            applyResolutionScale()
        }
    }

    fun applyResolutionScale() {
        val vw = width
        val vh = height
        if (vw <= 0 || vh <= 0) return
        renderer.touchViewWidth = vw
        renderer.touchViewHeight = vh
        if (resolutionScale >= 0.99f) {
            holder.setSizeFromLayout()
        } else {
            val scaledW = (vw * resolutionScale).toInt().coerceAtLeast(320)
            val scaledH = (vh * resolutionScale).toInt().coerceAtLeast(240)
            holder.setFixedSize(scaledW, scaledH)
        }
    }

    fun onResume() {
        activityResumed = true
        synchronized(threadLock) {
            (threadLock as Object).notifyAll()
        }
    }

    fun onPause() {
        activityResumed = false
        synchronized(threadLock) {
            (threadLock as Object).notifyAll()
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val frame = holder.surfaceFrame
        val w = frame.width()
        val h = frame.height()
        if (w > 0 && h > 0) {
            if (!renderer.onVulkanSurfaceCreated(holder.surface, w, h)) {
                post { onVulkanFallback() }
                return
            }
            surfaceInitialized = true
            surfaceAvailable = true
            startThreadIfNeeded()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (!surfaceInitialized) {
            if (!renderer.onVulkanSurfaceCreated(holder.surface, width, height)) {
                post { onVulkanFallback() }
                return
            }
            surfaceInitialized = true
            surfaceAvailable = true
            startThreadIfNeeded()
            return
        }
        synchronized(threadLock) {
            pendingResizeWidth = width
            pendingResizeHeight = height
            (threadLock as Object).notifyAll()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceAvailable = false
        surfaceInitialized = false
        stopThread()
        renderer.onVulkanSurfaceDestroyed()
    }

    private fun startThreadIfNeeded() {
        if (renderThread?.isAlive == true) return
        running = true
        renderThread = Thread({
            var consecutiveFailures = 0
            while (running) {
                val shouldDraw = synchronized(threadLock) {
                    while (running && (!surfaceAvailable || !activityResumed || !renderContinuous)) {
                        try {
                            (threadLock as Object).wait(1000L)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                    if (!running || !surfaceAvailable || !activityResumed) {
                        false
                    } else {
                        if (pendingResizeWidth > 0 && pendingResizeHeight > 0) {
                            val rw = pendingResizeWidth
                            val rh = pendingResizeHeight
                            pendingResizeWidth = 0
                            pendingResizeHeight = 0
                            renderer.onVulkanSurfaceChanged(rw, rh)
                        }
                        true
                    }
                }
                if (shouldDraw) {
                    if (renderer.renderFrameVulkan()) {
                        consecutiveFailures = 0
                    } else {
                        consecutiveFailures++
                        if (consecutiveFailures >= 15) {
                            running = false
                            post { onVulkanFallback() }
                            break
                        }
                    }
                    if (renderer.isPaused) {
                        try {
                            Thread.sleep(45L)
                        } catch (_: InterruptedException) {
                        }
                    }
                }
            }
        }, "NovaCraftVulkanThread").apply { start() }
    }

    private fun stopThread() {
        running = false
        synchronized(threadLock) {
            (threadLock as Object).notifyAll()
        }
        try {
            renderThread?.join(1500L)
        } catch (_: InterruptedException) {
        }
        renderThread = null
    }
}
