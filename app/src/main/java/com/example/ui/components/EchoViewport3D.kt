package com.example.ui.components

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.game.RenderSnapshot
import com.example.gl.EchoRenderer
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun EchoViewport3D(
  stateProvider: () -> RenderSnapshot,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val latestProvider by rememberUpdatedState(stateProvider)

  val textureView = remember {
    EchoGLTextureView(context) { latestProvider() }
  }

  DisposableEffect(lifecycleOwner, textureView) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> textureView.onResume()
        Lifecycle.Event.ON_PAUSE -> textureView.onPause()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      textureView.release()
    }
  }

  AndroidView(
    factory = { textureView },
    modifier = modifier.testTag("viewport_3d"),
  )
}

/**
 * TextureView-backed OpenGL ES 3.0 viewport using EGL14.
 * Scales internal render buffer to keep fragment shading fast, guarantees frame yield so
 * ViewRootImpl's RenderThread is never starved, and never blocks the UI thread on destroy.
 */
private class EchoGLTextureView(
  context: Context,
  stateProvider: () -> RenderSnapshot,
) : TextureView(context), TextureView.SurfaceTextureListener {

  private val renderer = EchoRenderer(stateProvider)
  private val renderLock = Object()

  private var renderThread: RenderThread? = null
  private var activeSurfaceTexture: SurfaceTexture? = null
  private var ownedSurfaceTextureToRelease: SurfaceTexture? = null
  private var renderWidth = 1
  private var renderHeight = 1
  private var surfaceChanged = false
  private var sizeChanged = false
  private var paused = false
  private var destroyed = false

  init {
    isOpaque = true
    surfaceTextureListener = this
  }

  fun onResume() {
    synchronized(renderLock) {
      paused = false
      if (activeSurfaceTexture != null && renderThread == null && !destroyed) {
        startThreadLocked()
      }
      renderLock.notifyAll()
    }
  }

  fun onPause() {
    synchronized(renderLock) {
      paused = true
      renderLock.notifyAll()
    }
  }

  fun release() {
    synchronized(renderLock) {
      destroyed = true
      paused = true
      activeSurfaceTexture = null
      renderLock.notifyAll()
    }
  }

  override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
    val (rw, rh) = computeScaledSize(width, height)
    surface.setDefaultBufferSize(rw, rh)
    synchronized(renderLock) {
      activeSurfaceTexture = surface
      ownedSurfaceTextureToRelease = null
      renderWidth = rw
      renderHeight = rh
      surfaceChanged = true
      sizeChanged = true
      destroyed = false
      if (!paused && renderThread == null) {
        startThreadLocked()
      }
      renderLock.notifyAll()
    }
  }

  override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
    val (rw, rh) = computeScaledSize(width, height)
    surface.setDefaultBufferSize(rw, rh)
    synchronized(renderLock) {
      renderWidth = rw
      renderHeight = rh
      sizeChanged = true
      renderLock.notifyAll()
    }
  }

  override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
    val hasRunningThread: Boolean
    synchronized(renderLock) {
      hasRunningThread = renderThread?.isAlive == true
      if (hasRunningThread) {
        ownedSurfaceTextureToRelease = surface
      }
      activeSurfaceTexture = null
      destroyed = true
      renderLock.notifyAll()
    }
    // Never block the Main Thread with Thread.join(); let RenderThread release SurfaceTexture if still active.
    return !hasRunningThread
  }

  override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

  private fun computeScaledSize(width: Int, height: Int): Pair<Int, Int> {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val shortEdge = min(w, h)
    if (shortEdge <= MAX_SHORT_EDGE) return w to h
    val scale = MAX_SHORT_EDGE.toFloat() / shortEdge.toFloat()
    return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
  }

  private fun startThreadLocked() {
    renderThread = RenderThread().also { it.start() }
  }

  private inner class RenderThread : Thread("EchoGLThread") {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglConfig: EGLConfig? = null
    private var glInitialized = false

    override fun run() {
      try {
        // Yield briefly on startup so initial Compose frame & window sync complete uncontested
        sleep(INITIAL_STARTUP_DELAY_MS)
        if (!initEgl()) return

        while (true) {
          var currentSurface: SurfaceTexture?
          var needRecreateSurface: Boolean
          var needResize: Boolean
          var w: Int
          var h: Int

          synchronized(renderLock) {
            while (!destroyed && (paused || activeSurfaceTexture == null)) {
              renderLock.wait(100)
            }
            if (destroyed) return
            currentSurface = activeSurfaceTexture
            needRecreateSurface = surfaceChanged
            needResize = sizeChanged
            w = renderWidth
            h = renderHeight
            surfaceChanged = false
            sizeChanged = false
          }

          val surfaceTex = currentSurface ?: continue

          if (needRecreateSurface || eglSurface == EGL14.EGL_NO_SURFACE) {
            destroyWindowSurface()
            if (!createWindowSurface(surfaceTex)) {
              sleep(16)
              continue
            }
            if (!makeCurrent()) {
              sleep(16)
              continue
            }
            EGL14.eglSwapInterval(eglDisplay, 1)
            if (!glInitialized) {
              renderer.onSurfaceCreated(null, null)
              glInitialized = true
              needResize = true
            }
          }

          if (needResize && glInitialized) {
            renderer.onSurfaceChanged(null, w, h)
          }

          if (eglSurface != EGL14.EGL_NO_SURFACE && glInitialized) {
            val frameStartNanos = System.nanoTime()
            renderer.onDrawFrame(null)
            if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
              val err = EGL14.eglGetError()
              if (err == EGL14.EGL_CONTEXT_LOST) {
                glInitialized = false
                destroyEgl()
                if (!initEgl()) return
                synchronized(renderLock) { surfaceChanged = true }
              } else {
                destroyWindowSurface()
                synchronized(renderLock) { surfaceChanged = true }
              }
            }

            val elapsedMs = (System.nanoTime() - frameStartNanos) / 1_000_000L
            // Let eglSwapInterval(1) pace VSync without double-sleeping into 30fps; only sleep if swap returned immediately.
            if (elapsedMs < 6L) {
              sleep(10L - elapsedMs)
            } else {
              Thread.yield()
            }
          }
        }
      } catch (_: InterruptedException) {
        // Exit cleanly on thread interruption
      } finally {
        destroyEgl()
        val toRelease: SurfaceTexture?
        synchronized(renderLock) {
          toRelease = ownedSurfaceTextureToRelease
          ownedSurfaceTextureToRelease = null
          if (renderThread === this) {
            renderThread = null
          }
          if (!destroyed && !paused && activeSurfaceTexture != null && renderThread == null) {
            startThreadLocked()
          }
        }
        runCatching { toRelease?.release() }
      }
    }

    private fun initEgl(): Boolean {
      eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
      if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

      val version = IntArray(2)
      if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

      val configAttribs =
        intArrayOf(
          EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
          EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 16,
          EGL14.EGL_NONE,
        )
      val configs = arrayOfNulls<EGLConfig>(1)
      val numConfigs = IntArray(1)
      if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
        return false
      }
      eglConfig = configs[0] ?: return false

      val contextAttribs =
        intArrayOf(
          EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
          EGL14.EGL_NONE,
        )
      eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
      if (eglContext == EGL14.EGL_NO_CONTEXT) {
        val fallbackAttribs =
          intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE,
          )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, fallbackAttribs, 0)
      }
      return eglContext != EGL14.EGL_NO_CONTEXT
    }

    private fun createWindowSurface(surfaceTexture: SurfaceTexture): Boolean {
      val cfg = eglConfig ?: return false
      val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
      eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surfaceTexture, surfaceAttribs, 0)
      return eglSurface != EGL14.EGL_NO_SURFACE
    }

    private fun makeCurrent(): Boolean =
      EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

    private fun destroyWindowSurface() {
      if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglSurface != EGL14.EGL_NO_SURFACE) {
        EGL14.eglMakeCurrent(
          eglDisplay,
          EGL14.EGL_NO_SURFACE,
          EGL14.EGL_NO_SURFACE,
          EGL14.EGL_NO_CONTEXT,
        )
        EGL14.eglDestroySurface(eglDisplay, eglSurface)
        eglSurface = EGL14.EGL_NO_SURFACE
      }
    }

    private fun destroyEgl() {
      destroyWindowSurface()
      if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
          EGL14.eglDestroyContext(eglDisplay, eglContext)
          eglContext = EGL14.EGL_NO_CONTEXT
        }
        EGL14.eglTerminate(eglDisplay)
        eglDisplay = EGL14.EGL_NO_DISPLAY
      }
      glInitialized = false
    }
  }

  private companion object {
    const val MAX_SHORT_EDGE = 440
    const val INITIAL_STARTUP_DELAY_MS = 60L
  }
}
