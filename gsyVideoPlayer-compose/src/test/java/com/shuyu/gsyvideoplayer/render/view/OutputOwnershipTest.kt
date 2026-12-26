package com.shuyu.gsyvideoplayer.render.view

import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.compose.native_.GSYComposeHostPlayer
import com.shuyu.gsyvideoplayer.render.GSYRenderView
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewSimpleRender
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener
import com.shuyu.gsyvideoplayer.utils.GSYVideoType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class OutputOwnershipTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun retainedTextureSurvivesTemporaryDetachAndClosesOnce() {
        val original = GSYVideoType.isMediaCodecTexture()
        GSYVideoType.enableMediaCodecTexture()
        val view = GSYTextureView(context)
        // Robolectric's Java SurfaceTexture does not implement native isReleased().
        // Observe the real close calls including duplicate-close attempts.
        val texture = object : SurfaceTexture(0) {
            var closes = 0
            override fun release() {
                closes++
                super.release()
            }
        }
        val bound = mutableListOf<Surface>()
        val detached = mutableListOf<Surface>()
        try {
            view.setIGSYSurfaceListener(object : IGSYSurfaceListener {
                override fun onSurfaceAvailable(surface: Surface) { bound.add(surface) }
                override fun onSurfaceSizeChanged(surface: Surface, width: Int, height: Int) {}
                override fun onSurfaceUpdated(surface: Surface) {}
                override fun onSurfaceDestroyed(surface: Surface): Boolean = detached.add(surface)
            })
            view.onSurfaceTextureAvailable(texture, 64, 64)
            assertFalse(view.onSurfaceTextureDestroyed(texture))
            assertEquals(0, texture.closes)
            view.onSurfaceTextureAvailable(texture, 64, 64)
            assertSame(bound.first(), bound.last())
            assertTrue(bound.first().isValid)
            assertFalse(view.onSurfaceTextureDestroyed(texture))
            view.releaseRenderAll()
            view.releaseRenderAll()
            assertEquals(2, bound.size)
            assertEquals(bound, detached)
            assertFalse(bound.first().isValid)
            assertEquals(1, texture.closes)
        } finally {
            if (!original) GSYVideoType.disableMediaCodecTexture()
            view.releaseRenderAll()
            if (texture.closes == 0) texture.release()
        }
    }

    @Test fun movingTextureKeepsOneProducerAndCancellationStillDetaches() {
        val original = GSYVideoType.isMediaCodecTexture()
        GSYVideoType.disableMediaCodecTexture()
        try {
            for (cancel in listOf(false, true)) {
                val texture = object : SurfaceTexture(0) {
                    var closes = 0
                    override fun release() {
                        closes++
                        super.release()
                    }
                }
                val view = GSYTextureView(context)
                val bound = mutableListOf<Surface>()
                val detached = mutableListOf<Surface>()
                view.setIGSYSurfaceListener(object : IGSYSurfaceListener {
                    override fun onSurfaceAvailable(surface: Surface) { bound.add(surface) }
                    override fun onSurfaceSizeChanged(surface: Surface, width: Int, height: Int) {}
                    override fun onSurfaceUpdated(surface: Surface) {}
                    override fun onSurfaceDestroyed(surface: Surface): Boolean = detached.add(surface)
                })
                view.onSurfaceTextureAvailable(texture, 64, 64)
                val surface = bound.single()
                assertFalse(view.retainForWindowMove(null))
                assertTrue(view.retainForWindowMove(surface))
                assertFalse(view.retainForWindowMove(surface))
                assertFalse(view.onSurfaceTextureDestroyed(texture))
                assertTrue(detached.isEmpty())
                assertTrue(surface.isValid)
                if (!cancel) {
                    view.onSurfaceTextureAvailable(texture, 64, 64)
                    assertEquals(2, bound.size)
                    assertSame(surface, bound.last())
                    assertTrue(view.onSurfaceTextureDestroyed(texture))
                    texture.release() // framework owns it again
                }
                view.releaseRenderAll()
                view.releaseRenderAll()
                assertSame(surface, detached.single())
                assertFalse(surface.isValid)
                assertEquals(1, texture.closes)
            }
        } finally {
            if (original) GSYVideoType.enableMediaCodecTexture()
        }
    }

    @Test fun borrowedHolderSurfaceIsDetachedWithoutClosingIt() {
        val view = GSYSurfaceView(context)
        val texture = SurfaceTexture(0)
        val borrowed = Surface(texture)
        val holder = object : SurfaceHolder by view.holder {
            override fun getSurface() = borrowed
        }
        val detached = mutableListOf<Surface>()
        view.setIGSYSurfaceListener(object : IGSYSurfaceListener {
            override fun onSurfaceAvailable(surface: Surface) { assertSame(borrowed, surface) }
            override fun onSurfaceSizeChanged(surface: Surface, width: Int, height: Int) {}
            override fun onSurfaceUpdated(surface: Surface) {}
            override fun onSurfaceDestroyed(surface: Surface): Boolean = detached.add(surface)
        })
        try {
            view.surfaceCreated(holder)
            view.surfaceDestroyed(holder)
            view.releaseRenderAll()
            assertEquals(listOf(borrowed), detached)
            assertTrue(borrowed.isValid)
        } finally {
            borrowed.release()
            texture.release()
        }
    }

    @Test fun onlyNewestSurfaceBindsAfterAValidLayout() {
        val output = View(context)
        val bound = mutableListOf<Surface>()
        val detached = mutableListOf<Surface>()
        val root = object : GSYComposeHostPlayer(
            ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat)
        ) {
            init {
                mTextureView = object : GSYRenderView() {
                    override fun getShowView() = output
                }
            }
            override fun setDisplay(surface: Surface) { bound.add(surface) }
            override fun detachSurface(surface: Surface) { detached.add(surface) }
        }
        val oldTexture = SurfaceTexture(0)
        val newTexture = SurfaceTexture(0)
        val previous = Surface(oldTexture)
        val latest = Surface(newTexture)
        try {
            root.onSurfaceAvailable(previous)
            root.onSurfaceAvailable(latest)
            root.onSurfaceDestroyed(previous)
            assertTrue(bound.isEmpty())
            output.layout(0, 0, 640, 360)
            assertEquals(listOf(latest), bound)
            root.onSurfaceDestroyed(previous)
            assertTrue(detached.isEmpty())
            root.onSurfaceDestroyed(latest)
            assertEquals(listOf(latest), detached)
        } finally {
            root.release()
            previous.release()
            latest.release()
            oldTexture.release()
            newTexture.release()
            GSYVideoManager.changeManager(null)
        }
    }

    @Test fun glOwnershipCannotBeStolenAndLateSurfaceIsNotRebound() {
        val renderer = GSYVideoGLViewSimpleRender()
        val first = GSYVideoGLView(context)
        val second = GSYVideoGLView(context)
        first.setCustomRenderer(renderer)
        second.setCustomRenderer(renderer)
        assertTrue(renderer.ownsView(first))
        assertNotSame(renderer, second.renderer)
        val texture = SurfaceTexture(0)
        val surface = Surface(texture)
        try {
            var callbacks = 0
            renderer.setGSYSurfaceListener { callbacks++ }
            renderer.sendSurfaceForPlayer(surface)
            first.releaseForTransfer()
            second.setCustomRenderer(renderer)
            assertTrue(renderer.ownsView(second))
            renderer.setGSYSurfaceListener { callbacks++ }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, callbacks)
            first.releaseAll()
            assertTrue(renderer.ownsView(second))
            second.releaseAll()
            assertFalse(renderer.ownsView(second))
        } finally {
            surface.release()
            texture.release()
        }
    }
}
