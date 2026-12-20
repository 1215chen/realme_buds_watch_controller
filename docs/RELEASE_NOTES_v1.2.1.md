# v1.2.1 · OPPO Enco Free4 / OnePlus Buds 4 降噪回弹与提示音修复

> **未发布**：本版已并入 [v1.2.2](RELEASE_NOTES_v1.2.2.md)，请以 v1.2.2 为准。
>
> 2026-12-20 · `versionName 1.2.1` / `versionCode 22`
>
> 本版本在 `v1.2.0-fix` 基础上修复 OPPO Enco Free4 / OnePlus Buds 4 的降噪切换回弹与提示音；`v1.2.0` 已包含自 `v1.1.2` 起的全部更新（详见 [v1.2.0 发布说明](https://github.com/1215chen/realme_buds_watch_controller/releases/tag/v1.2.0)）。  
> 安装包：`buds-wear-controller-1.2.1.apk`  
> SHA-256：`807CFFB7D7213E9E60F2D9D0A7863A21895BF804F0FBA541C47B16740D6F9F36`  
> 签名证书 SHA-256：`23dec03f3cc5df26a58ae2846aa130cafe6465c238858293c4c1e0ce3c001a6f`

## 修复

- 修复 OPPO Enco Free4 / OnePlus Buds 4 在手表上切换到「通透」后约几秒自动回弹到「降噪」的问题；同一根因也会导致点「通透」时耳机实际切到降噪并播报降噪提示音。
- 按两款 HeyMelody 耳机的写入/上报双表映射 ANC：关闭写入 `0x01`、通透写入 `0x04`、降噪等级按 bit 位写入；关闭上报 `0x0008`、通透上报 `0x0100`（兼容 `0x0200` / `0x0004`），降噪等级按上报位还原。
- ANC 解析支持 1–4 字节 little-endian 上报值，并忽略 `0x0204` 的 `03 02 ...` 写入回声/保持循环掩码，避免把回声误当真实模式。
- 写命令 ACK 首字节非 `00` 时按失败处理；ANC 写入返回 `0E`（未佩戴耳机）时立即回退并提示「请将耳机佩戴入耳后再切换」，不再先显示成功再延迟回弹。
- 新增 Free4 / OnePlus Buds 4 型号识别（`Enco Free4` / `Free4` / 丹拿版 / `OnePlus Buds 4` / `Buds 4`）与 ANC 映射单元测试；保留 realme、Enco Air4 原有映射。

## 说明

- 本修复依据 HeyMelody 协议的公开资料与本地单元测试（7 项通过），尚待 OPPO Enco Free4 / OnePlus Buds 4 真机确认；欢迎反馈复测结果。
- 用户日志已确认 OnePlus Buds 4 使用同一套上报位表（`0x0008`=关闭、`0x0080`=降噪），旧包把 `0x0008` 误判为降噪深度、并把「通透」按 realme 值发送 `0x02`；需安装本包复测。
- 连接日志新增 `connect device='...' profile=... app=1.2.1`，抓 log 时可直接确认型号映射与安装版本。
- 未改动 QQ 群号展示、隐私同意、更新检查等其他功能。

## 反馈

QQ 群：585526207

## 安装

```bash
adb install -r buds-wear-controller-1.2.1.apk
```
