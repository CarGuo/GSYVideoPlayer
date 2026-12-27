package com.shuyu.gsy.sessioncheck;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Base64;
import android.util.Log;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 17.0.0. Device-only H.264 fixture for clients that request RTP over UDP.
 * adb reverse only forwards TCP. Keep this path separate from the TCP RTSP test.
 * Accept and send on IPv4 loopback only, ignoring any requested destination.
 */
final class UdpFixture implements Closeable {
    private static final String TAG = "GSY17Udp";
    private static final int SSRC = 0x47535917, SEQUENCE = 12000, START = 90000;
    private static final Pattern PORTS = Pattern.compile("(?i)client_port=(\\d+)-(\\d+)");
    private final InetAddress loop = InetAddress.getByName("127.0.0.1");
    private final ServerSocket listener = new ServerSocket(0, 1, loop);
    private volatile Socket client;

    UdpFixture(Context context) throws IOException {
        Context app = context.getApplicationContext();
        new Thread(() -> serve(app), "GSY-RTSP-loopback").start();
    }

    String url() { return "rtsp://127.0.0.1:" + listener.getLocalPort() + "/live"; }

    @Override public void close() {
        try { listener.close(); } catch (IOException ignored) {}
        Socket current = client;
        if (current != null) {
            try { current.close(); } catch (IOException ignored) {}
        }
    }

