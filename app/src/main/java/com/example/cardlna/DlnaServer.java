package com.nworldtv.nativeapp;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Small, deliberately dependency-free UPnP AV MediaRenderer (not screen mirroring). */
final class DlnaServer implements Closeable {
    private static final String TAG = "CarDlna";
    private static final String GROUP = "239.255.255.250";
    private static final int HTTP_PORT = 49152;
    private static final String UUID = "uuid:b5134c8c-82c5-46f3-a972-dc14e31b1242";
    private static final String ROOT = "upnp:rootdevice";
    private static final String DEVICE = "urn:schemas-upnp-org:device:MediaRenderer:1";
    private static final String AV = "urn:schemas-upnp-org:service:AVTransport:1";
    private static final String RC = "urn:schemas-upnp-org:service:RenderingControl:1";
    private static final String CM = "urn:schemas-upnp-org:service:ConnectionManager:1";
    private static final String[] TYPES = { ROOT, UUID, DEVICE, AV, RC, CM };
    private final MainActivity activity;
    private final SettingsStore settings;
    private final List<MulticastSocket> sockets = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final List<NetworkInterface> interfaces = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String, MulticastSocket> joined = new HashMap<>();
    private final Object networkLock = new Object();
    private WifiManager.MulticastLock lock;
    private ServerSocket http;
    private volatile boolean running;
    private volatile String url = "";
    private volatile String metadata = "";
    private volatile String nextUrl = "";
    private volatile String nextMetadata = "";
    private final List<String> history = new ArrayList<>();
    private int historyIndex = -1;
    private volatile String transport = "STOPPED";
    private final AtomicInteger searches = new AtomicInteger();
    private final AtomicInteger replies = new AtomicInteger();
    private final AtomicInteger announcements = new AtomicInteger();
    private volatile String lastSearch = "无";
    private volatile String lastError = "无";
    private volatile String interfaceList = "";
    private volatile String networkList = "";
    private volatile String missing = "";
    private volatile String lastHttp = "无";
    private volatile String lastNetworkStatus = "";
    private final AtomicInteger httpRequests = new AtomicInteger();
    private final AtomicInteger routedNotifies = new AtomicInteger();
    private volatile String routedTarget = "";
    private volatile String routedResult = "未启动";
    private volatile String routedHost = "";
    private volatile boolean routedThreadRunning;
    private volatile String lastPhone = "";

    synchronized boolean toggleRoutedExperiment(String phone) {
        if (!routedTarget.isEmpty()) {
            routedTarget = "";
            routedResult = "已停止";
            return false;
        }
        try {
            InetAddress target = InetAddress.getByName(phone);
            if (!(target instanceof Inet4Address) || !phone.matches("192\\.168\\.15\\.(?:[2-9]|1[0-4])")) {
                activity.show("仅允许当前车机热点的 192.168.15.2–14 手机 IP，请输入 iPhone Wi-Fi 设置中的地址");
                return false;
            }
            String host = routedEthernetHost();
            if (host.isEmpty()) {
                activity.show("当前未找到原 CarPlay 路由逻辑使用的 eth*=198.18.x.x 地址");
                return false;
            }
            routedHost = host;
            routedTarget = phone;
            lastPhone = phone;
            routedResult = "准备从 " + host + " 向 " + phone + ":1900 发送 SSDP NOTIFY（实验性，发送成功不代表手机收到）";
            if (!routedThreadRunning) {
                routedThreadRunning = true;
                new Thread(this::runRoutedExperiment, "dlna-routed-experiment").start();
            }
            return true;
        } catch (Exception e) {
            activity.show("IP 无效: " + e);
            return false;
        }
    }

