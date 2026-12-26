# 耳机控制器（Wear OS）· Buds Wear Controller

> 在 **Wear OS / ColorOS Watch 手表**上直接控制 realme / OPPO 系 TWS 耳机的开源应用：降噪、音效、触控手势、游戏模式、双设备连接、电量与设备信息。
>
> **本项目是非官方开源项目，与 realme、OPPO、OnePlus 及其关联公司没有任何关系**；「realme」「OPPO」等商标归其各自所有者。协议信息来自对客户端行为的互操作研究，仅供个人学习与设备互操作使用。

![平台](https://img.shields.io/badge/Wear%20OS-4%2B-3DDC84) ![Kotlin](https://img.shields.io/badge/Kotlin-2.1.20-7F52FF) ![Compose](https://img.shields.io/badge/Compose%20for%20Wear%20OS-Material%203-4285F4) ![minSdk](https://img.shields.io/badge/minSdk-26-blue) ![Version](https://img.shields.io/badge/version-1.2.3--fix-4285F4) ![License](https://img.shields.io/badge/License-MIT-green)

## 反馈

中国大陆用户可以点击[这里](https://qun.qq.com/universal-share/share?ac=1&authKey=OmChoF4m6RR%2FimaMraPGwlJEQgIDd6WEaU6wQ%2BOGIpImOiqdJADOhjMxqdAhtRg8&busi_data=eyJncm91cENvZGUiOiI1ODU1MjYyMDciLCJ0b2tlbiI6IjFnYXc0VXIrRSszQlg3VDZtZXhkNmtXaUNvZ2VSOTFhUVZnVURSQmV2bGc1YVlWNEFiNG1iUGExNENiSkRJbVgiLCJ1aW4iOiIxNzU4MTA3NTg3In0%3D&data=t37uWSTgBLCtEhuS5dbEk70WKB21iEWCr988feC7w_0P7EGK38EEiBgBn2XnWGuCiHhv4em-T81htHkMZZGdLQ&svctype=4&tempid=h5_group_info)加入 QQ 群聊（群号 585526207）；应用内开屏同意页和设置页也会显示群号。

| 主页（已连接） | 设备卡 · 电量环 | 降噪切换 |
|---|---|---|
| ![主页](docs/screenshots/ui-home.png) | ![设备卡](docs/screenshots/ui-home-card.png) | ![降噪切换](docs/screenshots/ui-anc.png) |

| 功能行 | 设置 / 关于 | 启动图标 |
|---|---|---|
| ![功能行](docs/screenshots/ui-home-rows.png) | ![设置](docs/screenshots/ui-about.png) | ![图标](docs/screenshots/app-icon-512.png) |

> 以上为真机截图（Wear OS 手表），界面配色为 **Material Design 3 蓝色系**。

## 功能

- **主页设备卡**：设备名、连接状态、L / R / 充电盒三个电量圆环（未上报显示 `-`）
- **降噪控制**：主页快捷分段切换（关闭 / 通透 / 降噪），选中块平滑滑动；支持等级的型号自动提供智能/深度/中等/轻度
- **音效**：纯净人声 / 纯粹原音 / 纯净低音 / 浑厚低音 / 明亮 / 动态（按耳机实际上报的能力生效）
- **触控手势**：左耳、右耳可分别配置双击 / 三击 / 长按
- **游戏模式**：低延迟开关
- **双设备连接**：耳机支持时自动显示开关
- **设备信息**：型号、固件版本、蓝牙地址
- **自动回连**：记住上次设备，打开应用自动连接；掉线后按退避策略重连
- **演示模式**：没有耳机也能完整体验界面
- **检查更新**：同意隐私政策后启动异步检查 GitHub Releases 最新正式版本（24 小时缓存），设置页/更新页可手动刷新；只提示版本，不静默下载或安装；提供微思应用商店与 GitHub Releases 两条更新路径
- **诊断日志导出**：设置 → 关于 → 导出诊断日志；Android 10+ 写入 `Download/buds-diag-HHmmss.txt` 并尝试系统分享，无分享目标时复制到剪贴板；连接、扫描、TX/RX、ANC 关键帧均在日志内，无需存储权限
- **扫描/连接权限分离**：Android 12+ 扫描只申请 `BLUETOOTH_SCAN`，点击设备连接时再单独申请 `BLUETOOTH_CONNECT`；授权后自动继续扫描，蓝牙开关变化自动停止/重扫
- **隐私与合规**：首次启动同意隐私政策与免责声明；设置页可查看完整「隐私政策」「免责声明」，说明本地数据、联网更新、权限与分发渠道
- **反馈与交流**：开屏同意页与设置页展示 QQ 群号 585526207（仅展示，不做跳转）
- **支持开发**：设置 → 关于 → 支持开发；展示一段感谢文案、支付宝二维码和微信赞赏码，扫码请作者喝杯咖啡（纯自愿）
- **平台适配**：Wear OS 4/5 已验证；OPPO Watch（ColorOS Watch）自 1.1.1 起支持，OPPO Watch X2 已真机实测可用。ColorOS Watch 表冠输入映射与 Wear 触觉兼容通过 [Star-ZER0/cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay) 接入

## 支持的耳机

本项目不是按型号白名单硬编码，而是按 **realme/OPPO 系私有协议**通用适配：

- ✅ **已真机验证**：realme / OPPO 系 TWS 耳机（核心控制功能实测可用，具体能力依型号与固件而异）
- ✅ **已真机验证（OPPO 组合）**：**OPPO Watch X2 + OPPO Enco Air 5 Pro** 安装、连接与基础控制正常；v1.2.3 起使用独立 `ENCO_AIR5_PRO` ANC profile，v1.2.3-fix 修复长状态消息导致的命令格式误判与误报失败（基于 2026-12-26 用户日志，待复测）
- 🟡 **已适配待更多反馈**：**OPPO Enco Air4**（针对 Issue #2 补充 RFCOMM/握手与降噪位映射；不同固件可用项可能不同；v1.2.2 回归复测正常）
- 🟡 **已适配待更多反馈**：**OPPO Enco Free4 / OnePlus Buds 4**（各自独立 ANC profile、写入/上报双表与写入回声过滤；OnePlus 等级上报不改变模式；OnePlus Buds 4 已由用户真机复测，Free4 欢迎更多反馈）
- 🟡 **已适配待更多反馈**：**OPPO Enco Air5 Pro**（独立 `ENCO_AIR5_PRO` profile：关闭 `0x01`、通透 `0x04`、降噪等级 `0x10/0x20/0x40/0x80`；依据 2026-12-26 诊断日志新增，待真机复测）
- 🟡 **现代 OPPO/OnePlus/Enco 兜底**：未识别的 OPPO/OnePlus/Enco 型号不再默认套 `REALME` 旧表，改走现代 HeyMelody 表；明确 realme 名保留旧表，Air4s/Air4i 走 Air4 表，Air4 Pro 走现代表
- ✅ **平台兼容**：Wear OS 4/5 真机验证；OPPO Watch（ColorOS Watch）自 1.1.1 起可安装（minSdk 26），OPPO Watch X2 已实测，表冠/震动做了兼容适配
- 🟡 **理论支持**：采用同一协议族的 realme TWS（Buds T 系列、Buds Air 系列、Buds Q / Air Neo 等）与部分 OPPO/OnePlus Enco 系列；是否全部可用取决于该型号的命令支持子集，欢迎反馈实测结果
- ❌ **不支持**：非 realme/OPPO 品牌耳机（只能做标准 BLE 电量/信息读取），以及协议完全不同的头戴/颈挂型号

协议细节与实测命令表见 [docs/PROTOCOL.md](docs/PROTOCOL.md)。

## 工作原理（简述）

1. BLE 扫描并识别耳机 → 建立 GATT 连接（部分型号走经典蓝牙 RFCOMM 控制通道）；
2. 运行时自动探测帧方言：Telink 5 字节大端帧 / OPO 9 字节小端帧；
3. 通过统一命令集完成状态查询与控制，耳机上报的能力决定 UI 显示哪些选项；
4. 应用启动时自动回连上次成功连接的设备。

## 安装

1. 从 [Releases](../../releases) 下载签名 APK（当前版本 `buds-wear-controller-1.2.3-fix.apk`）；
2. 手表打开开发者选项与无线调试（Wear OS：设置 → 系统 → 开发者选项 → 无线调试）；
3. 安装：

```bash
adb install -r buds-wear-controller-1.2.3-fix.apk
adb shell am start -n com.cyhao.realmebuds/com.cyhao.realmebuds.MainActivity
```

> 首次打开会先显示隐私政策与免责声明同意页；同意后默认为**真实设备模式**：在主页点击「搜索并连接」扫描耳机；没有耳机时可在「设置」页手动开启「演示模式」体验全部界面。

## 构建

**环境要求**：JDK 17、Android SDK 36（compileSdk 36 / targetSdk 35 / minSdk 26）、Gradle 8.14.x（已在仓库内提供 `gradlew`）。

```bash
# macOS / Linux
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug

# Windows
set JAVA_HOME=C:\path\to\jdk17
set ANDROID_HOME=C:\path\to\android-sdk
gradlew.bat :app:assembleDebug
```

也可以直接用 Android Studio 打开项目（首次同步需联网下载依赖）。

> 注意：Wear Compose Material3 固定使用 **1.6.2**（1.7.x 需要 compileSdk 37 + AGP 9.1+，本仓库矩阵不兼容）；release 构建产物未签名，自行签名后分发。

## 项目结构

```
app/                      # 应用模块（Kotlin + Jetpack Compose for Wear OS）
  src/main/java/com/cyhao/realmebuds/
    data/                 # 状态模型、Repository、ViewModel（演示/真实实现）
    ble/                  # BLE/RFCOMM 传输、realme 协议编解码、命令表
    ui/screens/           # 10 个 Wear M3 页面 + 首次启动同意门
    ui/components/        # 通用组件（电量圆环、列表行、开关行）
    ui/theme/             # 主题（Material Design 3 蓝色系）
docs/                     # 设计、安装、协议、校准、AI 使用说明
gradlew / gradlew.bat     # Gradle Wrapper
```

## 关于 AI 生成（重要说明）

- 本项目**大量代码、文档与设计稿由 AI 编码智能体（DeepSeek Harness）在人工需求指导下生成**；
- 人工负责：需求定义、真机联调、协议抓包校准、功能验证、视觉设计取舍与最终审查；
- 因此代码风格/结构可能带有 AI 生成痕迹，欢迎通过 Issue / PR 改进；
- 逆向分析得到的协议实现**不保证适用于所有型号**，仅供学习与互操作研究，请遵守当地法律与耳机厂商的条款；
- 详见 [docs/AI_USAGE.md](docs/AI_USAGE.md)。

## 第三方组件与致谢

- [Star-ZER0/cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)：为 ColorOS Watch 提供表冠输入映射与 Wear 触觉兼容；本项目以 Gradle 插件和嵌入式运行时方式引入，未修改其源码。许可证为 Apache License 2.0 with LLVM Exceptions，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与 [licenses/cnwearoverlay-LICENSE.txt](licenses/cnwearoverlay-LICENSE.txt)。
- 协议研究参考 earFrame、Gadgetbridge / NTeditor 等公开抓包与开源实现，详见 [docs/BLE_IMPL.md](docs/BLE_IMPL.md) 与 [docs/PROTOCOL.md](docs/PROTOCOL.md)。

## 已知限制

- 部分型号的降噪等级子档、手势「切换降噪」动作、恢复出厂设置尚未下发（命令未确认）；
- 「查找耳机」仅硬件支持该功能的型号有效（部分型号会接受命令但不会响）；
- 应用被杀掉后无后台常驻服务，重新打开会自动回连但无法在关闭时保持连接；
- 固件 OTA、空间音效、高清音质（LDAC）等高级功能尚未实现；
- Wear OS 低电量省电模式可能冻结后台，影响回连稳定性。
- 更新检查依赖 GitHub API；网络不可用或触发限流时会提示失败，可稍后重试或直接打开商店/GitHub 发布页。

完整说明见 [docs/DISCLAIMER.md](docs/DISCLAIMER.md)（应用内「设置 → 免责声明」同步提供）。
隐私说明见 [docs/PRIVACY.md](docs/PRIVACY.md)（应用内「设置 → 隐私政策」同步提供）。

## 贡献

欢迎提交 Issue / PR：型号兼容性反馈（型号 + 可用的功能）、协议抓包、UI 改进、文档修正都很有价值。提交前请先看 [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md)。

## 更新记录

完整版本历史见 [CHANGELOG.md](CHANGELOG.md)；v1.2.3-fix 发布说明见 [docs/RELEASE_NOTES_v1.2.3-fix.md](docs/RELEASE_NOTES_v1.2.3-fix.md)，v1.2.3 发布说明见 [docs/RELEASE_NOTES_v1.2.3.md](docs/RELEASE_NOTES_v1.2.3.md)，v1.2.2 发布说明见 [docs/RELEASE_NOTES_v1.2.2.md](docs/RELEASE_NOTES_v1.2.2.md)，v1.2.0 完整说明见 [docs/RELEASE_NOTES_v1.2.0.md](docs/RELEASE_NOTES_v1.2.0.md)。

## License

[MIT](LICENSE)（仅覆盖本项目自有代码与文档；realme/OPPO 商标及耳机固件/协议归其所有者，本项目与官方无关。）

第三方依赖的许可证与归属见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