    private void serve(Context app) {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept()) {
                client = socket;
                if (listener.isClosed() || !loop.equals(socket.getInetAddress())) return;
                socket.setSoTimeout(60000);
                stream(app, socket);
            } catch (IOException | RuntimeException failure) {
                if (!listener.isClosed()) Log.w(TAG, "RTSP ended: " + failure.getClass().getSimpleName());
            } finally {
                client = null;
            }
        }
    }

    private void stream(Context app, Socket socket) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        Thread sender = null;
        try (AssetFileDescriptor file = app.getResources().openRawResourceFd(R.raw.test4);
             DatagramSocket first = new DatagramSocket(0, loop);
             DatagramSocket second = new DatagramSocket(first.getLocalPort() ^ 1, loop)) {
            DatagramSocket rtp = (first.getLocalPort() & 1) == 0 ? first : second;
            DatagramSocket rtcp = first == rtp ? second : first;
            extractor.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            MediaFormat video = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                if ("video/avc".equals(format.getString(MediaFormat.KEY_MIME))) {
                    extractor.selectTrack(i);
                    video = format;
                    break;
                }
            }
            if (video == null) throw new IOException("Missing AVC track");
            byte[] sps = parameter(video, "csd-0");
            byte[] pps = parameter(video, "csd-1");
            String profile = String.format(Locale.US, "%02x%02x%02x", sps[1], sps[2], sps[3]);
            String track = url() + "/trackID=1";
            String sdp = "v=0\r\no=- 17 1 IN IP4 127.0.0.1\r\ns=GSY UDP\r\n"
                + "c=IN IP4 127.0.0.1\r\nt=0 0\r\na=control:*\r\na=range:npt=0-\r\n"
                + "m=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n"
                + "a=fmtp:96 packetization-mode=1;profile-level-id=" + profile + ";sprop-parameter-sets="
                + Base64.encodeToString(sps, Base64.NO_WRAP) + "," + Base64.encodeToString(pps, Base64.NO_WRAP)
                + "\r\na=control:trackID=1\r\n";
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                StandardCharsets.US_ASCII));
            String line;
            Sender packets = null;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                String method = line.split(" ", 2)[0];
                int seq = 0, length = 0;
                String transport = "";
                while ((line = reader.readLine()) != null && !line.isEmpty()) {
                    int split = line.indexOf(':');
                    if (split < 0) continue;
                    String key = line.substring(0, split);
                    String value = line.substring(split + 1).trim();
                    if (key.equalsIgnoreCase("CSeq")) seq = Integer.parseInt(value);
                    if (key.equalsIgnoreCase("Transport")) transport = value;
                    if (key.equalsIgnoreCase("Content-Length")) length = Integer.parseInt(value);
                }
                if (line == null || length < 0 || length > 4096) return;
                while (length-- > 0) if (reader.read() == -1) return;
                String status = "200 OK", headers = "", body = "";
                switch (method) {
                    case "OPTIONS":
                        headers = "Public: OPTIONS, DESCRIBE, SETUP, PLAY, GET_PARAMETER, TEARDOWN\r\n";
                        break;
                    case "DESCRIBE":
                        headers = "Content-Base: " + url() + "/\r\nContent-Type: application/sdp\r\n";
                        body = sdp;
                        break;
                    case "SETUP":
                        Matcher ports = PORTS.matcher(transport);
                        if (!ports.find() || transport.toUpperCase(Locale.US).contains("/TCP")) {
                            status = "461 Unsupported Transport";
                            break;
                        }
                        int a = Integer.parseInt(ports.group(1)), b = Integer.parseInt(ports.group(2));
                        if (a < 1024 || b != a + 1 || b > 65535) return;
                        packets = new Sender(extractor, sps, pps, rtp, rtcp, a);
                        headers = "Session: 17;timeout=60\r\nTransport: RTP/AVP;unicast;source=127.0.0.1;"
                            + "client_port=" + a + "-" + b + ";server_port=" + rtp.getLocalPort() + "-"
                            + rtcp.getLocalPort() + ";ssrc=" + Integer.toHexString(SSRC) + "\r\n";
                        break;
                    case "PLAY":
                        if (packets == null) { status = "455 Method Not Valid in This State"; break; }
                        headers = "Session: 17\r\nRange: npt=0.000-\r\nRTP-Info: url=" + track
                            + ";seq=" + SEQUENCE + ";rtptime=" + START + "\r\n";
                        break;
                    case "TEARDOWN": case "GET_PARAMETER":
                        headers = "Session: 17\r\n";
                        break;
                    default: status = "405 Method Not Allowed";
                }
                String response = "RTSP/1.0 " + status + "\r\nCSeq: " + seq + "\r\n" + headers
                    + "Content-Length: " + body.length() + "\r\n\r\n" + body;
                socket.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                if ("TEARDOWN".equals(method)) return;
                if ("PLAY".equals(method) && packets != null && sender == null) {
                    sender = new Thread(packets, "GSY-RTP-loopback");
                    sender.start();
                }
            }
        } finally {
            if (sender != null) {
                sender.interrupt();
                try { sender.join(); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            extractor.release();
        }
    }

    private static byte[] parameter(MediaFormat format, String key) throws IOException {
        ByteBuffer csd = format.getByteBuffer(key).duplicate();
        while (csd.hasRemaining() && csd.get(csd.position()) == 0) csd.get();
        if (csd.hasRemaining() && csd.get(csd.position()) == 1) csd.get();
        if (csd.remaining() < 4) throw new IOException("Invalid AVC config");
        byte[] data = new byte[csd.remaining()];
        csd.get(data);
        return data;
    }

    private final class Sender implements Runnable {
        private final MediaExtractor extractor;
        private final byte[] sps, pps;
        private final DatagramSocket rtp, rtcp;
        private final int port;
        private final ByteBuffer packet = ByteBuffer.allocate(1200);
        private int sequence = SEQUENCE, packets, octets, timestamp;

        Sender(MediaExtractor extractor, byte[] sps, byte[] pps, DatagramSocket rtp,
               DatagramSocket rtcp, int port) {
            this.extractor = extractor;
            this.sps = sps;
            this.pps = pps;
            this.rtp = rtp;
            this.rtcp = rtcp;
            this.port = port;
        }

        @Override public void run() {
            try {
                ByteBuffer frame = ByteBuffer.allocate(1 << 20);
                Thread.sleep(100);
                long start = System.nanoTime();
                // test4.mp4 has a constant 15 fps decode cadence with reordered B-frames.
                // Pace in decoding order and retain the extractor presentation time for RTP.
                long ordinal = 0, epoch = 0;
                while (!Thread.currentThread().isInterrupted() && !rtp.isClosed()) {
                    frame.clear();
                    int length = extractor.readSampleData(frame, 0);
                    if (length < 0) {
                        if (ordinal == 0) throw new IOException("Empty AVC track");
                        epoch = ordinal * 6000;
                        extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                        continue;
                    }
                    long remaining = start + ordinal * 1_000_000_000L / 15 - System.nanoTime();
                    if (remaining > 0) Thread.sleep(remaining / 1_000_000, (int) (remaining % 1_000_000));
                    timestamp = START + (int) (epoch + extractor.getSampleTime() * 9 / 100);
                    if ((extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        nal(sps, 0, sps.length, false);
                        nal(pps, 0, pps.length, false);
                    }
                    accessUnit(frame.array(), length);
                    if (ordinal % 15 == 0) report(START + (int) (ordinal * 6000));
                    ordinal++;
                    extractor.advance();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException failure) {
                if (!rtp.isClosed()) Log.w(TAG, "RTP ended: " + failure.getClass().getSimpleName());
            }
        }

        private void accessUnit(byte[] data, int end) throws IOException {
            // Android MP4 extractors normally convert AVCC to Annex B. Handle either framing.
            int pos = 0;
            ByteBuffer sizes = ByteBuffer.wrap(data, 0, end);
            while (pos + 4 < end) {
                int n = sizes.getInt(pos);
                if (n <= 0 || n > end - pos - 4) break;
                pos += 4 + n;
            }
            if (pos == end) {
                for (pos = 0; pos < end; ) {
                    int n = sizes.getInt(pos);
                    pos += 4;
                    nal(data, pos, n, pos + n == end);
                    pos += n;
                }
                return;
            }
            pos = prefix(data, 0, end);
            if (pos == end) throw new IOException("Invalid H.264 sample");
            while (pos < end) {
                int next = prefix(data, pos + 3, end);
                int finish = next;
                while (finish > pos + 3 && data[finish - 1] == 0) finish--;
                if (finish > pos + 3) nal(data, pos + 3, finish - pos - 3, next == end);
                pos = next;
            }
        }

        private void nal(byte[] source, int offset, int length, boolean last) throws IOException {
            boolean fragmented = length > packet.capacity() - 12;
            int header = source[offset] & 255;
            if (fragmented) { offset++; length--; }
            boolean first = true;
            while (length > 0 && !rtp.isClosed()) {
                int chunk = Math.min(length, packet.capacity() - (fragmented ? 14 : 12));
                boolean end = chunk == length;
                packet.clear();
                packet.put((byte) 0x80).put((byte) (96 | (last && end ? 128 : 0)))
                    .putShort((short) sequence++).putInt(timestamp).putInt(SSRC);
                if (fragmented) {
                    packet.put((byte) ((header & 0xe0) | 28));
                    packet.put((byte) ((header & 31) | (first ? 128 : 0) | (end ? 64 : 0)));
                }
                packet.put(source, offset, chunk);
                rtp.send(new DatagramPacket(packet.array(), packet.position(), loop, port));
                packets++;
                octets += packet.position() - 12;
                offset += chunk;
                length -= chunk;
                first = false;
            }
        }

        private void report(int clock) throws IOException {
            // Compound RTCP sender report and SDES CNAME for the same SSRC.
            long now = System.currentTimeMillis();
            ByteBuffer sr = ByteBuffer.allocate(44);
            sr.putInt(0x80c80006).putInt(SSRC).putInt((int) (now / 1000 + 2208988800L))
                .putInt((int) (((now % 1000) << 32) / 1000)).putInt(clock).putInt(packets).putInt(octets)
                .putInt(0x81ca0003).putInt(SSRC).put((byte) 1).put((byte) 3)
                .put("gsy".getBytes(StandardCharsets.US_ASCII));
            rtcp.send(new DatagramPacket(sr.array(), sr.capacity(), loop, port + 1));
        }
    }

    private static int prefix(byte[] data, int i, int end) {
        while (i + 2 < end) {
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1) return i;
            i++;
        }
        return end;
    }
}
