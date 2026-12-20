package com.nworldtv.nativeapp.dlna;

import android.util.Log;

import com.nworldtv.nativeapp.AppLog;
import com.nworldtv.nativeapp.SettingsStore;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class DlnaHttpServer implements Closeable {
    interface DiagnosticProvider {
        String getFullDiagnostic();
    }

    interface PhoneDiscoveryCallback {
        void onRemoteSeen(String remoteIp);
    }

    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final int SOCKET_TIMEOUT_MS = 8000;
    private static final int CORE_WORKERS = 2;
    private static final int MAX_WORKERS = 12;
    private static final int QUEUE_CAPACITY = 32;

    private final SettingsStore settings;
    private final PlaybackQueue queue;
    private final DlnaControlListener listener;
    private final DiagnosticProvider diagnosticProvider;
    private final PhoneDiscoveryCallback phoneCallback;

    private final AtomicInteger httpRequests = new AtomicInteger();
    private volatile String lastHttp = "无";

    private ServerSocket serverSocket;
    private ExecutorService acceptExecutor;
    private ThreadPoolExecutor clientExecutor;
    private volatile boolean running;

    DlnaHttpServer(SettingsStore settings, PlaybackQueue queue, DlnaControlListener listener,
                   DiagnosticProvider diagnosticProvider, PhoneDiscoveryCallback phoneCallback) {
        this.settings = settings;
        this.queue = queue;
        this.listener = listener;
        this.diagnosticProvider = diagnosticProvider;
        this.phoneCallback = phoneCallback;
    }

    void start() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(UpnpProtocol.HTTP_PORT));
        this.serverSocket = socket;
        this.running = true;

        this.clientExecutor = new ThreadPoolExecutor(
                CORE_WORKERS,
                MAX_WORKERS,
                30L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "dlna-http-worker");
                    thread.setDaemon(true);
                    return thread;
                }
        );
        this.clientExecutor.allowCoreThreadTimeOut(true);

        this.acceptExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "dlna-http-accept");
            thread.setDaemon(true);
            return thread;
        });
        this.acceptExecutor.execute(this::acceptLoop);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                try {
                    clientExecutor.execute(() -> handleClient(client));
                } catch (RejectedExecutionException rejected) {
                    Log.w(AppLog.TAG, "HTTP worker pool full, rejecting connection");
                    try {
                        respond(client, 503, "text/plain; charset=utf-8", "server busy");
                    } catch (IOException ignored) {
                    } finally {
                        closeQuietly(client);
                    }
                }
            } catch (IOException e) {
                if (running) {
                    Log.e(AppLog.TAG, "http accept", e);
                }
            }
        }
    }

    private void handleClient(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(SOCKET_TIMEOUT_MS);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            String headers = readHeaders(in);
            if (headers == null) {
                return;
            }
            String[] firstLine = headers.split("\r?\n", 2)[0].split(" ");
            if (firstLine.length < 2) {
                respond(socket, 400, "text/plain; charset=utf-8", "bad request");
                return;
            }
            int contentLength = parseContentLength(headers);
            if (contentLength < 0 || contentLength > MAX_BODY_BYTES) {
                respond(socket, 413, "text/plain; charset=utf-8", "too large");
                return;
            }
            String body = readBody(in, contentLength);
            String path = firstLine[1].split("\\?", 2)[0];

            lastHttp = socket.getRemoteSocketAddress() + " -> " + socket.getLocalAddress().getHostAddress() + " " + path;
            String remoteIp = socket.getInetAddress().getHostAddress();
            if (SsdpDiscovery.isHotspotPhoneIp(remoteIp)) {
                phoneCallback.onRemoteSeen(remoteIp);
            }
            httpRequests.incrementAndGet();
            Log.i(AppLog.TAG, "HTTP " + lastHttp);

            routeRequest(socket, path, headers, body);
        } catch (Exception e) {
            Log.w(AppLog.TAG, "http request", e);
        }
    }

    private void routeRequest(Socket socket, String path, String headers, String body) throws IOException {
        if ("/".equals(path)) {
            respond(socket, 200, "text/html; charset=utf-8",
                    "<!doctype html><html><meta charset='utf-8'><title>车机 DLNA Demo</title>"
                            + "<body><h2>车机 DLNA Demo 正在运行</h2>"
                            + "<p>如果手机能看到这个页面，说明手机到车机的 HTTP 网络可达。</p>"
                            + "<p><a href='/device.xml'>查看 DLNA 设备描述</a></p></body></html>");
        } else if ("/diag".equals(path)) {
            respond(socket, 200, "text/plain; charset=utf-8", diagnosticProvider.getFullDiagnostic());
        } else if ("/device.xml".equals(path)) {
            respond(socket, 200, "text/xml; charset=utf-8", UpnpProtocol.buildDeviceXml(settings.deviceName()));
        } else if ("/AVTransport.xml".equals(path)
                || "/RenderingControl.xml".equals(path)
                || "/ConnectionManager.xml".equals(path)) {
            respond(socket, 200, "text/xml; charset=utf-8", UpnpProtocol.buildScpdXml(path));
        } else if (path.startsWith("/control/")) {
            handleSoap(socket, path, UpnpProtocol.parseHttpHeader(headers, "SOAPACTION"), body);
        } else if (path.startsWith("/event/")) {
            respond(socket, 200, "text/plain", "");
        } else {
            respond(socket, 404, "text/plain; charset=utf-8",
                    "CarDlna Demo: 未找到路径 " + path + "。请访问 / 或 /device.xml");
        }
    }

    private void handleSoap(Socket socket, String path, String soapActionHeader, String requestBody) throws IOException {
        if (soapActionHeader == null || soapActionHeader.trim().isEmpty()) {
            respond(socket, 400, "text/xml; charset=utf-8",
                    UpnpProtocol.buildSoapFault("401", "Missing SOAPACTION header"));
            return;
        }
        String serviceType = path.endsWith("AVTransport") ? UpnpProtocol.AV_TRANSPORT
                : path.endsWith("RenderingControl") ? UpnpProtocol.RENDERING_CONTROL
                : UpnpProtocol.CONNECTION_MANAGER;
        String cleaned = soapActionHeader.replace("\"", "").trim();
        String action = cleaned.substring(cleaned.lastIndexOf('#') + 1).trim();
        if (action.isEmpty()) {
            respond(socket, 400, "text/xml; charset=utf-8",
                    UpnpProtocol.buildSoapFault("401", "Empty SOAP action"));
            return;
        }
        if (!action.startsWith("Get")) {
            Log.i(AppLog.TAG, "SOAP action=" + action);
        }

        String values = dispatchSoapAction(action, requestBody);
        if (values == null) {
            Log.w(AppLog.TAG, "unsupported action " + action);
            respond(socket, 500, "text/xml; charset=utf-8",
                    UpnpProtocol.buildSoapFault("401", "Invalid Action"));
            return;
        }
        respond(socket, 200, "text/xml; charset=utf-8",
                UpnpProtocol.buildSoapResponse(serviceType, action, values));
    }

    private String dispatchSoapAction(String action, String requestBody) {
        switch (action) {
            case "SetAVTransportURI": {
                String incoming = UpnpProtocol.extractXmlTag(requestBody, "CurrentURI");
                String meta = UpnpProtocol.extractXmlTag(requestBody, "CurrentURIMetaData");
                PlaybackQueue.SetUriResult result = queue.setCurrentUri(incoming, meta);
                Log.i(AppLog.TAG, "new stream changed=" + result.changed);
                if (result.changed) {
                    listener.onIncomingStream();
                    listener.onSetUrl(result.url);
                }
                return "";
            }
            case "SetNextAVTransportURI": {
                String nextUri = UpnpProtocol.extractXmlTag(requestBody, "NextURI");
                String nextMeta = UpnpProtocol.extractXmlTag(requestBody, "NextURIMetaData");
                queue.setNextUri(nextUri, nextMeta);
                return "";
            }
            case "Play":
                queue.setTransportState("PLAYING");
                listener.onPlayRequest();
                return "";
            case "Pause":
                queue.setTransportState("PAUSED_PLAYBACK");
                listener.onPauseRequest();
                return "";
            case "Stop":
                queue.setTransportState("STOPPED");
                listener.onStopRequest();
                return "";
            case "Seek": {
                String unit = UpnpProtocol.extractXmlTag(requestBody, "Unit");
                String target = UpnpProtocol.extractXmlTag(requestBody, "Target");
                Log.i(AppLog.TAG, "seek unit=" + unit + " target=" + target);
                listener.onSeek(UpnpProtocol.parseTimeMs(target));
                return "";
            }
            case "Next": {
                String next = queue.advanceToNext();
                if (next != null) {
                    listener.onSwitchVideo(next);
                } else {
                    listener.onStatusMessage("没有下一集地址：请先在手机切集，或由手机应用提供 DLNA 下一集地址");
                }
                return "";
            }
            case "Previous": {
                String prev = queue.movePrevious();
                if (prev != null) {
                    listener.onSwitchVideo(prev);
                } else {
                    listener.onStatusMessage("没有上一集地址：手机应用未向 DLNA 提供剧集列表");
                }
                return "";
            }
            case "GetTransportInfo": {
                PlaybackQueue.Snapshot snap = queue.snapshot();
                return "<CurrentTransportState>" + snap.transportState + "</CurrentTransportState>"
                        + "<CurrentTransportStatus>OK</CurrentTransportStatus>"
                        + "<CurrentSpeed>1</CurrentSpeed>";
            }
            case "GetPositionInfo": {
                PlaybackQueue.Snapshot snap = queue.snapshot();
                ProgressSnapshot progress = listener.getProgressSnapshot();
                String durationText = UpnpProtocol.formatTimeMs(progress.durationMs);
                String positionText = UpnpProtocol.formatTimeMs(progress.positionMs);
                return "<Track>1</Track>"
                        + "<TrackDuration>" + durationText + "</TrackDuration>"
                        + "<TrackMetaData>" + UpnpProtocol.escapeXml(snap.currentMetadata) + "</TrackMetaData>"
                        + "<TrackURI>" + UpnpProtocol.escapeXml(snap.currentUrl) + "</TrackURI>"
                        + "<RelTime>" + positionText + "</RelTime>"
                        + "<AbsTime>" + positionText + "</AbsTime>"
                        + "<RelCount>0</RelCount>"
                        + "<AbsCount>0</AbsCount>";
            }
            case "GetMediaInfo": {
                PlaybackQueue.Snapshot snap = queue.snapshot();
                ProgressSnapshot progress = listener.getProgressSnapshot();
                return "<NrTracks>1</NrTracks>"
                        + "<MediaDuration>" + UpnpProtocol.formatTimeMs(progress.durationMs) + "</MediaDuration>"
                        + "<CurrentURI>" + UpnpProtocol.escapeXml(snap.currentUrl) + "</CurrentURI>"
                        + "<CurrentURIMetaData>" + UpnpProtocol.escapeXml(snap.currentMetadata) + "</CurrentURIMetaData>"
                        + "<NextURI>" + UpnpProtocol.escapeXml(snap.nextUrl) + "</NextURI>"
                        + "<NextURIMetaData>" + UpnpProtocol.escapeXml(snap.nextMetadata) + "</NextURIMetaData>"
                        + "<PlayMedium>NETWORK</PlayMedium>"
                        + "<RecordMedium>NOT_IMPLEMENTED</RecordMedium>"
                        + "<WriteStatus>NOT_IMPLEMENTED</WriteStatus>";
            }
            case "GetTransportSettings":
                return "<PlayMode>NORMAL</PlayMode><RecQualityMode>NOT_IMPLEMENTED</RecQualityMode>";
            case "GetCurrentTransportActions":
                return "<Actions>Play,Pause,Stop,Seek,Next,Previous</Actions>";
            case "GetVolume":
                return "<CurrentVolume>" + listener.getVolume() + "</CurrentVolume>";
            case "SetVolume":
                try {
                    int desired = Integer.parseInt(UpnpProtocol.extractXmlTag(requestBody, "DesiredVolume"));
                    listener.setVolume(Math.max(0, Math.min(100, desired)));
                } catch (NumberFormatException ignored) {
                }
                return "";
            case "GetMute":
                return "<CurrentMute>" + (listener.isMuted() ? "1" : "0") + "</CurrentMute>";
            case "SetMute": {
                String desired = UpnpProtocol.extractXmlTag(requestBody, "DesiredMute");
                boolean muted = "1".equals(desired) || "true".equalsIgnoreCase(desired);
                listener.setMuted(muted);
                return "";
            }
            case "GetProtocolInfo":
                return "<Source></Source><Sink>"
                        + "http-get:*:video/mp4:*,"
                        + "http-get:*:video/x-matroska:*,"
                        + "http-get:*:video/mpeg:*,"
                        + "http-get:*:application/vnd.apple.mpegurl:*,"
                        + "http-get:*:audio/mpeg:*"
                        + "</Sink>";
            case "GetCurrentConnectionIDs":
                return "<ConnectionIDs>0</ConnectionIDs>";
            case "GetCurrentConnectionInfo":
                return "<RcsID>0</RcsID>"
                        + "<AVTransportID>0</AVTransportID>"
                        + "<ProtocolInfo></ProtocolInfo>"
                        + "<PeerConnectionManager></PeerConnectionManager>"
                        + "<PeerConnectionID>-1</PeerConnectionID>"
                        + "<Direction>Input</Direction>"
                        + "<Status>OK</Status>";
            default:
                return null;
        }
    }

    private static String readHeaders(BufferedInputStream in) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        int matchState = 0;
        int value;
        while ((value = in.read()) != -1) {
            if (raw.size() >= MAX_HEADER_BYTES) {
                return null;
            }
            raw.write(value);
            char expected = "\r\n\r\n".charAt(matchState);
            if (value == expected) {
                matchState++;
                if (matchState == 4) {
                    return raw.toString(StandardCharsets.UTF_8.name());
                }
            } else {
                matchState = value == '\r' ? 1 : 0;
            }
        }
        return raw.size() == 0 ? null : raw.toString(StandardCharsets.UTF_8.name());
    }

    private static int parseContentLength(String headers) {
        String raw = UpnpProtocol.parseHttpHeader(headers, "Content-Length");
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String readBody(BufferedInputStream in, int length) throws IOException {
        if (length == 0) {
            return "";
        }
        byte[] body = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = in.read(body, offset, length - offset);
            if (read < 0) {
                break;
            }
            offset += read;
        }
        return new String(body, 0, offset, StandardCharsets.UTF_8);
    }

    private static void respond(Socket socket, int code, String contentType, String content) throws IOException {
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + UpnpProtocol.httpReasonPhrase(code) + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n"
                + "EXT:\r\n\r\n";
        OutputStream out = socket.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    int requestCount() {
        return httpRequests.get();
    }

    String lastHttp() {
        return lastHttp;
    }

    @Override
    public void close() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
            serverSocket = null;
        }
        if (acceptExecutor != null) {
            acceptExecutor.shutdownNow();
            acceptExecutor = null;
        }
        if (clientExecutor != null) {
            clientExecutor.shutdownNow();
            clientExecutor = null;
        }
    }
}
