# ColorKit

面向 ColorOS 17 的 LSPosed 模块，将控制中心圆角、侧滑悬停、大文件夹修复、保存长文件名和搜狗快贴集中在一个设置入口。

[下载预发布版](https://github.com/HHXXYY123/ColorKit/releases) · [构建与验证](#构建与验证) · [第三方组件说明](legal/kwikpaste/THIRD_PARTY_NOTICES.md)

> **从旧版切换前请先阅读。** 新包 `com.colorkit.module` 与旧包 `com.roundui.module` 是不同应用，即使都显示为 ColorKit，也不能覆盖升级。新包不自动接管旧配置、Root 授权、作用域或快贴身份。不要让两份模块同时在同一宿主运行。

## 如何使用

1. 安装 ARM64 APK。按包名区分新旧版，先保留旧版和配置以便回退。
2. 在 LSPosed 中停用功能重叠的旧模块，再启用 `com.colorkit.module`，按需勾选下表中的宿主。
3. 在 ColorKit 中确认连接，打开需要的功能。快贴需重新和电脑配对，图片同步单独开启。
4. 保存正在进行的工作后，重启受影响的宿主。仅切换设置页外观不需要重启。回退时先停用新包，再启用旧包并重载对应宿主。

## 功能与适配范围

需要支持现代 libxposed API 102 的框架。APK 最低安装要求为 Android 13，**不代表各项功能兼容所有 Android 13 及以上设备**。适配重点是 Android 17、ColorOS 17 和一加 15，厂商更新可能改变内部接口。

| 功能 | LSPosed 作用域 | 限制 |
| --- | --- | --- |
| 控制中心圆角 | 系统界面 `com.android.systemui` | 统一或分类设置，支持跟随媒体与通知圆角。应用并重启系统界面会请求 Root，状态栏会短暂消失。 |
| 侧滑悬停 | 系统界面、智能侧边栏 `com.coloros.smartsidebar` | 先在系统中开启智能侧边栏，避免同时启用同类手势模块。 |
| 桌面、速览上的侧滑悬停 | `com.android.launcher`、`com.coloros.assistantscreen` | 另有独立开关，依赖侧滑悬停。 |
| 大文件夹翻页与动画 | `com.android.launcher` | Android 17、PLK110、系统桌面 17.6.3（170060003）。 |
| 保存时保留完整文件名 | `com.coloros.filemanager` | Android 17，文件管理 17.14.2（17014002）或 17.17.0（17017000）。仅处理保存框，不修改存储字节限制和文件合法性检查。 |
| 搜狗快贴 | `com.sohu.inputmethod.sogou` | 以搜狗输入法 20.23.3 为适配目标。支持文字与单张 PNG/JPEG，原生预览和粘贴体验取决于目标应用。 |

外观可选 COUI、澎湃 OS 4（Miuix Glass）、Miuix、MD3E。使用各组件库的主题和控件，跟随系统明暗；选项按风格保存在本机。社区组件并非手机厂商官方系统主题。

## 隐私与权限

- 大文件夹修复、长文件名、快贴同步默认关闭。只授权你需要的宿主。模块运行在被勾选的应用进程中，请自行评估风险。
- 快贴使用 [wx-ime-sdk](https://github.com/mkdir700/wx-ime-sdk) 和微信输入法同步服务，**不是纯局域网传输**。配对后开启同步会传输剪贴板内容，开启图片同步还会传输支持的图片。请勿用敏感信息测试；不需要时关闭同步并取消相应作用域。
- 本项目不随源码或安装包分发用户配置、配对数据和私钥。反馈时请隐去配对码、剪贴板内容、身份文件及个人路径。

## 构建与验证

本仓库只提交原生库源码，不包含编译生成的 `.so`、安装包或签名材料。参考工具链：Windows x64、Git Bash、JDK 21、Android SDK 37.2、Build Tools 37.0.0、NDK 27.1.12297006、Rust 1.95.0（MSVC）、Visual Studio C++ 工具、Protobuf 编译器和 OpenSSL 3.5.5。Gradle、插件和 Rust 依赖版本见构建文件及锁文件。

1. 将 `ANDROID_HOME` 指向包含 `platforms/android-37.2/android.jar` 的 SDK，配置 `JAVA_HOME`。若 NDK 单独安装，设置 `WETYPE_NDK` 指向其 `toolchains/llvm/prebuilt/windows-x86_64/bin`。
2. 设置 `WETYPE_TOOLS` 为工具根目录，放入 `protoc.exe`，并分别将 Windows x64 MSVC 和 Android ARM64（API 26）的静态 OpenSSL 安装到其 `ssl-parallel-install/` 和 `ssl-arm-install/` 下，每个目录包含 `include/`、`lib/`。在可用 MSVC 链接工具的环境中执行以下命令。

```bash
rustup target add aarch64-linux-android
cargo fetch --locked --manifest-path worker/Cargo.toml --target aarch64-linux-android --target x86_64-pc-windows-msvc
bash build-worker.sh --release
./gradlew :app:assembleRelease :app:testDebugUnitTest
```

默认 Release 不签名。如需自行签名，构建前通过本地环境设置 `COLORKIT_STORE_FILE`、`COLORKIT_STORE_PASSWORD`，密钥别名 `colorkit`，密钥口令与密钥库相同。不要把凭据写进项目。自签包不能覆盖本仓库发行包。Windows 也可使用 `gradlew.bat`。

构建后在根目录运行（Python 3、JDK 21）：

```bash
python tests/suite.py
python tests/verify_appearance.py
python -B -m unittest discover -s tests -p 'test_*contract.py'
python -B tests/test_colorkit_branding.py
python -B tests/Sogou-KwikPaste/runtime_contract.py
python -B -m unittest discover -s tests/Sogou-KwikPaste -p '*reflection_test.py'
```

Robolectric 模拟界面与主机回归不代表真机注入、跨设备同步或文件实际落盘成功。具体版本的验证边界见对应发布说明。

## 许可与致谢

快贴部分基于 [Sogou-KwikPaste](https://github.com/HHXXYY123/Sogou-KwikPaste)，对应授权与第三方声明保留在 [legal/kwikpaste](legal/kwikpaste/)。其 `LicenseRef-MITNC-1.0` 不是普通 MIT 许可证。界面使用 [COUI](https://github.com/suqi8/coui)、[Miuix](https://github.com/compose-miuix-ui/miuix)、AndroidX Compose 和 Material 3，见 [界面组件许可](app/src/main/assets/legal/ui/NOTICE.txt)。各第三方组件遵循原有许可；公开仓库不等于对其余代码授予额外许可。