    private String routedEthernetHost() throws SocketException {
        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        while (all != null && all.hasMoreElements()) {
            NetworkInterface nic = all.nextElement();
            if (!nic.isUp() || !nic.getName().startsWith("eth")) continue;
            for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                InetAddress ip = address.getAddress();
                if (ip instanceof Inet4Address && ip.getHostAddress().startsWith("198.18.")) return ip.getHostAddress();
            }
        }
        return "";
    }

    private void runRoutedExperiment() {
        try {
            while (running && !routedTarget.isEmpty()) {
                String phone = routedTarget;
                try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(InetAddress.getByName(routedHost), 0))) {
                    int first = phone.equals("auto") ? 2 : Integer.parseInt(phone.substring(phone.lastIndexOf('.') + 1));
                    int last = phone.equals("auto") ? 14 : first;
                    for (int host = first; host <= last && running && phone.equals(routedTarget); host++) {
                        InetAddress destination = InetAddress.getByName("192.168.15." + host);
                        for (String type : TYPES) {
                            if (!running || !phone.equals(routedTarget)) break;
                            String msg = "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nCACHE-CONTROL: max-age=120\r\nLOCATION: http://" + routedHost + ":" + HTTP_PORT + "/device.xml\r\nNT: " + type + "\r\nNTS: ssdp:alive\r\nSERVER: Android/9 UPnP/1.0 CarDlna/0.1\r\nUSN: " + usn(type) + "\r\n\r\n";
                            byte[] payload = msg.getBytes(StandardCharsets.UTF_8);
                            socket.send(new DatagramPacket(payload, payload.length, destination, 1900));
                            routedNotifies.incrementAndGet();
                        }
                    }
                    routedResult = phone.equals("auto") ? "自动尝试热点客户端发现" : "已向 " + phone + ":1900 定向通告";
                } catch (Exception e) {
                    routedResult = "路由实验发送失败: " + e;
                    Log.w(TAG, routedResult, e);
                }
                for (int i = 0; i < 15 && running && !routedTarget.isEmpty(); i++) try { Thread.sleep(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            }
        } finally {
            routedThreadRunning = false;
            // A settings change can replace the target while the previous worker is exiting.
            if (running && !routedTarget.isEmpty()) {
                routedThreadRunning = true;
                new Thread(this::runRoutedExperiment, "dlna-routed-experiment").start();
            }
        }
    }
    void startSavedPhone() {
        String phone = settings.phone();
        if (phone.isEmpty()) phone = lastPhone;
        if (!phone.isEmpty() && !phone.equals(routedTarget)) {
            routedTarget = "";
            toggleRoutedExperiment(phone);
        } else if (phone.isEmpty() && routedTarget.isEmpty()) {
            try {
                routedHost = routedEthernetHost();
                if (!routedHost.isEmpty()) {
                    routedTarget = "auto";
                    routedResult = "自动尝试热点客户端发现";
                    if (!routedThreadRunning) { routedThreadRunning = true; new Thread(this::runRoutedExperiment, "dlna-routed-experiment").start(); }
                }
            } catch (Exception e) { Log.w(TAG, "auto hotspot", e); }
        }
    }
    void restartDiscovery() {
        routedTarget = "";
        startSavedPhone();
        announce();
    }
    void closeCurrentStream() {
        url = ""; metadata = ""; nextUrl = ""; nextMetadata = "";
        transport = "STOPPED";
        activity.clearVideo();
    }

    synchronized void localPause() { transport = "PAUSED_PLAYBACK"; activity.pauseVideo(); }
    synchronized void localPlay() {
        if (url.isEmpty()) { activity.show("没有可重播的视频，请从手机投送"); return; }
        transport = "PLAYING";
        activity.playVideo();
    }
    synchronized void localStop() { transport = "STOPPED"; activity.stopVideo(); }
    synchronized void previous() {
        if (historyIndex <= 0) { activity.show("没有上一集地址：手机应用未向 DLNA 提供剧集列表"); return; }
        switchTo(history.get(--historyIndex), "");
    }
    synchronized void next() {
        if (advanceToNext()) return;
        activity.show("没有下一集地址：请先在手机切集，或由手机应用提供 DLNA 下一集地址");
    }
    synchronized boolean advanceToNext() {
        if (historyIndex + 1 < history.size()) { switchTo(history.get(++historyIndex), ""); return true; }
        if (!nextUrl.isEmpty()) {
            String target = nextUrl; String targetMetadata = nextMetadata;
            nextUrl = ""; nextMetadata = "";
            recordUrl(target); switchTo(target, targetMetadata);
            return true;
        }
        return false;
    }
    private void switchTo(String target, String meta) {
        url = target; metadata = meta; transport = "PLAYING";
        activity.switchVideo(target);
    }
    private synchronized void recordUrl(String target) {
        if (target.isEmpty() || (historyIndex >= 0 && target.equals(history.get(historyIndex)))) return;
        while (history.size() > historyIndex + 1) history.remove(history.size() - 1);
        history.add(target);
        if (history.size() > 25) history.remove(0);
        historyIndex = history.size() - 1;
    }

    DlnaServer(MainActivity activity) { this.activity = activity; this.settings = new SettingsStore(activity); }
    void start() {
        running = true;
        new Thread(this::run, "dlna-init").start();
    }
    private void run() {
        try {
            WifiManager wifi = (WifiManager) activity.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            lock = wifi.createMulticastLock("car-dlna-ssdp"); lock.setReferenceCounted(false); lock.acquire();
            http = new ServerSocket(); http.setReuseAddress(true);
            http.bind(new InetSocketAddress(HTTP_PORT));
            new Thread(this::serve, "dlna-http").start();
            scanInterfaces();
            startSavedPhone();
            new Thread(() -> { while (running) { activity.showDiagnostic(diagnostic()); try { Thread.sleep(1000); } catch (InterruptedException ignored) { break; } } }, "dlna-diagnostics").start();
            new Thread(() -> { while (running) { announce(); try { Thread.sleep(15000); } catch (InterruptedException ignored) { break; } } }, "ssdp-alive").start();
            new Thread(() -> { while (running) { try { Thread.sleep(10000); if (running) scanInterfaces(); } catch (InterruptedException ignored) { break; } catch (Exception e) { lastError = "重新扫描: " + e; Log.w(TAG, lastError, e); } } }, "dlna-network-scan").start();
        } catch (Exception e) {
            lastError = "启动失败: " + e; Log.e(TAG, "start", e);
            activity.show(e instanceof BindException ? "服务端口已被占用，请关闭或卸载旧版投屏 Demo 后重试" : "投屏服务启动失败，请重启应用");
            close();
        }
    }
    private void scanInterfaces() throws Exception {
        synchronized (networkLock) {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            StringBuilder listing = new StringBuilder();
            Set<String> active = new HashSet<>();
            boolean hotspot = false;
            while (all != null && all.hasMoreElements()) {
                NetworkInterface nic = all.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                StringBuilder addresses = new StringBuilder();
                for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                    if (address.getAddress() instanceof Inet4Address && !address.getAddress().isLoopbackAddress()) {
                        String ip = address.getAddress().getHostAddress();
                        if (addresses.length() > 0) addresses.append(',');
                        addresses.append(ip);
                        if (ip.startsWith("192.168.15.")) hotspot = true;
                    }
                }
                if (addresses.length() == 0) continue;
                listing.append(nic.getName()).append('=').append(addresses).append(' ');
                if (!nic.supportsMulticast()) { lastError = nic.getName() + " 不支持组播"; continue; }
                String key = nic.getName() + "=" + addresses;
                active.add(key);
                if (joined.containsKey(key)) continue;
                try {
                    MulticastSocket socket = new MulticastSocket(null);
                    socket.setReuseAddress(true);
                    socket.bind(new InetSocketAddress(1900));
                    socket.setNetworkInterface(nic);
                    socket.setTimeToLive(2);
                    socket.joinGroup(new InetSocketAddress(InetAddress.getByName(GROUP), 1900), nic);
                    interfaces.add(nic); sockets.add(socket); joined.put(key, socket);
                    new Thread(() -> receive(socket, nic), "ssdp-" + nic.getName()).start();
                } catch (Exception e) { lastError = "SSDP " + nic.getName() + ": " + e; Log.w(TAG, lastError, e); }
            }
            for (String key : new ArrayList<>(joined.keySet())) if (!active.contains(key)) {
                MulticastSocket socket = joined.remove(key);
                int index = sockets.indexOf(socket);
                if (index >= 0) { sockets.remove(index); interfaces.remove(index); }
                socket.close();
            }
            interfaceList = listing.toString();
            missing = !hotspot && listing.indexOf("198.18.") >= 0 ? "未发现热点网段接口（手机网关如为 192.168.15.1，本应用目前不能直接监听它；198.18.x.x 不等于热点地址）。" : "";
            networkList = networkSummary();
            lastNetworkStatus = missing;
        }
    }
    private String networkSummary() {
        StringBuilder result = new StringBuilder();
        try {
            ConnectivityManager cm = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) for (Network network : cm.getAllNetworks()) {
                LinkProperties props = cm.getLinkProperties(network);
                if (props != null) result.append(props.getInterfaceName()).append(' ').append(props.getLinkAddresses()).append(" routes=").append(props.getRoutes()).append("; ");
            }
        } catch (Exception e) { result.append("不可读取: ").append(e); }
        return result.toString();
    }
    private String localHost(NetworkInterface nic) throws SocketException {
        for (InterfaceAddress a : nic.getInterfaceAddresses()) if (a.getAddress() instanceof Inet4Address && !a.getAddress().isLoopbackAddress()) return a.getAddress().getHostAddress();
        return "127.0.0.1";
    }
    private void receive(MulticastSocket socket, NetworkInterface nic) {
        byte[] bytes = new byte[4096];
        while (running) try {
            DatagramPacket packet = new DatagramPacket(bytes, bytes.length); socket.receive(packet);
            String text = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
            if (!text.toUpperCase(Locale.US).startsWith("M-SEARCH")) continue;
            String st = header(text, "ST");
            if (st == null) continue;
            searches.incrementAndGet();
            lastSearch = nic.getName() + " " + packet.getSocketAddress() + " ST=" + st;
            Log.i(TAG, "M-SEARCH " + lastSearch);
            for (String type : TYPES) if (st.equalsIgnoreCase("ssdp:all") || st.equalsIgnoreCase(type)) {
                String result = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=120\r\nEXT:\r\nLOCATION: http://" + localHost(nic) + ":" + HTTP_PORT + "/device.xml\r\nSERVER: Android/9 UPnP/1.0 CarDlna/0.1\r\nST: " + type + "\r\nUSN: " + usn(type) + "\r\n\r\n";
                byte[] data = result.getBytes(StandardCharsets.UTF_8);
                // Reply from this interface's real address, not the cellular/default-route interface.
                try (DatagramSocket response = new DatagramSocket(new InetSocketAddress(InetAddress.getByName(localHost(nic)), 0))) {
                    response.send(new DatagramPacket(data, data.length, packet.getSocketAddress()));
                    replies.incrementAndGet();
                }
            }
        } catch (Exception e) { if (running) { lastError = "接收/回包 " + nic.getName() + ": " + e; Log.w(TAG, lastError, e); } }
    }
    private void announce() {
        synchronized (networkLock) { for (int i = 0; i < sockets.size(); i++) try {
            MulticastSocket socket = sockets.get(i); NetworkInterface nic = interfaces.get(i);
            for (String type : TYPES) {
                String msg = "NOTIFY * HTTP/1.1\r\nHOST: " + GROUP + ":1900\r\nCACHE-CONTROL: max-age=120\r\nLOCATION: http://" + localHost(nic) + ":" + HTTP_PORT + "/device.xml\r\nNT: " + type + "\r\nNTS: ssdp:alive\r\nSERVER: Android/9 UPnP/1.0 CarDlna/0.1\r\nUSN: " + usn(type) + "\r\n\r\n";
                byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(GROUP), 1900));
                announcements.incrementAndGet();
            }
        } catch (Exception e) { lastError = "广播: " + e; Log.w(TAG, lastError, e); } }
    }
    private String diagnostic() {
        return "网络：" + interfaceList + " | SSDP " + interfaces.size() + "\n" + missing + "\n路由实验：" + routedResult + " | 定向通告 " + routedNotifies.get() + " 次\n发现诊断：收到搜索 " + searches.get() + " 次 | 回包 " + replies.get() + " 次 | 广播 " + announcements.get() + " 次 | HTTP " + httpRequests.get() + " 次\n最后搜索：" + lastSearch + "\n最后 HTTP：" + lastHttp + "\n播放进度：" + activity.progressDiagnostic() + "\n最近错误：" + lastError;
    }
    private static String usn(String type) { return UUID.equals(type) ? UUID : UUID + "::" + type; }
    private void serve() {
        while (running) try {
            Socket client = http.accept();
            new Thread(() -> handle(client), "dlna-client").start();
        } catch (IOException e) { if (running) Log.e(TAG, "http", e); }
    }
    private void handle(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(8000);
            InputStream in = socket.getInputStream(); ByteArrayOutputStream raw = new ByteArrayOutputStream();
            int state = 0, b;
            while ((b = in.read()) != -1 && raw.size() < 32768) {
                raw.write(b); state = b == "\r\n\r\n".charAt(state) ? state + 1 : (b == '\r' ? 1 : 0);
                if (state == 4) break;
            }
            String headers = raw.toString("UTF-8");
            String[] first = headers.split("\r?\n", 2)[0].split(" ");
            if (first.length < 2) return;
            int length = 0; try { length = Integer.parseInt(header(headers, "Content-Length")); } catch (Exception ignored) {}
            if (length > 1024 * 1024 || length < 0) { respond(socket, 413, "text/plain", "too large"); return; }
            byte[] body = new byte[length]; int at = 0;
            while (at < length) { int n = in.read(body, at, length - at); if (n < 0) break; at += n; }
            String request = new String(body, 0, at, StandardCharsets.UTF_8);
            String path = first[1].split("\\?", 2)[0];
            lastHttp = client.getRemoteSocketAddress() + " -> " + client.getLocalAddress().getHostAddress() + " " + path;
            String remote = client.getInetAddress().getHostAddress();
            if (remote.startsWith("192.168.15.") && remote.matches("192\\.168\\.15\\.(?:[2-9]|1[0-4])") && !remote.equals(lastPhone)) {
                lastPhone = remote;
                activity.onPhoneDiscovered(remote);
                if (settings.phone().isEmpty()) startSavedPhone();
            }
            httpRequests.incrementAndGet();
            Log.i(TAG, "HTTP " + lastHttp);
            if (path.equals("/")) respond(socket, 200, "text/html; charset=utf-8", "<!doctype html><html><meta charset='utf-8'><title>车机 DLNA Demo</title><body><h2>车机 DLNA Demo 正在运行</h2><p>如果手机能看到这个页面，说明手机到车机的 HTTP 网络可达。</p><p><a href='/device.xml'>查看 DLNA 设备描述</a></p></body></html>");
            else if (path.equals("/diag")) respond(socket, 200, "text/plain; charset=utf-8", diagnostic() + "\nAndroid Network/路由：" + networkList + "\n");
            else if (path.equals("/device.xml")) respond(socket, 200, "text/xml; charset=utf-8", device());
            else if (path.equals("/AVTransport.xml") || path.equals("/RenderingControl.xml") || path.equals("/ConnectionManager.xml")) respond(socket, 200, "text/xml; charset=utf-8", scpd(path));
            else if (path.startsWith("/control/")) respond(socket, 200, "text/xml; charset=utf-8", soap(path, header(headers, "SOAPACTION"), request));
            else if (path.startsWith("/event/")) respond(socket, 200, "text/plain", "");
            else respond(socket, 404, "text/plain; charset=utf-8", "CarDlna Demo: 未找到路径 " + path + "。请访问 / 或 /device.xml");
        } catch (Exception e) { Log.w(TAG, "request", e); }
    }
    private static String header(String text, String name) {
        for (String line : text.split("\r?\n")) { int i = line.indexOf(':'); if (i > 0 && line.substring(0, i).trim().equalsIgnoreCase(name)) return line.substring(i + 1).trim(); }
        return null;
    }
    private static void respond(Socket socket, int code, String contentType, String content) throws IOException {
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\nContent-Type: " + contentType + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\nEXT:\r\n\r\n";
        OutputStream out = socket.getOutputStream(); out.write(head.getBytes(StandardCharsets.UTF_8)); out.write(body); out.flush();
    }
    private String device() {
        return "<?xml version=\"1.0\"?><root xmlns=\"urn:schemas-upnp-org:device-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><device><deviceType>" + DEVICE + "</deviceType><friendlyName>" + escape(settings.deviceName()) + "</friendlyName><manufacturer>影世界</manufacturer><modelName>影世界视频接收端</modelName><UDN>" + UUID + "</UDN><serviceList>" + service("AVTransport", AV) + service("RenderingControl", RC) + service("ConnectionManager", CM) + "</serviceList></device></root>";
    }
    private static String service(String id, String type) { return "<service><serviceType>" + type + "</serviceType><serviceId>urn:upnp-org:serviceId:" + id + "</serviceId><SCPDURL>/" + id + ".xml</SCPDURL><controlURL>/control/" + id + "</controlURL><eventSubURL>/event/" + id + "</eventSubURL></service>"; }
    private static String scpd(String path) {
        String[] actions = path.contains("AVTransport") ? new String[]{"SetAVTransportURI", "SetNextAVTransportURI", "Play", "Pause", "Stop", "Seek", "Next", "Previous", "GetTransportInfo", "GetPositionInfo", "GetMediaInfo", "GetTransportSettings", "GetCurrentTransportActions"} : path.contains("RenderingControl") ? new String[]{"GetVolume", "SetVolume", "GetMute", "SetMute"} : new String[]{"GetProtocolInfo", "GetCurrentConnectionIDs", "GetCurrentConnectionInfo"};
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\"?><scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>");
        LinkedHashMap<String, String> states = new LinkedHashMap<>();
        for (String a : actions) {
            xml.append("<action><name>").append(a).append("</name><argumentList>");
            if (path.contains("AVTransport")) {
                addArg(xml, states, "InstanceID", "in", "A_ARG_TYPE_InstanceID", "ui4");
                switch (a) {
                    case "SetAVTransportURI": addArg(xml, states, "CurrentURI", "in", "AVTransportURI", "string"); addArg(xml, states, "CurrentURIMetaData", "in", "AVTransportURIMetaData", "string"); break;
                    case "SetNextAVTransportURI": addArg(xml, states, "NextURI", "in", "NextAVTransportURI", "string"); addArg(xml, states, "NextURIMetaData", "in", "NextAVTransportURIMetaData", "string"); break;
                    case "Play": addArg(xml, states, "Speed", "in", "TransportPlaySpeed", "string"); break;
                    case "Seek": addArg(xml, states, "Unit", "in", "A_ARG_TYPE_SeekMode", "string"); addArg(xml, states, "Target", "in", "A_ARG_TYPE_SeekTarget", "string"); break;
                    case "GetTransportInfo": addArg(xml, states, "CurrentTransportState", "out", "TransportState", "string"); addArg(xml, states, "CurrentTransportStatus", "out", "TransportStatus", "string"); addArg(xml, states, "CurrentSpeed", "out", "TransportPlaySpeed", "string"); break;
                    case "GetPositionInfo":
                        addArg(xml, states, "Track", "out", "CurrentTrack", "ui4"); addArg(xml, states, "TrackDuration", "out", "CurrentTrackDuration", "string"); addArg(xml, states, "TrackMetaData", "out", "CurrentTrackMetaData", "string"); addArg(xml, states, "TrackURI", "out", "CurrentTrackURI", "string");
                        addArg(xml, states, "RelTime", "out", "RelativeTimePosition", "string"); addArg(xml, states, "AbsTime", "out", "AbsoluteTimePosition", "string"); addArg(xml, states, "RelCount", "out", "RelativeCounterPosition", "i4"); addArg(xml, states, "AbsCount", "out", "AbsoluteCounterPosition", "i4"); break;
                    case "GetMediaInfo":
                        addArg(xml, states, "NrTracks", "out", "NumberOfTracks", "ui4"); addArg(xml, states, "MediaDuration", "out", "CurrentMediaDuration", "string"); addArg(xml, states, "CurrentURI", "out", "AVTransportURI", "string"); addArg(xml, states, "CurrentURIMetaData", "out", "AVTransportURIMetaData", "string");
                        addArg(xml, states, "NextURI", "out", "NextAVTransportURI", "string"); addArg(xml, states, "NextURIMetaData", "out", "NextAVTransportURIMetaData", "string"); addArg(xml, states, "PlayMedium", "out", "PlaybackStorageMedium", "string"); addArg(xml, states, "RecordMedium", "out", "RecordStorageMedium", "string"); addArg(xml, states, "WriteStatus", "out", "RecordMediumWriteStatus", "string"); break;
                    case "GetTransportSettings": addArg(xml, states, "PlayMode", "out", "CurrentPlayMode", "string"); addArg(xml, states, "RecQualityMode", "out", "CurrentRecordQualityMode", "string"); break;
                    case "GetCurrentTransportActions": addArg(xml, states, "Actions", "out", "CurrentTransportActions", "string"); break;
                }
            } else if (path.contains("RenderingControl")) {
                addArg(xml, states, "InstanceID", "in", "A_ARG_TYPE_InstanceID", "ui4"); addArg(xml, states, "Channel", "in", "A_ARG_TYPE_Channel", "string");
                if (a.equals("GetVolume")) addArg(xml, states, "CurrentVolume", "out", "Volume", "ui2");
                if (a.equals("SetVolume")) addArg(xml, states, "DesiredVolume", "in", "Volume", "ui2");
                if (a.equals("GetMute")) addArg(xml, states, "CurrentMute", "out", "Mute", "boolean");
                if (a.equals("SetMute")) addArg(xml, states, "DesiredMute", "in", "Mute", "boolean");
            } else {
                if (a.equals("GetProtocolInfo")) { addArg(xml, states, "Source", "out", "SourceProtocolInfo", "string"); addArg(xml, states, "Sink", "out", "SinkProtocolInfo", "string"); }
                if (a.equals("GetCurrentConnectionIDs")) addArg(xml, states, "ConnectionIDs", "out", "CurrentConnectionIDs", "string");
                if (a.equals("GetCurrentConnectionInfo")) {
                    addArg(xml, states, "ConnectionID", "in", "A_ARG_TYPE_ConnectionID", "i4");
                    for (String n : new String[]{"RcsID", "AVTransportID", "PeerConnectionID"}) addArg(xml, states, n, "out", "A_ARG_TYPE_" + n, "i4");
                    for (String n : new String[]{"ProtocolInfo", "PeerConnectionManager", "Direction", "Status"}) addArg(xml, states, n, "out", "A_ARG_TYPE_" + n, "string");
                }
            }
            xml.append("</argumentList></action>");
        }
        xml.append("</actionList><serviceStateTable>");
        for (Map.Entry<String, String> state : states.entrySet()) xml.append("<stateVariable sendEvents=\"no\"><name>").append(state.getKey()).append("</name><dataType>").append(state.getValue()).append("</dataType></stateVariable>");
        return xml.append("</serviceStateTable></scpd>").toString();
    }
    private static void addArg(StringBuilder xml, Map<String, String> states, String name, String direction, String state, String dataType) {
        states.put(state, dataType);
        xml.append("<argument><name>").append(name).append("</name><direction>").append(direction).append("</direction><relatedStateVariable>").append(state).append("</relatedStateVariable></argument>");
    }
    private String soap(String path, String header, String request) {
        String kind = path.endsWith("AVTransport") ? AV : path.endsWith("RenderingControl") ? RC : CM;
        String action = header == null ? "" : header.replace("\"", ""); action = action.substring(action.lastIndexOf('#') + 1).trim();
        if (!action.startsWith("Get")) Log.i(TAG, "SOAP action=" + action);
        String values = "";
        switch (action) {
            case "SetAVTransportURI":
                String incoming = tag(request, "CurrentURI");
                Log.i(TAG, "new stream changed=" + !incoming.equals(url));
                if (!incoming.equals(url)) {
                    activity.incomingStream();
                    // The old queued next item has become current (or is no longer valid).
                    nextUrl = ""; nextMetadata = "";
                    url = incoming; recordUrl(url); activity.setUrl(url);
                }
                metadata = tag(request, "CurrentURIMetaData"); transport = "STOPPED";
                break;
            case "SetNextAVTransportURI": nextUrl = tag(request, "NextURI"); nextMetadata = tag(request, "NextURIMetaData"); break;
            case "Play": transport = "PLAYING"; activity.playVideo(); break;
            case "Pause": transport = "PAUSED_PLAYBACK"; activity.pauseVideo(); break;
            case "Stop": transport = "STOPPED"; activity.stopVideo(); break;
            case "Seek": Log.i(TAG, "seek unit=" + tag(request, "Unit") + " target=" + tag(request, "Target")); activity.seek(parseTime(tag(request, "Target"))); break;
            case "Next": next(); break;
            case "Previous": previous(); break;
            case "GetTransportInfo": values = "<CurrentTransportState>" + transport + "</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus><CurrentSpeed>1</CurrentSpeed>"; break;
            case "GetPositionInfo": values = "<Track>1</Track><TrackDuration>" + time(activity.duration()) + "</TrackDuration><TrackMetaData>" + escape(metadata) + "</TrackMetaData><TrackURI>" + escape(url) + "</TrackURI><RelTime>" + time(activity.position()) + "</RelTime><AbsTime>" + time(activity.position()) + "</AbsTime><RelCount>0</RelCount><AbsCount>0</AbsCount>"; break;
            case "GetMediaInfo": values = "<NrTracks>1</NrTracks><MediaDuration>" + time(activity.duration()) + "</MediaDuration><CurrentURI>" + escape(url) + "</CurrentURI><CurrentURIMetaData>" + escape(metadata) + "</CurrentURIMetaData><NextURI>" + escape(nextUrl) + "</NextURI><NextURIMetaData>" + escape(nextMetadata) + "</NextURIMetaData><PlayMedium>NETWORK</PlayMedium><RecordMedium>NOT_IMPLEMENTED</RecordMedium><WriteStatus>NOT_IMPLEMENTED</WriteStatus>"; break;
            case "GetTransportSettings": values = "<PlayMode>NORMAL</PlayMode><RecQualityMode>NOT_IMPLEMENTED</RecQualityMode>"; break;
            case "GetCurrentTransportActions": values = "<Actions>Play,Pause,Stop,Seek,Next,Previous</Actions>"; break;
            case "GetVolume": values = "<CurrentVolume>" + activity.volume() + "</CurrentVolume>"; break;
            case "SetVolume": try { activity.setVolume(Integer.parseInt(tag(request, "DesiredVolume"))); } catch (Exception ignored) {} break;
            case "GetMute": values = "<CurrentMute>0</CurrentMute>"; break;
            case "SetMute": activity.setVolume("1".equals(tag(request, "DesiredMute")) ? 0 : 50); break;
            case "GetProtocolInfo": values = "<Source></Source><Sink>http-get:*:video/mp4:*,http-get:*:video/x-matroska:*,http-get:*:video/mpeg:*,http-get:*:application/vnd.apple.mpegurl:*,http-get:*:audio/mpeg:*</Sink>"; break;
            case "GetCurrentConnectionIDs": values = "<ConnectionIDs>0</ConnectionIDs>"; break;
            case "GetCurrentConnectionInfo": values = "<RcsID>0</RcsID><AVTransportID>0</AVTransportID><ProtocolInfo></ProtocolInfo><PeerConnectionManager></PeerConnectionManager><PeerConnectionID>-1</PeerConnectionID><Direction>Input</Direction><Status>OK</Status>"; break;
            default: Log.w(TAG, "unsupported action " + action);
        }
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action + "Response xmlns:u=\"" + kind + "\">" + values + "</u:" + action + "Response></s:Body></s:Envelope>";
    }
    private static String tag(String body, String name) {
        try { java.util.regex.Matcher m = java.util.regex.Pattern.compile("<(?:[\\w.-]+:)?" + name + "(?:\\s[^>]*)?>(.*?)</(?:[\\w.-]+:)?" + name + ">", java.util.regex.Pattern.DOTALL | java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body); return m.find() ? unescape(m.group(1)) : ""; } catch (Exception e) { return ""; }
    }
    private static String unescape(String s) { return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&"); }
    private static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    private static int parseTime(String s) { try { String[] p = s.split(":"); return (int)((Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Double.parseDouble(p[2])) * 1000); } catch (Exception e) { return 0; } }
    private static String time(int ms) { int sec = ms / 1000; return String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60); }
    @Override public void close() { running = false; routedTarget = ""; synchronized (networkLock) { for (MulticastSocket socket : sockets) socket.close(); sockets.clear(); interfaces.clear(); joined.clear(); } if (http != null) try { http.close(); } catch (IOException ignored) {} if (lock != null && lock.isHeld()) lock.release(); }
}
