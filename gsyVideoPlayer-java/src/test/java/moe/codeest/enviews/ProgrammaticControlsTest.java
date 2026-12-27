package moe.codeest.enviews;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;
import static org.junit.Assert.*;

/** 17.0.0. Constructors used by custom players must initialize the XML drawing path too. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class ProgrammaticControlsTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private boolean wasPaused;
    @Before public void pauseFrames() {
        wasPaused = ShadowChoreographer.isPaused();
        ShadowChoreographer.setPaused(true);
    }
    @After public void resumeFrames() { ShadowChoreographer.setPaused(wasPaused); }

    private static class CircleCanvas extends Canvas {
        int circles;
        @Override public void drawCircle(float cx, float cy, float radius, Paint paint) {
            assertNotNull(paint);
            assertTrue(radius > 0);
            assertEquals(Paint.Style.STROKE,paint.getStyle());
            circles++;
        }
    }

    @Test public void programmaticPlayButtonDrawsBothStatesAndSurvivesResize() {
        ENPlayView button = new ENPlayView(context);
        CircleCanvas canvas = new CircleCanvas();
        button.layout(0,0,96,96);
        assertEquals(ENPlayView.STATE_PAUSE,button.getCurrentState());
        button.draw(canvas);
        assertTrue(canvas.circles > 0);
        button.setDuration(100);
        button.play();
        assertEquals(ENPlayView.STATE_PLAY,button.getCurrentState());
        button.layout(0,0,108,108);
        canvas.circles = 0;
        button.draw(canvas);
        assertTrue(canvas.circles > 0);
        button.pause();
        assertEquals(ENPlayView.STATE_PAUSE,button.getCurrentState());
    }

    @Test public void downloadIndicatorCanBeCancelledWithoutReportingACompletedDownload() {
        ENDownloadView view = new ENDownloadView(context);
        CircleCanvas canvas = new CircleCanvas();
        view.layout(0,0,96,96);
        assertEquals(ENDownloadView.STATE_PRE,view.getCurrentState());
        view.draw(canvas);
        assertTrue(canvas.circles > 0);
        view.setOnDownloadStateListener(new ENDownloadView.OnDownloadStateListener() {
            @Override public void onDownloadFinish() { fail("Cancelled animation reported success"); }
            @Override public void onResetFinish() { fail("Programmatic reset has no completion animation"); }
        });
        for (ENDownloadView.DownloadUnit unit : ENDownloadView.DownloadUnit.values()) {
            view.setDownloadConfig(400, 20, ENDownloadView.DownloadUnit.valueOf(unit.name()));
            view.start();
            assertEquals(ENDownloadView.STATE_DOWNLOADING,view.getCurrentState());
            canvas.circles = 0;
            view.draw(canvas);
            assertTrue(canvas.circles > 0);
            view.release();
            view.reset();
            assertEquals(ENDownloadView.STATE_PRE,view.getCurrentState());
        }
    }
}
