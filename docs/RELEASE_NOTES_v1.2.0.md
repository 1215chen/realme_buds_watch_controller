# v1.2.0 · 完整成品（自 v1.1.2 起的全部更新）

> 2026-12-18 · `versionName 1.2.0` / `versionCode 20`
>
> 本版本为 `v1.1.2` 之后的正式更新，整合 `v1.1.3`（测试版）与 `v1.2.0` 的全部改动。  
> 安装包：`buds-wear-controller-1.2.0.apk`  
> SHA-256：`93C6DBF118E5DE5A454221DEB0B2524D61D51485DB6142B2D185343A731279CB`  
> 签名证书 SHA-256：`23dec03f3cc5df26a58ae2846aa130cafe6465c238858293c4c1e0ce3c001a6f`

## 修复与平台适配

- 修复 [#1](https://github.com/1215chen/realme_buds_watch_controller/issues/1)（OPPO Watch X2 表冠不适配）：修正表冠滚动方向与手指滑动相反、反向滚动卡住的问题。ColorOS Watch 表冠输入映射与 Wear 触觉兼容改由 [Star-ZER0/cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)（1.3.0）提供：以 Gradle 插件 + 嵌入式运行时接入，移除旧的自定义逐项滚动逻辑，并补齐 OPPO 缺失的 Wear 触觉常量兼容。
- 修复 [#2](https://github.com/1215chen/realme_buds_watch_controller/issues/2)（OPPO Enco Air4 不适配）：修复可连接但电量不显示、设置项点击报错；补充 RFCOMM `00001107` / channel 15 / `0x0100` 握手，并按 Enco Air4 profile 映射降噪位。
- 修复降噪切换后按钮回弹：部分型号的降噪等级查询会返回单字节错误值 `01`，不再误判为「关闭」；切换后立即更新、按序号校验响应、过滤超时查询的迟到回包，并在 ACK 后主动查询真实状态。
- 修复通用私有 GATT 通道误判导致的「显示已连接但所有操作失败」：先探测握手/查询，收到有效响应后才启用控制通道；探测失败再回退 RFCOMM，不再把无关服务误当控制通道。
- 新增 `DeviceProfile`，按型号区分 ANC 位值映射，避免不同协议分支互相覆盖。

## 新功能与合规

- 接入真实 GitHub Releases 更新检查：启动异步检查，设置页/更新页可手动刷新，结果缓存 24 小时；只提示版本，不静默下载或安装。更新页提供微思应用商店与 GitHub Releases 两条路径。
- 新增首次启动同意门：同意隐私政策与免责声明前不创建耳机仓库、不自动回连、不联网；支持查看政策全文、同意并继续或不同意退出。
- 新增「隐私政策」「免责声明」页面与仓库文档 `docs/PRIVACY.md`、`docs/DISCLAIMER.md`；设置页底部重复声明已移除。
- 新增弧形 RoundToast，用于复制更新链接等操作结果反馈。
- 新增 `INTERNET` 权限，仅用于 GitHub 更新检查；移除未使用的通知/唤醒锁权限。
- 设置页、更新页、README、安装文档与更新日志已同步到 1.2.0。

## 致谢

- [Star-ZER0/cnwearoverlay](https://github.com/Star-ZER0/cnwearoverlay)：ColorOS Watch 表冠输入映射与 Wear 触觉兼容（Apache-2.0 with LLVM Exceptions，详见 `THIRD_PARTY_NOTICES.md` 与 `licenses/cnwearoverlay-LICENSE.txt`）。
- 感谢 Issue #1、#2 反馈者及所有提供日志、抓包和建议的用户。

## 安装

```bash
adb install -r buds-wear-controller-1.2.0.apk
```

首次启动需阅读并同意隐私政策与免责声明；随后可在「设置 → 检查更新」中查看 GitHub Releases 最新正式版本。

## 反馈

中国大陆用户可以点击[这里](https://qun.qq.com/universal-share/share?ac=1&authKey=OmChoF4m6RR%2FimaMraPGwlJEQgIDd6WEaU6wQ%2BOGIpImOiqdJADOhjMxqdAhtRg8&busi_data=eyJncm91cENvZGUiOiI1ODU1MjYyMDciLCJ0b2tlbiI6IjFnYXc0VXIrRSszQlg3VDZtZXhkNmtXaUNvZ2VSOTFhUVZnVURSQmV2bGc1YVlWNEFiNG1iUGExNENiSkRJbVgiLCJ1aW4iOiIxNzU4MTA3NTg3In0%3D&data=t37uWSTgBLCtEhuS5dbEk70WKB21iEWCr988feC7w_0P7EGK38EEiBgBn2XnWGuCiHhv4em-T81htHkMZZGdLQ&svctype=4&tempid=h5_group_info)加入 QQ 群聊（群号 585526207）。
