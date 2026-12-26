# 更新记录

## v1.2.3-fix（2026-12-26）
- **Air5 Pro 长帧解析修复**：OPO 帧支持多字节 LEB128 长度（165/185/429 字节 JSON 状态帧）与分片拼接；收到首个有效帧后锁定方言，避免长帧解析卡住后被误判成 TL，导致后续所有命令发错格式、Air5 不响应
- **Air5 Pro 降噪误报失败修复**：收到与目标一致的状态推送立即确认成功并取消等待 ACK；ACK 超时先静默查询真实状态，确认已成功就不弹“操作失败”、不回滚；被后续操作取代的旧命令不再弹过期失败提示；兼容 Off `0x0001` / 通透 `0x0004` 上报值
- **支持开发页面**：设置 → 关于 → 支持开发；展示感谢文案、支付宝二维码、微信赞赏码，纯自愿支持
- 新增 `FrameAssemblerTest`（长 LEB128 帧、分片、推送整包、TL 兼容）；协议/帧测试共 13 项通过
- 版本号 1.2.3 → 1.2.3-fix（versionCode 24 → 25）；发布说明见 [docs/RELEASE_NOTES_v1.2.3-fix.md](docs/RELEASE_NOTES_v1.2.3-fix.md)
- 注：Air5 Pro 长帧/ACK 修复依据 2026-12-26 用户最新诊断日志；支持开发页未在真机做视觉验收，欢迎反馈

## v1.2.3（2026-12-26）
- **OPPO Enco Air5 Pro 独立 ANC profile**：新增 `ENCO_AIR5_PRO`，写入关闭 `0x01`、通透 `0x04`、降噪等级 `Deep 0x10 / Medium 0x20 / Light 0x40 / Smart 0x80`；上报关闭 `0x0008`、通透 `0x0100`、ANC 父节点 `0x0002` 与等级位。依据 2026-12-26 抓包日志：旧包按 `REALME` 发通透 `0x02`，实际回报 `0x0020`（误进降噪）；关闭 `0x01` 回 `0x0008`（被旧表误读为降噪深度）。只匹配 `encoair5pro`，避免误伤 `realme Buds Air 5 Pro`
- **未识别型号不再默认套 REALME 旧表**：未识别的 OPPO / OnePlus / Enco 型号改走现代 HeyMelody 兜底 profile `HEYMELODY`；明确含 `realme` 的名称保留 `REALME`；`Enco Air4` / `Air4s` / `Air4i` 走旧 Air4 表，`Enco Air4 Pro` 走现代兜底
- **诊断日志导出**：设置 → 关于 → 导出诊断日志；内存环形缓冲 800 行（连接、扫描、TX/RX、ANC 原始帧等），Android 10+ 同时写入 `Download/buds-diag-HHmmss.txt`，调起系统分享，无分享目标时复制到剪贴板；使用 FileProvider，无需存储权限
- **首次授权扫描修复**：`BleScanner` 改用动态 `adapterProvider`，`BluetoothManager` / adapter 按需获取，不再缓存授权前的 `null` 快照；权限回调以 launcher 返回值为准并重新查询，重扫 / `ON_RESUME` 重新校验并启动扫描；失败原因写入诊断日志
- **权限与扫描流程优化**：Android 12+ 扫描只申请 `BLUETOOTH_SCAN`，点击设备连接时单独申请 `BLUETOOTH_CONNECT`（拒绝时给出提示、可重试）；`startScan` 合并为单一触发路径，去掉权限回调 / `ON_RESUME` 重复启动；蓝牙关闭停止扫描、打开后在有权限时自动重扫；仅 `SCAN` 权限下用厂商广播/地址兜底显示无名设备
- **标准 GATT 信息态**：新增 `controlReady`，仅标准 GATT 时保留设备信息但禁用 ANC / EQ / 手势 / 查找等控制；标准 GATT 断开、RFCOMM 失败或重连时正确转入断开 / 重连，不再永久假连接
- **查找耳机**：`findingBuds` 状态移入仓库；起始 ACK 成功后才显示响铃，3 秒超时真正发送停止命令；离开主页停止、断连/失败清理；演示模式同步
- **诊断日志 / 协议测试**：协议单元测试 10 项通过（新增 Air5 Pro 实测帧、realme Air5 Pro 防误匹配、OPPO/OnePlus 现代兜底）
- 版本号 1.2.2 → 1.2.3（versionCode 24）；发布说明见 [docs/RELEASE_NOTES_v1.2.3.md](docs/RELEASE_NOTES_v1.2.3.md)
- 注：Air5 Pro 独立 profile 依据用户抓包日志与公开型号表整理，尚待真机复测；首次授权、权限拆分、蓝牙开关与查找耳机流程未在本机真机验证，欢迎反馈

