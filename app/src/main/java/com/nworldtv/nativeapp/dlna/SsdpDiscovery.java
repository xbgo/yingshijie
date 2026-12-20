package com.nworldtv.nativeapp.dlna;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.wifi.WifiManager;
import android.util.Log;

import com.nworldtv.nativeapp.AppLog;
import com.nworldtv.nativeapp.SettingsStore;

import java.io.Closeable;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

final class SsdpDiscovery implements Closeable {
    private static final Pattern HOTSPOT_PHONE_PATTERN = Pattern.compile("192\\.168\\.15\\.(?:[2-9]|1[0-4])");
    private static final long ANNOUNCE_INTERVAL_SECONDS = 15L;
    private static final long SCAN_INTERVAL_SECONDS = 10L;
    private static final long ROUTED_INTERVAL_SECONDS = 15L;

    private static final class JoinedInterface {
        final String key;
        final NetworkInterface nic;
        final MulticastSocket socket;

        JoinedInterface(String key, NetworkInterface nic, MulticastSocket socket) {
            this.key = key;
            this.nic = nic;
            this.socket = socket;
        }
    }

    private final Context appContext;
    private final SettingsStore settings;
    private final DlnaControlListener listener;

    private final Object networkLock = new Object();
    private final Map<String, JoinedInterface> joinedInterfaces = new HashMap<>();

    private final Object routedLock = new Object();
    private String routedTarget = "";
    private String routedHost = "";
    private ScheduledFuture<?> routedFuture;
    private volatile String routedResult = "未启动";
    private volatile String lastPhone = "";

    private WifiManager.MulticastLock multicastLock;
    private ScheduledExecutorService scheduler;
    private ExecutorService receiverPool;
    private volatile boolean running;

    private final AtomicInteger searches = new AtomicInteger();
    private final AtomicInteger replies = new AtomicInteger();
    private final AtomicInteger announcements = new AtomicInteger();
    private final AtomicInteger routedNotifies = new AtomicInteger();

    private volatile String lastSearch = "无";
    private volatile String lastError = "无";
    private volatile String interfaceList = "";
    private volatile String networkList = "";
    private volatile String missingWarning = "";

    SsdpDiscovery(Context context, SettingsStore settings, DlnaControlListener listener) {
        this.appContext = context.getApplicationContext();
        this.settings = settings;
        this.listener = listener;
    }

    static boolean isHotspotPhoneIp(String ip) {
        return ip != null && HOTSPOT_PHONE_PATTERN.matcher(ip).matches();
    }

