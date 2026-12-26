# v1.2.3 · OPPO Enco Air5 Pro 独立 ANC Profile、诊断日志与首次授权修复

> 2026-12-26 · `versionName 1.2.3` / `versionCode 24`
>
> 安装包：`buds-wear-controller-1.2.3.apk`
>
> SHA-256：`CBC0AC5DCCF8539D78B1D2C350FC9917BC832C62E6B9F2DC692F22F47AFAF555`
> 签名证书 SHA-256：`23dec03f3cc5df26a58ae2846aa130cafe6465c238858293c4c1e0ce3c001a6f`

## 新增与修复

- **OPPO Enco Air5 Pro 独立 ANC profile（`ENCO_AIR5_PRO`）**
  - 写入：关闭 `0x01`、通透 `0x04`、降噪等级 `Deep 0x10 / Medium 0x20 / Light 0x40 / Smart 0x80`。
  - 上报：关闭 `0x0008`、通透 `0x0100`（语音增强 `0x0200`）、ANC 父节点 `0x0002`、降噪等级位 `0x0010/0x0020/0x0040/0x0080`。
  - 依据 2026-12-26 诊断日志：旧包按 `REALME` 发送通透 `0x02`，实际回报 `0x0020`（降噪 Medium）；关闭发送 `0x01` 回报 `0x0008`（被旧表误判为降噪 Deep），所以会播报降噪并回弹。
  - 只匹配 `encoair5pro`，不会把 `realme Buds Air 5 Pro` 误套成 OPPO 表。
- **未识别型号不再默认套 `REALME` 旧表**
  - 未识别的 OPPO / OnePlus / Enco 名称改走现代 HeyMelody 兜底 profile `HEYMELODY`。
  - 明确含 `realme` 的名称保留 `REALME`；`Enco Air4` / `Air4s` / `Air4i` 走旧 Air4 表，`Enco Air4 Pro` 走现代兜底。
- **首次授权扫描修复**
  - `BleScanner` 改用动态 `adapterProvider`，`BluetoothManager` / adapter 按需获取，不再缓存授权前的 `null` 快照。
  - 权限回调以 launcher 返回值为准并重新查询；重扫与 `ON_RESUME` 重新校验权限；授权后由统一 `LaunchedEffect` 自动继续扫描，避免旧状态和重复启动。
- **扫描 / 连接权限拆分**
  - Android 12+ 扫描页只申请 `BLUETOOTH_SCAN`；点击具体设备连接时才申请 `BLUETOOTH_CONNECT`，拒绝后给出提示并可重试。
  - 蓝牙关闭停止当前扫描，打开且已有扫描权限时自动重扫。
  - 仅 `SCAN` 权限下若设备没有广播名称，使用厂商广播/地址兜底显示；连接失败时恢复结果列表点击。
- **标准 GATT 信息态**
  - 新增 `controlReady`：仅标准 GATT 时保留设备信息，但禁用 ANC / EQ / 手势 / 查找等控制；断线、RFCOMM 失败或重连时正确转为断开/重连，不再永久假连接。
- **查找耳机**
  - `findingBuds` 状态移入仓库；起始 ACK 成功后才显示响铃，3 秒超时真正发送停止命令；离开主页停止、断连/失败清理；演示模式同步。
- **诊断日志导出**
  - 设置 → 关于 → 导出诊断日志：内存环形缓冲 800 行（连接、扫描、TX/RX、ANC 原始帧等）。
  - Android 10+ 同步写入 `Download/buds-diag-HHmmss.txt`，并尝试系统分享；无分享目标时复制到剪贴板；使用 FileProvider，无需存储权限。
- 协议单元测试增至 10 项（Air5 Pro 实测帧、realme Air5 Pro 防误匹配、OPPO/OnePlus 现代兜底等）。
- 版本号 1.2.2 → 1.2.3（versionCode 24）。

## 验证与已知限制

- 本地验证：协议单元测试 10 项全部通过；`assembleDebug`、`assembleRelease` 通过。
- Air5 Pro 独立 profile 依据用户诊断日志与公开型号表整理，**尚未在 Air5 Pro 上真机复测**；请以新日志开头 `profile=ENCO_AIR5_PRO app=1.2.3` 确认。
- 首次授权、`SCAN` / `CONNECT` 拆分、蓝牙开关自动重扫、查找耳机停止等流程已完成代码层修复，但本机没有连接手表，**未做真机验收**。
- `HEYMELODY` 是基于名称的兜底，不是完整型号数据库；较老的 OPPO / Enco 型号若仍不匹配，需要按日志再补独立 profile。
- v1.2.2 已验证的 OnePlus Buds 4、Enco Air4 映射保持不变；Free4 欢迎继续反馈。

## 反馈

QQ 群：585526207

## 安装

```bash
adb install -r buds-wear-controller-1.2.3.apk
```
