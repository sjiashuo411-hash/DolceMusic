# Dolce Music

[![Build APK](https://github.com/sjiashuo411-hash/DolceMusic/actions/workflows/build.yml/badge.svg)](https://github.com/sjiashuo411-hash/DolceMusic/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**Dolce Music** 是一款 Android 本地音乐播放器。它只读取设备上的音乐,不联网、无需登录。

> Dolce Music is a local music player for Android. It only reads music stored on your device — no internet, no sign-in.

## 功能

- **扫描音乐**:首次使用先扫描才有歌曲,不会自动读取;扫描设置可过滤过短歌曲和过小文件、排除指定文件夹或只扫描指定文件夹(设置 → 通用 → 扫描歌曲可重新扫描)
- **音乐库**:歌曲 / 播放列表 / 专辑 / 艺术家四个标签,按歌名排序,收藏的歌曲自动排在前面
- **播放列表**:新建、重命名、删除播放列表;长按歌曲进入多选,可批量添加到播放列表或删除
- **收藏**:每首歌右侧的星星一键收藏 / 取消收藏
- **搜索**:右上角菜单里按歌名、艺术家、专辑搜索
- **播放恢复**:退出再启动时,底部播放条停在上次没播完的歌曲和进度;底部播放条中间歌名区域左滑上一首、右滑下一首
- **歌词**:设置 → 高级打开歌词开关后,自动读取与歌曲同名的 `.lrc` 文件,没有时读取音乐文件内嵌的歌词(MP3 的 ID3、FLAC/OGG 的 LYRICS 标签、M4A 的 ©lyr),当前行放大高亮并自动滚动
- **音频可视化**:设置 → 高级打开后,播放界面右滑切换到可视化加歌词、左滑返回歌词,右上角可切换泡泡/爆发/波浪/条形/圆线/Hifi 六种样式(样式参考 [gauravk95/audio-visualizer-android](https://github.com/gauravk95/audio-visualizer-android),Apache-2.0;实现为自写,直接分析播放器解码的音频,不需要麦克风权限;记住上次停留的页面,暂停恢复播放立刻跟着动)
- **均衡器**:启用开关、系统预设、各频段手动调节,设置自动保存
- **定时关闭**:15/30/45/60/90 分钟或自定义,到点暂停播放
- **桌面小组件**:2×2 小组件显示当前歌曲封面、歌名和艺术家,可播放/暂停、上一首,标志为蓝色音符图标
- **外观**:主题选择(白色回忆 / 夜黑风高 / 跟随系统 / 红粉青蛾,默认跟随系统;红粉青蛾为粉色主题并使用 Mochi Mono 字体,压缩包内置在应用里,在设置 → 插件里本地解压安装后才出现,不需要联网)、播放界面背景可选、封面背景、始终显示背景图、背景图模糊(按封面颜色模糊压暗,歌词用封面主色突出)、下雪效果
- **多语言**:中文 / English / 한국어 / 日本語 / हिन्दी,可跟随系统语言;首页标题随语言显示(我的音乐 / My Music / 내 음악 / 私の音楽 / मेरा संगीत)
- **捐赠**:设置 → 更多里可通过微信支付 / 支付宝捐赠

## 1.1 更新

- 应用正式更名为 Dolce Music,移除与微软 Groove 相关的元素,包名改为 `com.sjiashuo.dolcemusic`(与旧版共存安装,数据不互通)。
- 首次进入增加两页简单介绍,进入应用后不再弹出。
- 主题默认跟随系统;新增主题选择与红粉青蛾插件主题(压缩包内置,本地解压安装,不需要联网)。
- 扫描音乐与扫描设置:首次不自动扫描,可排除过短歌曲、指定文件夹,或只扫描指定文件夹。
- 新增音频可视化(六种样式,不需要麦克风权限)、背景图模糊、播放栏歌名区域左右滑切歌。
- 长按桌面图标增加快捷方式彩蛋;小米澎湃OS/MIUI 侧载安装时,卸载会先弹出挽留提示。
- 设置 → 更多增加 BUG 反馈:点开邮件并自动附上机型、系统和软件版本,写完问题发送到作者邮箱即可。
- 修复进度条拖动圆点在两端被裁成半圆的问题;裁剪无用语言资源,减小安装包体积。
- 配色按蓝色音符 logo 重新调整(深蓝→青蓝→长春花蓝渐变,方向与 logo 一致的左下到右上);无封面歌曲的默认专辑图全部换成黑胶唱片图,包括通知栏与桌面小组件。
- 修复切了中文界面仍是英文的问题(语言选择自己保存并套到每个界面);播放控制按钮加大;内置背景第三张换成 Dolce 娘,移除 EVEAIC 背景与彩蛋。

## 下载与安装

到 [Releases](https://github.com/sjiashuo411-hash/DolceMusic/releases/latest) 页面下载最新版 APK 安装即可。

首次启动会请求音乐读取权限,授权后点「扫描音乐」扫描一次才有歌曲;Android 13+ 还会请求通知权限,用于后台播放控制。歌词读取同文件夹的 `.lrc` 需要「所有文件访问」权限,打开歌词开关时会引导授权。

系统要求:Android 6.0(API 23)及以上。

## 从源码构建

用 Android Studio(Koala 或更新)打开本目录(或在欢迎页选 Get from VCS 粘贴仓库地址克隆),等待 Gradle 同步后 Run;也可以用 VS Code 打开本目录编辑代码,在终端里用 Gradle Wrapper 构建(需要 JDK 17 和 Android SDK,VS Code 本身没有 Android 模拟器和布局预览)。命令行构建:

```bash
./gradlew assembleDebug
```

也可以把代码推到 GitHub,由 GitHub Actions 自动构建,产物名为 `DolceMusic-debug-apk`。

## 反馈

发现 Bug 可以写信到 sjiashuo411@163.com,也可以在 GitHub 提 Issue。

## 开源许可

本项目源代码以 [MIT License](LICENSE) 开源。

需要注意:Roboto 字体、Mochi Mono 字体(SIL Open Font License 1.1,见 licenses/MochiMono-OFL.txt)、微信支付 / 支付宝标志与收款码等第三方素材归各自权利人所有,不在 MIT 许可范围内,详见 [LICENSE](LICENSE) 末尾的第三方声明。再分发时请自行确认相关素材的使用合规。

## English

Dolce Music is an Android local music player (Kotlin, package `com.sjiashuo.dolcemusic`) .

Features include: scan-first library (songs appear only after you scan, with filters for short songs, small files, excluded folders, or included folders only); Songs / Playlists / Albums / Artists tabs with starred favorites pinned to the front; long-press multi-select to add songs to playlists or delete them; search by title, artist, or album; playback restore after relaunch with swipe-to-skip on the mini player title; lyrics from same-name `.lrc` files or embedded lyrics (ID3 USLT/SYLT, FLAC/OGG LYRICS tag, M4A ©lyr) with highlighted auto-scrolling; audio visualization (swipe right in the player for visualization plus lyrics, swipe left back to lyrics; Blob/Blast/Wave/Bar/CircleLine/Hifi styles, no microphone permission); equalizer with presets; sleep timer; a 2×2 home-screen widget; theme selection (White Memories / Dark Night / Follow system / Pink Moth, follow system by default), custom player backgrounds, always-background and blurred-background (cover-color blur with accent-colored lyrics) options, and a snow effect; five languages (Chinese, English, Korean, Japanese, Hindi) following the system language by default; and in-app donation (WeChat Pay / Alipay).

Build with Android Studio or `./gradlew assembleDebug`, or download the APK from the latest [Release](https://github.com/sjiashuo411-hash/DolceMusic/releases/latest). Requires Android 6.0 (API 23) or later.

Licensed under the [MIT License](LICENSE). Third-party assets (Roboto, Mochi Mono, payment logos/QR codes, libraries) remain under their owners' rights; see the third-party notices in [LICENSE](LICENSE).