    void start() {
        running = true;
        acquireMulticastLock();
        scheduler = Executors.newScheduledThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "dlna-ssdp-sched");
            thread.setDaemon(true);
            return thread;
        });
        receiverPool = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "dlna-ssdp-rx");
            thread.setDaemon(true);
            return thread;
        });

        scanInterfacesSafe();
        startSavedPhone();

        scheduler.scheduleWithFixedDelay(this::announce, 0L, ANNOUNCE_INTERVAL_SECONDS, TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::scanInterfacesSafe,
                SCAN_INTERVAL_SECONDS, SCAN_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    void restart() {
        if (!running) {
            return;
        }
        stopRoutedDiscovery("已停止");
        startSavedPhone();
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.execute(this::announce);
        }
    }

    void onPhoneDiscovered(String remoteIp) {
        if (!isHotspotPhoneIp(remoteIp) || remoteIp.equals(lastPhone)) {
            return;
        }
        lastPhone = remoteIp;
        listener.onPhoneDiscovered(remoteIp);
        if (settings.phone().isEmpty()) {
            startSavedPhone();
        }
    }

    private void acquireMulticastLock() {
        try {
            WifiManager wifi = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
            if (wifi == null) {
                lastError = "WifiManager 不可用，跳过组播锁";
                Log.w(AppLog.TAG, lastError);
                return;
            }
            WifiManager.MulticastLock lock = wifi.createMulticastLock("car-dlna-ssdp");
            lock.setReferenceCounted(false);
            lock.acquire();
            multicastLock = lock;
        } catch (Exception e) {
            lastError = "组播锁失败: " + e;
            Log.w(AppLog.TAG, lastError, e);
        }
    }

    private void releaseMulticastLock() {
        WifiManager.MulticastLock lock = multicastLock;
        multicastLock = null;
        if (lock != null && lock.isHeld()) {
            try {
                lock.release();
            } catch (Exception e) {
                Log.w(AppLog.TAG, "releaseMulticastLock", e);
            }
        }
    }

    private void startSavedPhone() {
        String phone = settings.phone();
        if (phone.isEmpty()) {
            phone = lastPhone;
        }
        if (!phone.isEmpty()) {
            startRoutedToPhone(phone);
        } else {
            startAutoRoutedIfAvailable();
        }
    }

    private void startRoutedToPhone(String phone) {
        try {
            InetAddress target = InetAddress.getByName(phone);
            if (!(target instanceof Inet4Address) || !isHotspotPhoneIp(phone)) {
                listener.onStatusMessage("仅允许当前车机热点的 192.168.15.2–14 手机 IP，请输入 iPhone Wi-Fi 设置中的地址");
                return;
            }
            String host = findRoutedEthernetHost();
            if (host.isEmpty()) {
                listener.onStatusMessage("当前未找到原 CarPlay 路由逻辑使用的 eth*=198.18.x.x 地址");
                return;
            }
            synchronized (routedLock) {
                if (phone.equals(routedTarget) && routedFuture != null && !routedFuture.isCancelled()) {
                    return;
                }
                cancelRoutedTaskLocked();
                routedHost = host;
                routedTarget = phone;
                lastPhone = phone;
                routedResult = "准备从 " + host + " 向 " + phone + ":1900 发送 SSDP NOTIFY（实验性，发送成功不代表手机收到）";
                scheduleRoutedTaskLocked();
            }
        } catch (Exception e) {
            listener.onStatusMessage("IP 无效: " + e);
        }
    }

    private void startAutoRoutedIfAvailable() {
        try {
            String host = findRoutedEthernetHost();
            if (host.isEmpty()) {
                return;
            }
            synchronized (routedLock) {
                if (!routedTarget.isEmpty() && routedFuture != null && !routedFuture.isCancelled()) {
                    return;
                }
                cancelRoutedTaskLocked();
                routedHost = host;
                routedTarget = "auto";
                routedResult = "自动尝试热点客户端发现";
                scheduleRoutedTaskLocked();
            }
        } catch (Exception e) {
            Log.w(AppLog.TAG, "auto hotspot", e);
        }
    }

    private void stopRoutedDiscovery(String reason) {
        synchronized (routedLock) {
            routedTarget = "";
            routedResult = reason;
            cancelRoutedTaskLocked();
        }
    }

    private void scheduleRoutedTaskLocked() {
        if (!running || scheduler == null || scheduler.isShutdown()) {
            return;
        }
        routedFuture = scheduler.scheduleWithFixedDelay(
                this::sendRoutedTick, 0L, ROUTED_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void cancelRoutedTaskLocked() {
        if (routedFuture != null) {
            routedFuture.cancel(true);
            routedFuture = null;
        }
    }

    private void sendRoutedTick() {
        String phone;
        String host;
        synchronized (routedLock) {
            if (!running || routedTarget.isEmpty() || routedHost.isEmpty()) {
                return;
            }
            phone = routedTarget;
            host = routedHost;
        }
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(InetAddress.getByName(host), 0))) {
            int first = "auto".equals(phone) ? 2 : Integer.parseInt(phone.substring(phone.lastIndexOf('.') + 1));
            int last = "auto".equals(phone) ? 14 : first;
            for (int octet = first; octet <= last && running; octet++) {
                synchronized (routedLock) {
                    if (!phone.equals(routedTarget)) {
                        return;
                    }
                }
                InetAddress destination = InetAddress.getByName("192.168.15." + octet);
                for (String type : UpnpProtocol.TYPES) {
                    if (!running) {
                        return;
                    }
                    String msg = UpnpProtocol.buildSsdpNotify(host, UpnpProtocol.HTTP_PORT, type);
                    byte[] payload = msg.getBytes(StandardCharsets.UTF_8);
                    socket.send(new DatagramPacket(payload, payload.length, destination, UpnpProtocol.SSDP_PORT));
                    routedNotifies.incrementAndGet();
                }
            }
            routedResult = "auto".equals(phone) ? "自动尝试热点客户端发现" : "已向 " + phone + ":1900 定向通告";
        } catch (Exception e) {
            routedResult = "路由实验发送失败: " + e;
            Log.w(AppLog.TAG, routedResult, e);
        }
    }

    private String findRoutedEthernetHost() throws SocketException {
        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        while (all != null && all.hasMoreElements()) {
            NetworkInterface nic = all.nextElement();
            if (!nic.isUp() || !nic.getName().startsWith("eth")) {
                continue;
            }
            for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                InetAddress ip = address.getAddress();
                if (ip instanceof Inet4Address && ip.getHostAddress().startsWith("198.18.")) {
                    return ip.getHostAddress();
                }
            }
        }
        return "";
    }

    private void scanInterfacesSafe() {
        if (!running) {
            return;
        }
        try {
            scanInterfaces();
        } catch (Exception e) {
            lastError = "重新扫描: " + e;
            Log.w(AppLog.TAG, lastError, e);
        }
    }

    private void scanInterfaces() throws Exception {
        synchronized (networkLock) {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            StringBuilder listing = new StringBuilder();
            Set<String> activeKeys = new HashSet<>();
            boolean hasHotspot = false;
            InetAddress groupAddress = InetAddress.getByName(UpnpProtocol.SSDP_GROUP);

            while (all != null && all.hasMoreElements()) {
                NetworkInterface nic = all.nextElement();
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                StringBuilder addresses = new StringBuilder();
                for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                    if (address.getAddress() instanceof Inet4Address && !address.getAddress().isLoopbackAddress()) {
                        String ip = address.getAddress().getHostAddress();
                        if (addresses.length() > 0) {
                            addresses.append(',');
                        }
                        addresses.append(ip);
                        if (ip.startsWith("192.168.15.")) {
                            hasHotspot = true;
                        }
                    }
                }
                if (addresses.length() == 0) {
                    continue;
                }
                listing.append(nic.getName()).append('=').append(addresses).append(' ');
                if (!nic.supportsMulticast()) {
                    lastError = nic.getName() + " 不支持组播";
                    continue;
                }
                String key = nic.getName() + "=" + addresses;
                activeKeys.add(key);
                if (joinedInterfaces.containsKey(key)) {
                    continue;
                }
                joinInterfaceLocked(key, nic, groupAddress);
            }

            List<String> staleKeys = new ArrayList<>();
            for (String key : joinedInterfaces.keySet()) {
                if (!activeKeys.contains(key)) {
                    staleKeys.add(key);
                }
            }
            for (String key : staleKeys) {
                JoinedInterface removed = joinedInterfaces.remove(key);
                if (removed != null) {
                    removed.socket.close();
                }
            }

            interfaceList = listing.toString();
            missingWarning = !hasHotspot && listing.indexOf("198.18.") >= 0
                    ? "未发现热点网段接口（手机网关如为 192.168.15.1，本应用目前不能直接监听它；198.18.x.x 不等于热点地址）。"
                    : "";
            networkList = buildNetworkSummary();
        }
    }

    private void joinInterfaceLocked(String key, NetworkInterface nic, InetAddress groupAddress) {
        MulticastSocket socket = null;
        try {
            socket = new MulticastSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(UpnpProtocol.SSDP_PORT));
            socket.setNetworkInterface(nic);
            socket.setTimeToLive(2);
            socket.joinGroup(new InetSocketAddress(groupAddress, UpnpProtocol.SSDP_PORT), nic);
            JoinedInterface entry = new JoinedInterface(key, nic, socket);
            joinedInterfaces.put(key, entry);
            if (receiverPool != null && !receiverPool.isShutdown()) {
                receiverPool.execute(() -> receiveLoop(entry));
            }
        } catch (Exception e) {
            if (socket != null) {
                socket.close();
            }
            lastError = "SSDP " + nic.getName() + ": " + e;
            Log.w(AppLog.TAG, lastError, e);
        }
    }

    private void receiveLoop(JoinedInterface entry) {
        byte[] buffer = new byte[4096];
        while (running && !entry.socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                entry.socket.receive(packet);
                String text = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
                if (!text.toUpperCase(Locale.US).startsWith("M-SEARCH")) {
                    continue;
                }
                String st = UpnpProtocol.parseHttpHeader(text, "ST");
                if (st == null) {
                    continue;
                }
                searches.incrementAndGet();
                lastSearch = entry.nic.getName() + " " + packet.getSocketAddress() + " ST=" + st;
                Log.i(AppLog.TAG, "M-SEARCH " + lastSearch);
                String host = localIpv4Host(entry.nic);
                for (String type : UpnpProtocol.TYPES) {
                    if (!st.equalsIgnoreCase("ssdp:all") && !st.equalsIgnoreCase(type)) {
                        continue;
                    }
                    String response = UpnpProtocol.buildSsdpSearchResponse(host, UpnpProtocol.HTTP_PORT, type);
                    byte[] data = response.getBytes(StandardCharsets.UTF_8);
                    // Reply from this interface's real address, not the cellular/default-route interface.
                    try (DatagramSocket replySocket = new DatagramSocket(
                            new InetSocketAddress(InetAddress.getByName(host), 0))) {
                        replySocket.send(new DatagramPacket(data, data.length, packet.getSocketAddress()));
                        replies.incrementAndGet();
                    }
                }
            } catch (Exception e) {
                if (running && !entry.socket.isClosed()) {
                    lastError = "接收/回包 " + entry.nic.getName() + ": " + e;
                    Log.w(AppLog.TAG, lastError, e);
                }
            }
        }
    }

    private void announce() {
        if (!running) {
            return;
        }
        InetAddress groupAddress;
        try {
            groupAddress = InetAddress.getByName(UpnpProtocol.SSDP_GROUP);
        } catch (Exception e) {
            lastError = "广播: " + e;
            Log.w(AppLog.TAG, lastError, e);
            return;
        }
        List<JoinedInterface> snapshot;
        synchronized (networkLock) {
            snapshot = new ArrayList<>(joinedInterfaces.values());
        }
        for (JoinedInterface entry : snapshot) {
            if (!running || entry.socket.isClosed()) {
                continue;
            }
            try {
                String host = localIpv4Host(entry.nic);
                for (String type : UpnpProtocol.TYPES) {
                    String msg = UpnpProtocol.buildSsdpNotify(host, UpnpProtocol.HTTP_PORT, type);
                    byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                    entry.socket.send(new DatagramPacket(data, data.length, groupAddress, UpnpProtocol.SSDP_PORT));
                    announcements.incrementAndGet();
                }
            } catch (Exception e) {
                lastError = "广播: " + e;
                Log.w(AppLog.TAG, lastError, e);
            }
        }
    }

    private String buildNetworkSummary() {
        StringBuilder result = new StringBuilder();
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                for (Network network : cm.getAllNetworks()) {
                    LinkProperties props = cm.getLinkProperties(network);
                    if (props != null) {
                        result.append(props.getInterfaceName())
                                .append(' ').append(props.getLinkAddresses())
                                .append(" routes=").append(props.getRoutes())
                                .append("; ");
                    }
                }
            }
        } catch (Exception e) {
            result.append("不可读取: ").append(e);
        }
        return result.toString();
    }

    private static String localIpv4Host(NetworkInterface nic) throws SocketException {
        for (InterfaceAddress address : nic.getInterfaceAddresses()) {
            if (address.getAddress() instanceof Inet4Address && !address.getAddress().isLoopbackAddress()) {
                return address.getAddress().getHostAddress();
            }
        }
        return "127.0.0.1";
    }

    String buildDiagnosticSummary() {
        int ssdpCount;
        synchronized (networkLock) {
            ssdpCount = joinedInterfaces.size();
        }
        return "网络：" + interfaceList + " | SSDP " + ssdpCount + "\n"
                + missingWarning + "\n"
                + "路由实验：" + routedResult + " | 定向通告 " + routedNotifies.get() + " 次\n"
                + "发现诊断：收到搜索 " + searches.get() + " 次 | 回包 " + replies.get()
                + " 次 | 广播 " + announcements.get() + " 次";
    }

    String networkList() {
        return networkList;
    }

    String lastSearch() {
        return lastSearch;
    }

    String lastError() {
        return lastError;
    }

    @Override
    public void close() {
        running = false;
        stopRoutedDiscovery("已停止");
        synchronized (networkLock) {
            for (JoinedInterface entry : joinedInterfaces.values()) {
                entry.socket.close();
            }
            joinedInterfaces.clear();
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        if (receiverPool != null) {
            receiverPool.shutdownNow();
            receiverPool = null;
        }
        releaseMulticastLock();
    }
}
