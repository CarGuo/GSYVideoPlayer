package com.shuyu.gsyvideoplayer.cast.dlna;

import com.shuyu.gsyvideoplayer.cast.CastMediaInfo;

import org.jupnp.android.AndroidUpnpService;
import org.jupnp.controlpoint.ControlPoint;
import org.jupnp.model.action.ActionInvocation;
import org.jupnp.model.message.UpnpResponse;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.model.meta.Service;
import org.jupnp.model.types.UDAServiceType;
import org.jupnp.support.avtransport.callback.GetPositionInfo;
import org.jupnp.support.avtransport.callback.GetTransportInfo;
import org.jupnp.support.avtransport.callback.Pause;
import org.jupnp.support.avtransport.callback.Play;
import org.jupnp.support.avtransport.callback.Seek;
import org.jupnp.support.avtransport.callback.SetAVTransportURI;
import org.jupnp.support.avtransport.callback.Stop;
import org.jupnp.support.model.PositionInfo;
import org.jupnp.support.model.TransportInfo;
import org.jupnp.support.renderingcontrol.callback.SetVolume;

import java.util.Locale;
import java.util.function.Consumer;

/** 16.0.0: keep SOAP construction and renderer-specific response handling outside session ordering. */
final class JupnpActions implements JupnpDlnaSession.Actions {
    private final ControlPoint control;
    private final Service<?, ?> transport;
    private final Service<?, ?> rendering;

    JupnpActions(AndroidUpnpService service, RemoteDevice device) {
        control = service.getControlPoint();
        transport = device.findService(new UDAServiceType("AVTransport"));
        rendering = device.findService(new UDAServiceType("RenderingControl"));
    }

    @Override public void load(CastMediaInfo media, Consumer<Boolean> done) {
        control.execute(new SetAVTransportURI(transport, media.getUrl(), DidlLite.build(media)) {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void play(Consumer<Boolean> done) {
        control.execute(new Play(transport, "1") {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void pause(Consumer<Boolean> done) {
        control.execute(new Pause(transport) {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void stop(Consumer<Boolean> done) {
        control.execute(new Stop(transport) {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void seek(long positionMs, Consumer<Boolean> done) {
        long secs = positionMs / 1000L;
        String target = String.format(Locale.US, "%d:%02d:%02d", secs / 3600, (secs / 60) % 60, secs % 60);
        control.execute(new Seek(transport, target) {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void volume(long percent, Consumer<Boolean> done) {
        if (rendering == null) {
            done.accept(false);
            return;
        }
        control.execute(new SetVolume(rendering, percent) {
            @Override public void success(ActionInvocation invocation) { done.accept(true); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(false);
            }
        });
    }

    @Override public void position(Consumer<PositionInfo> done) {
        control.execute(new GetPositionInfo(transport) {
            @Override public void received(ActionInvocation invocation, PositionInfo info) { done.accept(info); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(null);
            }
        });
    }

    @Override public void transport(Consumer<TransportInfo> done) {
        control.execute(new GetTransportInfo(transport) {
            @Override public void received(ActionInvocation invocation, TransportInfo info) { done.accept(info); }
            @Override public void failure(ActionInvocation invocation, UpnpResponse response, String message) {
                done.accept(null);
            }
        });
    }
}
