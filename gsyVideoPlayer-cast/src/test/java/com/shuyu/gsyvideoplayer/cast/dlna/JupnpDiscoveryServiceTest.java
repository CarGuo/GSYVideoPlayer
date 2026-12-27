package com.shuyu.gsyvideoplayer.cast.dlna;

import static org.junit.Assert.*;

import org.eclipse.jetty.client.api.Request;
import org.jupnp.UpnpServiceConfiguration;
import org.jupnp.model.message.StreamRequestMessage;
import org.jupnp.model.message.StreamResponseMessage;
import org.jupnp.model.message.UpnpRequest;
import org.jupnp.transport.spi.StreamClient;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.EOFException;
import java.io.IOException;
import java.net.URI;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class JupnpDiscoveryServiceTest {
    @Test public void serviceUsesTheAndroidClientWithNullSafeFailureLogging() {
        UpnpServiceConfiguration configuration = new JupnpDiscoveryService().createConfiguration();
        try {
            StreamClient<?> transport = configuration.createStreamClient();
            try {
                assertTrue(transport instanceof JupnpDiscoveryService.Client);
                JupnpDiscoveryService.Client client = (JupnpDiscoveryService.Client) transport;
                assertTrue(client.getConfiguration().getUserAgentValue(1, 0).contains("Android"));
                assertTrue(client.logExecutionException(null));
                assertTrue(client.logExecutionException(new EOFException()));
                assertFalse(client.logExecutionException(new IOException("unreachable")));
                assertTrue(client.logExecutionException(new IllegalStateException("closed")));
            } finally { transport.stop(); }
        } finally { configuration.shutdown(); }
    }

    @Test public void messageLessDescriptorFailuresReturnNoResponseAndLeaveTheExecutorUsable() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicInteger attempts = new AtomicInteger();
        try {
            JupnpDiscoveryService.Client client = new JupnpDiscoveryService.Client(executor) {
                @Override protected Callable<StreamResponseMessage> createCallable(StreamRequestMessage request, Request transport) {
                    // Trigger Future.get -> ExecutionException -> logExecutionException without network I/O.
                    return () -> {
                        attempts.incrementAndGet();
                        throw new EOFException();
                    };
                }
            };
            try {
                for (int i = 0; i < 2; i++) {
                    assertNull(client.sendRequest(new StreamRequestMessage(UpnpRequest.Method.GET,
                            URI.create("http://127.0.0.1/service" + i + ".xml"))));
                }
                assertEquals(2, attempts.get());
            } finally { client.stop(); }
        } finally { executor.shutdownNow(); }
    }
}
