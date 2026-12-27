package com.shuyu.gsyvideoplayer.cast.dlna;

import static org.junit.Assert.*;

import org.jupnp.android.AndroidUpnpService;
import org.jupnp.controlpoint.ActionCallback;
import org.jupnp.controlpoint.ControlPoint;
import org.jupnp.model.meta.*;
import org.jupnp.model.types.*;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** 17.0.0. Verify the actual SOAP action as well as the session's command ordering. */
public class JupnpActionsTest {
    @Test public void stopRequiresReceiverSuccessAndMissingVolumeFailsWithoutSending() throws Exception {
        List<ActionCallback> sent = new ArrayList<>();
        ClassLoader loader = getClass().getClassLoader();
        ControlPoint point = (ControlPoint) Proxy.newProxyInstance(loader, new Class[]{ControlPoint.class},
                (proxy, method, args) -> {
                    if ("execute".equals(method.getName())) sent.add((ActionCallback) args[0]);
                    return null;
                });
        AndroidUpnpService service = (AndroidUpnpService) Proxy.newProxyInstance(loader,
                new Class[]{AndroidUpnpService.class}, (proxy, method, args) -> point);
        RemoteService av = new RemoteService(new UDAServiceType("AVTransport"),
                new UDAServiceId("AVTransport"), URI.create("/service.xml"), URI.create("/control"),
                URI.create("/events"), new Action[]{new Action("Stop", new ActionArgument[]{
                new ActionArgument("InstanceID", "InstanceID", ActionArgument.Direction.IN)})},
                new StateVariable[]{new StateVariable("InstanceID",
                        new StateVariableTypeDetails(Datatype.Builtin.UI4.getDatatype()))});
        RemoteDevice device = new RemoteDevice(new RemoteDeviceIdentity(new UDN("room-1"), 1800,
                new URL("http://127.0.0.1:8079/device.xml"), null, InetAddress.getLoopbackAddress()),
                new UDADeviceType("MediaRenderer"), new DeviceDetails("TV"), av);
        JupnpActions actions = new JupnpActions(service, device);
        List<Boolean> results = new ArrayList<>();
        actions.stop(results::add);
        assertTrue(results.isEmpty());
        ActionCallback stop = sent.get(0);
        assertEquals("Stop", stop.getActionInvocation().getAction().getName());
        assertEquals("0", stop.getActionInvocation().getInput("InstanceID").toString());
        stop.failure(stop.getActionInvocation(), null, "timeout");
        actions.stop(results::add);
        sent.get(1).success(sent.get(1).getActionInvocation());
        actions.volume(50, results::add);
        assertEquals(java.util.Arrays.asList(false, true, false), results);
        assertEquals(2, sent.size());
    }
}
