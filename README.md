# 米云相册 MiCloudGallery

非官方小米云相册第三方 Android 客户端，使用 Kotlin + Jetpack Compose 构建。通过小米账号扫码登录，浏览、下载、上传与管理云端相册照片和视频。

- 官网 / 下载页：<https://micloud.727286.xyz>
- GitHub：<https://github.com/CN0721/MiCloudGallery>
- 许可证：GPL-3.0

## 功能

- 扫码登录、`passToken` 自动续期，支持在浏览器中完成扫码登录
- 云相册列表、照片/视频总览、相册详情、排序筛选、按日期分组或连续平铺
- 照片/视频原图下载并保存到系统相册、系统分享、删除进云回收站
- 批量删除照片、移动/复制照片，删除空相册，相册内联改名
- 上传照片/视频（4 MiB 分块上传与进度显示）
- 查看页：双指缩放、双击放大、一镜到底进入过渡，视频播放/暂停、静音、2 倍速长按、拖动预览、90° 旋转、详情面板
- 实况照片（Motion Photo）长按播放、深色模式与多种相册外观、后台批量下载（断点续传/重试/校验）
- 回收站、NAS（WebDAV/SMB2）、OpenList 同步、系统文件来源 DocumentsProvider、分享到米云相册
- 桌面卡片毛玻璃效果（Android 12+ 实时模糊）、照片页快速滑动日期胶囊
- 应用内检查更新：GitHub 与官网双更新源并行测速，自动选择更快线路并下载安装；更新日志支持远程获取

## 下载

- 官网：<https://micloud.727286.xyz>
- GitHub Releases：<https://github.com/CN0721/MiCloudGallery/releases>

## 构建

环境要求：JDK 17、Android SDK（compileSdk 36、minSdk 29）、Gradle 8.13（或使用兼容的 Android Studio 打开）。

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME=/root/android/sdk
gradle :app:assembleDebug --offline
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 应用内更新

更新清单文件 `update/latest.json` 同时发布在 GitHub 仓库和官网：

- GitHub：`https://raw.githubusercontent.com/CN0721/MiCloudGallery/main/update/latest.json`
- 官网：`https://micloud.727286.xyz/update/latest.json`

检查更新时并行请求两个源，按响应耗时选择更快的可用源；清单中的 `githubApk` / `siteApk` 分别指向 GitHub Release 附件与官网 APK 下载地址（官网 APK 由 Cloudflare Pages 的 `_worker.js` 将分片拼接为完整文件下发）。下载完成后校验 SHA-256，并调起系统安装器。

## 项目结构

```
app/src/main/java/com/micloud/gallery/
  data/            小米接口、HTTP、凭据、媒体保存、更新器（Updater.kt）
  ui/              Compose 界面（首页、查看器、设置/关于、滤镜、毛玻璃组件等）
  vm/              GalleryViewModel 状态与业务逻辑
web/               官网静态页与 Pages Worker 源文件
update/latest.json 更新清单
update/changelog.json 远程更新日志（可在不重新打包的情况下更新）
```

## 免责声明

本项目为非官方第三方工具，与小米公司无关，未获小米官方授权或认可。接口来自社区逆向研究，可能随时变更、失效或触发风控，使用风险自负。本项目不收集、不上传用户凭据与数据：登录凭据与缓存仅保存在本机应用私有目录。

## 开源致谢

- [Guyuepp/xiaomi-drive-go](https://github.com/Guyuepp/xiaomi-drive-go)（MIT，接口协议参考）
- [Coooolfan/XiaomiAlbumSyncer](https://github.com/Coooolfan/XiaomiAlbumSyncer)（GPL-3.0，云相册接口参考）
- Jetpack Compose / Kotlin / kotlinx.coroutines / ZXing / Lucide / Simple Icons

## 许可

本项目以 GNU General Public License v3.0 开源，详见 [LICENSE](LICENSE)。
