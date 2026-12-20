# 影世界

安卓车机上的 DLNA 视频投屏接收端。手机连上车机热点，在视频应用里点「投屏」，车机就会直接播放。

当前版本：v1.3.1（体验版） · Android 9 及以上 · 原作者：`wu~`

> 投的是视频地址，不是手机画面。车机自己联网拉取视频，手机锁屏或切到别的应用不影响播放。
> 目前不支持屏幕镜像和 AirPlay。

## 功能

- **投屏播放**：支持播放、暂停、停止、拖动进度和调节音量，手机与车机都能控制
- **全屏与悬浮窗**：悬浮窗可拖动、缩放，离开应用后可继续在后台播放
- **倍速**：1×、1.25×、1.5×、2×，能否生效取决于车机解码器和视频源
- **上一集 / 下一集**：在手机已经投送过或提前告知的地址之间切换
- **热点二维码**：在设置里填好热点名称和密码，手机扫码即可连接
- **自定义设备名**：默认「领克OSN车机」，可在设置中修改
- **媒体按键**：接入系统 MediaSession，可响应系统的播放控制
- **双主题切换**：设置中支持「默认彩色 / 暗晶玻璃」实时切换并持久化保存

## 使用方法

1. 车机打开热点，手机连上这个热点。
2. 车机打开「影世界」，保持应用运行。
3. 在手机视频应用里点投屏，选择「领克OSN车机」或你设置的名字。
4. 播放时轻触画面可以呼出控制栏。

首次使用悬浮窗，需要在系统设置里允许「显示在其他应用上层」。

### 搜不到设备

1. 用手机浏览器打开 `http://<车机IP>:49152/`。能看到提示页，说明手机到车机的网络是通的。
2. 打开 `http://<车机IP>:49152/diag` 查看诊断。如果「收到搜索」一直是 0，说明手机的搜索请求没有到达应用。
3. 部分车机的热点接口对普通应用不可见。可以在设置里填入手机当前的 Wi-Fi IP，让车机直接向手机发通告。此功能目前只适配 `192.168.15.2–14` 网段、且车机存在 `eth*=198.18.x.x` 地址的环境，不保证所有手机应用都能识别。
4. 提示「服务端口已被占用」时，请关闭或卸载旧的测试版 `com.example.cardlna`。

## 自行编译

需要 JDK 17、Android SDK 35 和 Gradle 8.14.3（仓库没有附带 Gradle Wrapper）。

```bash
git clone https://github.com/xbgo/yingshijie.git
cd yingshijie
gradle :app:assembleDebug
```

安装包生成在 `app/build/outputs/apk/debug/app-debug.apk`。

查看日志：

```bash
adb logcat -s "CarDlna:*"
```

## 代码结构

源码位于 `app/src/main/java/com/nworldtv/nativeapp/`，包名为 `com.nworldtv.nativeapp`。

| 模块 | 作用 |
| --- | --- |
| `MainActivity.java` | 首页、全屏播放、MediaSession，以及全屏与悬浮窗的切换协调 |
| `PlaybackService.java` | 后台播放服务、悬浮窗渲染与手势控制 |
| `AudioFocusHelper.java` / `PlaybackSpeeds.java` / `SettingsStore.java` | 音频焦点、倍速控制与本地设置 |
| `dlna/` | `DlnaServer` 门面、`SsdpDiscovery`、`DlnaHttpServer`、`UpnpProtocol`、`PlaybackQueue` 与回调契约 |
| `ui/` | 双主题枚举（`AppThemeMode`）、无边框炫彩绘制（`ColorfulDrawables`）、暗晶玻璃绘制（`CrystalBackdropView`、`CrystalGlassDrawable`、`CrystalIcons`）、公共样式（`UiStyle`）、双栏首页（`HomeScreenView`）、双栏设置弹窗（`SettingsDialogHelper`）与二维码生成（`WifiQrGenerator`） |

除生成二维码用的 [ZXing](https://github.com/zxing/zxing) 外，没有其他第三方依赖。

## 已知限制

- 不支持有版权保护（DRM）的视频，也不支持只认 Chromecast 或专用电视端的应用。
- 视频地址可能过期或限制重复访问，切换悬浮窗、返回全屏时可能需要重新加载。
- 单次投屏通常不包含剧集目录，手机没有提供下一集地址时无法切集。
- 在车机上暂停或停止后，手机端的显示可能不会同步。
- 不同车机的热点、网络隔离和解码能力差别较大，请以实车表现为准。

## 安全提示

- 控制接口和 `/diag` 诊断页没有身份验证，同一网络内的设备都可以访问。请只在自己信任的热点中使用。
- 热点密码以明文保存在应用私有目录，并会显示在首页上。
- 请勿在驾驶过程中观看视频或操作本应用。

## 更多资料

版本更新记录、实车网络测试过程和实现细节见[开发笔记](docs/开发笔记.md)。
