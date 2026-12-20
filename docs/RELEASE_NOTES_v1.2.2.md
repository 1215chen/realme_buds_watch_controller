# v1.2.2 · OnePlus Buds 4 独立 ANC Profile 与等级上报修复

> 2026-12-20 · `versionName 1.2.2` / `versionCode 23`
>
> 本版本合并 v1.2.1 的 Enco Free4 修复，并为 OnePlus Buds 4 建立独立 ANC profile；`v1.2.0` 已包含自 `v1.1.2` 起的全部更新（详见 [v1.2.0 发布说明](https://github.com/1215chen/realme_buds_watch_controller/releases/tag/v1.2.0)）。  
> 安装包：`buds-wear-controller-1.2.2.apk`  
> SHA-256：`FDDC2B08A4FDA8134F170F90B7668212799CC0B87358CA29A0B2F7B84509EA3E`  
> 签名证书 SHA-256：`23dec03f3cc5df26a58ae2846aa130cafe6465c238858293c4c1e0ce3c001a6f`

## 修复

- **OnePlus Buds 4 独立 profile**：不再与 Enco Free4 共用写入/上报分支。
  - 写入：关闭 `0x01`、通透 `0x04`、降噪等级按 bit 位（Smart=`0x80`、Deep=`0x10`、Medium=`0x20`、Light=`0x40`）。
  - 上报：关闭 `0x0008`、通透 `0x0100`（语音增强 `0x0200`）、降噪父节点 `0x0002`、Smart=`0x0080`、Light=`0x0040`。
- 修复 **等级上报被误当成模式**：OnePlus Buds 4 在关闭状态下也会对 `0x010C 04 01` 返回 `0x0040`（Light）；现在 `0x010C 04 01` / `0x0204 03 04 01` 只更新等级，不再把模式改成降噪。
- 合并 v1.2.1 的 Enco Free4 修复：通透写 `0x04`、1–4 字节 LE 上报值解析、忽略 `0x0204 03 02 ...` 写入回声/保持循环掩码、ACK 首字节非 `00` 立即失败（`0E` 时提示未佩戴）。
- 新增诊断日志：
  - `connect device='OnePlus Buds 4' profile=ONEPLUS_BUDS4 app=1.2.2`
  - `ANC raw profile=ONEPLUS_BUDS4 cmd=0x... payload=...`
  - `ANC mode event ...` / `ANC level reported ...`
- 协议单元测试 8 项通过：Free4 / OnePlus 两套 profile 独立测试，覆盖等级上报不改变模式、回声过滤与版本比较。

## 日志确认

用户旧包日志（13:18:18）显示点「通透」实际发送 `...010102`，OnePlus 回报 `0x0080`（降噪 Smart）与 `0x0040`（Light），所以耳机播报降噪提示音；关闭时回报 `0x0008` 被旧包误判为 `NoiseCancellation/Deep`，导致回弹。OnePlus 的独立映射表按这些真实帧与公开协议记录整理。

## 说明

- 2026-12-20 用户已在 OnePlus Buds 4 上真机复测通过，Enco Air4 同步回归复测正常；后续如再遇异常，抓 log 时请确认开头为 `profile=ONEPLUS_BUDS4 app=1.2.2`。
- 本修复依据用户日志、公开协议资料与本地单元测试（8 项通过）；OPPO Enco Free4 欢迎更多真机反馈。
- 在设置页或更新页可确认版本；如果版本不是 1.2.2，说明仍在旧包。
- 未改动 QQ 群号展示、隐私同意、更新检查等其他功能。

## 反馈

QQ 群：585526207

## 安装

```bash
adb install -r buds-wear-controller-1.2.2.apk
```