## v1.2.2（2026-12-20）
- 为 **OnePlus Buds 4** 建立独立 ANC profile，不再与 Enco Free4 共用写入/上报分支：OnePlus 关闭写 `0x01`、通透写 `0x04`、降噪等级写 bit 位；关闭上报 `0x0008`、通透上报 `0x0100`、降噪 Smart 上报 `0x0080`、Light 上报 `0x0040`
- 修复降噪**等级**上报被误当成模式：OnePlus Buds 4 在关闭状态下也会对等级查询返回 `0x0040`（Light），现在只更新等级、不把模式改成降噪；`0x010C 04 01` / `0x0204 03 04 01` 不再单独改变当前模式
- 连接日志新增 `connect device='...' profile=... app=1.2.2`，并新增 `ANC raw profile=... cmd=... payload=...`、模式/等级事件日志，方便逐帧核对
- 包含 v1.2.1 未发布的 Free4 修复：修正 Free4 通透写 `0x04`、1–4 字节 LE 上报值、忽略 `0x0204 03 02 ...` 回声、ACK 非 00 立即失败（`0E` 提示未佩戴）
- 协议单元测试增至 8 项（Free4 / OnePlus 两套 profile 独立测试、等级上报不改变模式）
- 版本号 1.2.1 → 1.2.2（versionCode 23）
- 注：OnePlus Buds 4 修复依据用户日志与公开协议记录，已由用户真机复测通过；Enco Air4 同步回归复测正常；v1.2.1 未发布；发布说明见 [docs/RELEASE_NOTES_v1.2.2.md](docs/RELEASE_NOTES_v1.2.2.md)

## v1.2.1（未发布，已并入 v1.2.2）
- 修复 OPPO Enco Free4 切换「通透」后约几秒回弹到「降噪」以及耳机播报降噪提示音：Free4 写入/上报双表（通透写入 `0x04`、关闭 `0x01`、降噪等级为 bit 位；通透上报 `0x0100`、关闭上报 `0x0008`），旧版按 realme 值发送 `0x02` 实际切到降噪
- ANC 解析支持 1–4 字节 little-endian 上报值；忽略 `0x0204` 的 `03 02 ...` 写入回声/保持循环掩码
- 写命令 ACK 首字节非 00 时按失败处理；ANC 写入返回 `0E`（未佩戴）时立即回退并提示「请将耳机佩戴入耳后再切换」
- 新增 Free4 型号识别（`Enco Free4` / `Free4` / 丹拿版）及 ANC 映射单元测试
- 版本号 1.2.0-fix → 1.2.1（versionCode 22）
- 注：Free4 修复依据公开协议资料与本地单元测试，尚待 Free4 真机确认；发布说明见 [docs/RELEASE_NOTES_v1.2.1.md](docs/RELEASE_NOTES_v1.2.1.md)

## v1.2.0-fix（2026-12-19）
- 开屏同意页与设置页新增显眼的 QQ 群号 `585526207` 卡片（仅展示群号，不跳转链接；主界面不显示）
- 更新检查支持 `-fix` 等后缀版本比较，修复版可作为基础版本的更新识别
- 版本号 1.2.0 → 1.2.0-fix（versionCode 21）
- 注：已安装 1.2.0 的旧版本更新检查按基础版本号比较，不会提示本修复版；请手动下载安装
- 发布说明见 [docs/RELEASE_NOTES_v1.2.0-fix.md](docs/RELEASE_NOTES_v1.2.0-fix.md)

