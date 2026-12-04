# 更新记录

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
- realme Buds T200 真机联调通过：降噪/音效/游戏模式/双设备/手势实际生效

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
