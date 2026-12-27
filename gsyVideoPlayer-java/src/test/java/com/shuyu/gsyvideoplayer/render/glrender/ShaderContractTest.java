package com.shuyu.gsyvideoplayer.render.glrender;

import android.graphics.Color;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;

import com.shuyu.gsyvideoplayer.render.effect.*;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

/** 17.0.0. Validate shader inputs and pass contracts. RenderDeviceTest checks real GPU results. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class ShaderContractTest {
    private final GLSurfaceView view = new GLSurfaceView(RuntimeEnvironment.getApplication());

    @Test public void allSinglePassShadersReadTheOesFrameEvenBeforeLayout() {
        GSYVideoGLView.ShaderInterface[] effects = {
                new AutoFixEffect(.3f), new BarrelBlurEffect(), new BeautyEffect(.4f, .3f),
                new BlackAndWhiteEffect(), new BrightnessEffect(.3f), new ContrastEffect(.8f),
                new CrossProcessEffect(), new CrtEffect(.8f), new DocumentaryEffect(),
                new DuotoneEffect(Color.BLUE, Color.CYAN), new FillLightEffect(.3f),
                new GammaEffect(.6f), new GaussianBlurEffect(.5f), new GlitchEffect(.3f),
                new GrainEffect(.3f), new GreyScaleEffect(), new HueEffect(90f),
                new InvertColorsEffect(), new LamoishEffect(), new LookupEffect("grade.png"),
                new NoEffect(), new OldTvSignalEffect(.6f), new OverlayEffect(),
                new PosterizeEffect(), new SampleBlurEffect(), new SaturationEffect(.8f),
                new SepiaEffect(), new SharpnessEffect(.7f), new TemperatureEffect(.3f),
                new TintEffect(Color.GREEN), new VignetteEffect(.4f)
        };
        for (GSYVideoGLView.ShaderInterface effect : effects) {
            String name = effect.getClass().getSimpleName();
            String code = effect.getShader(view);
            assertTrue(name, code.contains("GL_OES_EGL_image_external"));
            assertTrue(name, code.contains("samplerExternalOES"));
            assertTrue(name, code.contains("vTextureCoord"));
            assertTrue(name, code.contains("texture2D("));
            assertTrue(name, code.contains("gl_FragColor"));
            assertFalse(name, code.contains("NaN") || code.contains("Infinity"));
        }
    }

    @Test public void blurOptionsChangeTheSamplingPatternAndClampBoundedInputs() {
        view.layout(0, 0, 640, 480);
        BarrelBlurEffect barrel = new BarrelBlurEffect();
        String old = barrel.getShader(view);
        barrel.setCountLevel(7);
        assertNotEquals(old, barrel.getShader(view));
        assertEquals(new BarrelBlurEffect(7).getShader(view), barrel.getShader(view));
        assertNotEquals(new GaussianBlurEffect(1).getShader(view),
                new GaussianBlurEffect(1, GaussianBlurEffect.TYPEY).getShader(view));
        assertNotEquals(new SampleBlurEffect().getShader(view), new SampleBlurEffect(3.5f).getShader(view));
        assertNotEquals(new OverlayEffect().getShader(view), new OverlayEffect(.025f).getShader(view));
        assertEquals(new AutoFixEffect(0).getShader(view), new AutoFixEffect(-1).getShader(view));
        assertEquals(new AutoFixEffect(1).getShader(view), new AutoFixEffect(2).getShader(view));
    }

    /** Record actual values requested from GL without allocating a native context in the JVM. */
    @Implements(GLES20.class)
    public static class Uniforms {
        static final Map<String, Integer> handles = new LinkedHashMap<>();
        static final Map<Integer, float[]> values = new HashMap<>();
        @Implementation public static int glGetUniformLocation(int program, String key) {
            assertEquals(23, program);
            return handles.computeIfAbsent(key, name -> handles.size() + 1);
        }
        @Implementation public static void glUniform1f(int handle, float value) {
            values.put(handle, new float[]{value});
        }
        @Implementation public static void glUniform2f(int handle, float x, float y) {
            values.put(handle, new float[]{x, y});
        }
        static void verify(String key, float... expected) {
            assertArrayEquals(key, expected, values.get(handles.get(key)), .00001f);
        }
    }

    @Test @Config(shadows = Uniforms.class)
    public void directionsAndCompositeParametersReachTheirOwnPass() {
        GSYVideoGLViewMultiPassInterface blur = new GaussianBlurMultiPassEffect(2.25f);
        assertEquals(2, blur.getPassCount());
        for (int pass = 0; pass < 2; pass++) {
            assertTrue(blur.getPassShader(pass).contains("uDirection"));
            blur.onBindPassUniform(23, pass, 640, 480);
            Uniforms.verify("uDirection", 1 - pass, pass);
            Uniforms.verify("uRadius", 2.25f);
        }
        blur.release();
        GSYVideoGLViewCompositeInterface bloom = new BloomEffect(2, .6f, .2f, .9f);
        assertEquals(4, bloom.getPassCount());
        assertNull(bloom.getBaseSceneSampler(0));
        assertTrue(bloom.getPassShader(0).contains("uThreshold"));
        bloom.onBindPassUniform(23, 0, 640, 480);
        Uniforms.verify("uThreshold", .6f);
        Uniforms.verify("uKnee", .2f);
        assertTrue(bloom.getPassShader(3).contains(bloom.getBaseSceneSampler(3)));
        bloom.onBindPassUniform(23, 3, 320, 240);
        Uniforms.verify("uIntensity", .9f);
        bloom.release();
        GSYVideoGLView.TextureShaderInterface lookup = new LookupEffect("grade.png", .35f);
        assertTrue(lookup.getShader(view).contains("uLookupTexture"));
        lookup.onBindTextures(view, 23);
        Uniforms.verify("uIntensity", .35f);
        lookup.onSurfaceRelease(view);
    }

    @Test public void pyramidReturnsGraduallyToFullResolution() {
        checkPyramid(new IterativeBlurPyramidEffect(), .5f, .25f, .125f, .25f, .5f, 1f);
        checkPyramid(new IterativeBlurPyramidEffect(0), .5f, 1f);
        checkPyramid(new BloomEffect(), .5f, .25f, .125f, .25f, .5f, .5f);
        checkPyramid(new BloomEffect(1, .7f, .1f, 1f), .5f, .5f);
    }

    private static void checkPyramid(GSYVideoGLViewPyramidInterface effect, float... scales) {
        assertEquals(scales.length, effect.getPassCount());
        for (int i = 0; i < scales.length; ++i) {
            assertEquals(scales[i], effect.getPassOutputScale(i), 0);
            assertTrue(effect.getPassShader(i).contains("sampler2D"));
            assertFalse(effect.getPassShader(i).contains("samplerExternalOES"));
        }
        effect.release();
    }
}