## v1.2.0（2026-12-18）
> 自 v1.1.2 起的正式版更新，整合 v1.1.3（测试版）与 v1.2.0 的全部改动；完整发布说明见 [docs/RELEASE_NOTES_v1.2.0.md](docs/RELEASE_NOTES_v1.2.0.md)。

- 修复 [#1](https://github.com/1215chen/realme_buds_watch_controller/issues/1)（OPPO Watch X2 表冠不适配）：修正表冠滚动方向与手指滑动相反、反向滚动卡住的问题；ColorOS Watch 表冠输入映射与 Wear 触觉兼容改由 [Star-ZER0/cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay) 提供（Apache-2.0 with LLVM Exceptions）
- 修复 [#2](https://github.com/1215chen/realme_buds_watch_controller/issues/2)（OPPO Enco Air4 不适配）：修复可连接但电量不显示、设置项点击报错；补充 RFCOMM `00001107` / channel 15 / `0x0100` 握手，并按 Enco Air4 profile 映射降噪位
- 修复降噪切换后按钮回弹：部分型号的降噪等级查询会返回单字节错误值 `01`，不再误判为「关闭」；点击后立即乐观更新，校验响应序号并过滤超时查询的迟到回包；ACK 后保留状态保护窗口并主动查询真实降噪状态，失败时回退并重新同步
- 修复通用私有 GATT 通道误判导致的「显示已连接但所有操作失败」：先按 OPPO/realme 协议探测，收到有效响应才作为控制通道，探测失败再回退 RFCOMM
- 接入真实 GitHub Releases 更新检查：启动异步检查 + 更新页手动强制刷新，结果缓存 24 小时；只提示版本，不静默下载/安装；展示最新正式版本、发布日期与更新摘要
- 更新页接入微思应用商店 / GitHub Releases 两条更新路径，支持复制链接、打开浏览器与弧形 RoundToast；检查失败、已是最新版本均有明确状态与重试入口
- 新增首次启动同意门：同意隐私政策与免责声明前不创建耳机仓库、不自动回连、不联网；同意状态按政策版本本地保存
- 新增「隐私政策」页与 docs/PRIVACY.md：说明本地数据、GitHub 联网请求、权限与撤回同意方式；设置页可随时查看
- 新增「免责声明」页与 docs/DISCLAIMER.md：纳入设置页声明、协议来源、使用风险、数据权限、分发渠道与更新说明；移除设置页底部重复声明
- 清理未使用的通知/唤醒锁权限，新增 `INTERNET` 权限（仅用于 GitHub 更新检查）
- 版本号 1.1.3 → 1.2.0（versionCode 20）
- 注：更新检查依赖 GitHub API，网络不可用或触发限流时会提示失败

## v1.1.3（2026-12-15）
- ColorOS Watch 表冠修复：接入 cnwearoverlay 插件，把 OPPO 表冠鼠标滚动映射为 Wear Compose 原生 rotary 输入，移除旧的自定义逐项滚动逻辑
- 补齐 OPPO 缺失的 Wear 触觉常量兼容
- Enco Air4 最小协议适配：RFCOMM 增加 `00001107` 与 channel 15、`0x0100` 握手，按机型 profile 映射 ANC 位
- 通用 GATT 私有服务不再直接冒充控制通道，避免“假连接”后所有操作失败（v1.2.0 起改为探测后启用）
- 版本号 1.1.2 → 1.1.3（versionCode 13）
- 注：Enco Air4 与 ColorOS 表冠仍需真机反馈验证；联网更新/隐私政策/开屏同意页尚未包含在本版本

## v1.1.2（2026-12-04）
- 修复 GATT 通知订阅冲突：CCCD 订阅改为串行队列（上一次 `onDescriptorWrite` 回调后才写下一个），全部失败时不再上报「GATT 已就绪」，直接连接失败并断开
- 修复控制命令写入类型错误：按特征属性选择 `WRITE_TYPE_DEFAULT`（仅支持 `PROPERTY_WRITE` 的设备）或 `WRITE_TYPE_NO_RESPONSE`，写入改为分片队列，等回调后再发下一片
- 兼容 Notify / Indicate 两种订阅方式（分别写 `ENABLE_NOTIFICATION_VALUE` / `ENABLE_INDICATION_VALUE`）
- 补齐 Android 12 及以下（含 ColorOS Watch）GATT 旧 API 分支：描述符/特征写入、`onCharacteristicRead/Changed` 旧回调，避免旧系统上 `NoSuchMethodError`
- 新增「更多降噪设置」入口：支持降噪等级的耳机在 ANC 切换与 EQ 模式之间显示，可进入降噪模式与强度设置
- 入口按耳机实际上报的能力显示，不写死型号；每次连接重置能力项，切换耳机不会误显示
- 无障碍语义：ANC 切换暴露为单选组与选中状态，导航行补按钮角色，电量圆环补完整描述，底部提示支持播报
- 版本号 1.1.1 → 1.1.2（versionCode 12）

## v1.1.1（2026-11-27）
- 适配 OPPO Watch（ColorOS Watch）：minSdk 33 → 26，修复旧系统安装「解析软件包出现问题」
- 权限按系统版本切换：Android 12+ 蓝牙权限；Android 11 及以下定位权限
- 表冠适配：兼容 RotaryScrollEvent / ACTION_SCROLL / DPAD 按键三种上报方式（Wear OS 4+ 保留原生旋转逻辑）
- 震动适配：ColorOS/旧系统用 Vibrator 兜底；Wear OS 4+ 继续用系统 HapticFeedback，不改变原手感
- `android.hardware.type.watch` 改为非强制，避免非 Wear OS 手表安装失败
- **安装后默认不开启演示模式**：首次启动为真实设备模式，可在设置中手动开启演示
- 版本号保持 1.1.1（versionCode 11）

## v1.1.0（2026-11-14）
- 按新设计稿重做主界面：设备卡（L/R/Case 三个等大电量圆环 + 间距）、连接状态、降噪快捷分段切换、EQ/游戏模式/按键设置/设备信息、「更多」分组
- 全新设置/关于页：应用图标、版本、手表型号、耳机型号、演示模式、声明
- 配色改为 Material Design 3 蓝色系（dark），移除旧紫色默认主题
- 全部界面图标替换为 Material Symbols 风格矢量图标；启动图标同步改为蓝色自适应图标
- 降噪分段切换加入平滑滑动动画（弹簧 + 轻微拉伸），不做毛玻璃效果
- 时间显示统一使用 Wear M3 原生 TimeText（弧形时间）
- 修复电量圆环因宽度不足导致大小不一致的问题
- 版本号 1.0.8 → 1.1.0（versionCode 10）

## v1.0.8（2026-11-13）
- 能力项改为完全由耳机协议上报动态决定（移除单机型特判，换型号无需改代码）
- 音效改为 realme 通用 6 档命名
- 自动回连、左右耳独立手势、关于页显示手表/耳机型号
- 真机联调通过：降噪/音效/游戏模式/双设备/手势实际生效

## v1.0.5 – v1.0.7
- 自动回连（应用启动自动连接上次设备，掉线退避重连）
- 按型号能力隐藏不支持的开关（入耳检测/双设备/降噪等级）
- 设备信息页精简、关于页信息完善

## v1.0.2 – v1.0.4
- 修复 Wear 导航宿主内容不显示问题
- 应用更名「耳机控制器」、包名 com.cyhao.realmebuds
- 界面提示改为页面内浮层

## v1.0.0
- 首个版本：Wear M3 七页面、BLE/RFCOMM 连接、realme 协议初版
