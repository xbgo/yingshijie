package com.nworldtv.nativeapp.dlna;

import android.content.Context;
import android.util.Log;

import com.nworldtv.nativeapp.AppLog;
import com.nworldtv.nativeapp.SettingsStore;

import java.io.Closeable;
import java.net.BindException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small, dependency-free UPnP AV MediaRenderer (not screen mirroring). */
public final class DlnaServer implements Closeable {
    private final DlnaControlListener listener;
    private final PlaybackQueue queue = new PlaybackQueue();
    private final SsdpDiscovery discovery;
    private final DlnaHttpServer httpServer;
    private final ExecutorService lifecycleExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "dlna-init");
        thread.setDaemon(true);
        return thread;
    });

    private volatile boolean running;
    private volatile String lastStartError = "无";

    public DlnaServer(Context context, SettingsStore settings, DlnaControlListener listener) {
        this.listener = listener;
        this.discovery = new SsdpDiscovery(context, settings, listener);
        this.httpServer = new DlnaHttpServer(
                settings,
                queue,
                listener,
                this::buildDiagnostic,
                discovery::onPhoneDiscovered
        );
    }

    public void start() {
        running = true;
        lifecycleExecutor.execute(() -> {
            if (!running) {
                return;
            }
            try {
                httpServer.start();
                discovery.start();
            } catch (Exception e) {
                lastStartError = "启动失败: " + e;
                Log.e(AppLog.TAG, "start", e);
                listener.onStatusMessage(e instanceof BindException
                        ? "服务端口已被占用，请关闭或卸载旧版投屏 Demo 后重试"
                        : "投屏服务启动失败，请重启应用");
                close();
            }
        });
    }

    public void restartDiscovery() {
        if (!running) {
            return;
        }
        lifecycleExecutor.execute(discovery::restart);
    }

    public void closeCurrentStream() {
        queue.clearCurrentStream();
        listener.onClearVideo();
    }

    public void localPause() {
        queue.setTransportState("PAUSED_PLAYBACK");
        listener.onPauseRequest();
    }

    public void localPlay() {
        if (queue.currentUrl().isEmpty()) {
            listener.onStatusMessage("没有可重播的视频，请从手机投送");
            return;
        }
        queue.setTransportState("PLAYING");
        listener.onPlayRequest();
    }

    public void localStop() {
        queue.setTransportState("STOPPED");
        listener.onStopRequest();
    }

    public void previous() {
        String target = queue.movePrevious();
        if (target == null) {
            listener.onStatusMessage("没有上一集地址：手机应用未向 DLNA 提供剧集列表");
            return;
        }
        listener.onSwitchVideo(target);
    }

    public void next() {
        if (advanceToNext()) {
            return;
        }
        listener.onStatusMessage("没有下一集地址：请先在手机切集，或由手机应用提供 DLNA 下一集地址");
    }

    public boolean advanceToNext() {
        String target = queue.advanceToNext();
        if (target == null) {
            return false;
        }
        listener.onSwitchVideo(target);
        return true;
    }

    private String buildDiagnostic() {
        String error = "无".equals(lastStartError) ? discovery.lastError() : lastStartError;
        return discovery.buildDiagnosticSummary()
                + " | HTTP " + httpServer.requestCount() + " 次\n"
                + "最后搜索：" + discovery.lastSearch() + "\n"
                + "最后 HTTP：" + httpServer.lastHttp() + "\n"
                + "播放进度：" + listener.getProgressDiagnostic() + "\n"
                + "最近错误：" + error + "\n"
                + "Android Network/路由：" + discovery.networkList() + "\n";
    }

    @Override
    public void close() {
        running = false;
        discovery.close();
        httpServer.close();
        lifecycleExecutor.shutdownNow();
    }
}
