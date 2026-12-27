package com.example.gsyvideoplayer.session

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.render.effect.*
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewMultiPassInterface
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewMultiPassRender
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer

/** 17.0.0. Effects are per output. Never share texture handles across EGL contexts. */
internal class ToolkitEffect(
    val label: Int,
    private val passes: (() -> GSYVideoGLViewMultiPassInterface)? = null,
    private val shader: () -> GSYVideoGLView.ShaderInterface = ::NoEffect,
) {
    fun applyTo(player: StandardGSYVideoPlayer) {
        val effect = passes?.invoke()
        if (effect != null) {
            player.setCustomGLRenderer(GSYVideoGLViewMultiPassRender().apply { setMultiPassEffect(effect) })
        } else {
            player.setEffectFilter(shader())
            player.setCustomGLRenderer(null)
        }
    }
}

internal val toolkitEffects = listOf(
    ToolkitEffect(R.string.toolkit_original),
    ToolkitEffect(R.string.toolkit_lut) { LookupEffect("lut/teal_orange.png") },
    ToolkitEffect(R.string.toolkit_watermark) { VideoWatermark() },
    ToolkitEffect(R.string.toolkit_black_white) { BlackAndWhiteEffect() },
    ToolkitEffect(R.string.toolkit_cross_process) { CrossProcessEffect() },
    ToolkitEffect(R.string.toolkit_negative) { InvertColorsEffect() },
    ToolkitEffect(R.string.toolkit_sepia) { SepiaEffect() },
    ToolkitEffect(R.string.toolkit_documentary) { DocumentaryEffect() },
    ToolkitEffect(R.string.toolkit_grayscale) { GreyScaleEffect() },
    ToolkitEffect(R.string.toolkit_lomo) { LamoishEffect() },
    ToolkitEffect(R.string.toolkit_auto) { AutoFixEffect(.8f) },
    ToolkitEffect(R.string.toolkit_beauty) { BeautyEffect(.6f, .2f) },
    ToolkitEffect(R.string.toolkit_brightness) { BrightnessEffect(1.35f) },
    ToolkitEffect(R.string.toolkit_contrast) { ContrastEffect(1.5f) },
    ToolkitEffect(R.string.toolkit_hue) { HueEffect(60f) },
    ToolkitEffect(R.string.toolkit_saturation) { SaturationEffect(.7f) },
    ToolkitEffect(R.string.toolkit_fill) { FillLightEffect(.7f) },
    ToolkitEffect(R.string.toolkit_gamma) { GammaEffect(.6f) },
    ToolkitEffect(R.string.toolkit_temperature) { TemperatureEffect(.9f) },
    ToolkitEffect(R.string.toolkit_tint) { TintEffect(Color.CYAN) },
    ToolkitEffect(R.string.toolkit_duotone) { DuotoneEffect(0xff152546.toInt(), 0xffeed9ac.toInt()) },
    ToolkitEffect(R.string.toolkit_posterize) { PosterizeEffect() },
    ToolkitEffect(R.string.toolkit_sharp) { SharpnessEffect(.8f) },
    ToolkitEffect(R.string.toolkit_grain) { GrainEffect(.4f) },
    ToolkitEffect(R.string.toolkit_vignette) { VignetteEffect(.8f) },
    ToolkitEffect(R.string.toolkit_overlay) { OverlayEffect(.015f) },
    ToolkitEffect(R.string.toolkit_crt) { CrtEffect(.6f) },
    ToolkitEffect(R.string.toolkit_glitch) { GlitchEffect(.5f) },
    ToolkitEffect(R.string.toolkit_analog) { OldTvSignalEffect(.5f) },
    ToolkitEffect(R.string.toolkit_barrel) { BarrelBlurEffect() },
    ToolkitEffect(R.string.toolkit_sample) { SampleBlurEffect() },
    ToolkitEffect(R.string.toolkit_gaussian) { GaussianBlurEffect(3f) },
    ToolkitEffect(R.string.toolkit_two_pass, passes = { GaussianBlurMultiPassEffect(4f) }),
    ToolkitEffect(R.string.toolkit_pyramid, passes = { IterativeBlurPyramidEffect() }),
    ToolkitEffect(R.string.toolkit_bloom, passes = { BloomEffect() }),
)

// Composited in GL so frame captures include the mark. The bitmap is created only on surface setup.
private class VideoWatermark : GSYVideoGLView.TextureShaderInterface {
    private val texture = IntArray(1)
    override fun getShader(view: GLSurfaceView) = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vTextureCoord;
        uniform samplerExternalOES sTexture;
        uniform sampler2D uMark;
        void main() {
            vec4 video = texture2D(sTexture, vTextureCoord);
            vec2 uv = (vTextureCoord - vec2(0.76, 0.1)) / vec2(0.19, 0.12);
            vec4 mark = texture2D(uMark, uv);
            gl_FragColor = mark + video * (1.0 - mark.a);
        }
    """.trimIndent()

    override fun onSurfaceReady(view: GLSurfaceView) {
        val image = Bitmap.createBitmap(160, 56, Bitmap.Config.ARGB_8888)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xa0000000.toInt()
            textSize = 38f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        Canvas(image).apply {
            drawRoundRect(3f, 3f, 157f, 53f, 12f, 12f, ink)
            ink.color = Color.WHITE
            drawText(view.context.getString(R.string.toolkit_mark), 80f, 41f, ink)
        }
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, image, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        image.recycle()
    }

    override fun onBindTextures(view: GLSurfaceView, program: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uMark"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    override fun onSurfaceRelease(view: GLSurfaceView) {
        GLES20.glDeleteTextures(1, texture, 0)
        texture[0] = 0
    }
}
