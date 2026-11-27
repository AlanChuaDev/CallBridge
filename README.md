# CallBridge：安卓手机来电，平板提醒

**Get Android phone call alerts on your tablet. No root required.**

> 🚧 v0.1.0 测试版：代码已写好，但**还没有经过编译和真机测试**。CallBridge 是暂定名称。

## 这是什么？

手机来电时，让你的安卓平板响铃提醒。目标是让非三星手机（例如 iQOO）也能搭配安卓平板使用，包括 Wi-Fi 版平板。手机和平板安装同一个 App，各自选择身份。

## 功能进度

代码已写、等待测试：
- 局域网模式（同一 Wi-Fi 或手机热点）
- 远程模式（经 ntfy 服务器中转）
- 配对码和加密
- 来电时平板响铃，接通或挂断后停止（最长响 60 秒）
- 测试提醒按钮

以后考虑：
- 在平板上遥控接听、挂断
- 查看和发送短信
- 蓝牙连接

## 两种连接方式

| | 局域网模式 | 远程模式 |
|---|---|---|
| 网络 | 同一局域网或热点 | 两台设备都能上网即可 |
| 第三方服务器 | 不经过 | 经过 ntfy（默认 ntfy.sh） |
| 需要填写 | 平板 IP、配对码 | 配对码 |

装了 [Tailscale](https://tailscale.com) 的话，两台设备不在同一网络时也可以用局域网模式（填平板的 Tailscale IP，尚未测试）。Tailscale 是另外的第三方服务。

## 使用方法

1. 两台设备安装同一个 APK，打开并允许通知权限；手机还要允许电话权限。
2. 两台设备选同一种连接方式。远程模式的服务器地址也要一样。
3. 平板点“作为平板启动”。
4. 手机填写平板显示的配对码（局域网模式还要填 IP），点“作为手机启动”。
5. 点“发送测试提醒”，平板应响铃约 5 秒。
6. 手机上允许自启动和后台运行（iQOO 等机型的菜单名称因系统版本而异）。

平板的 IP 可能会变，连不上时请重新检查。页面上的 IP 在重新打开 App 后更新；开着 VPN 时，显示的可能不是 Wi-Fi 的 IP。

## 用 GitHub 编译 APK（不需要电脑）

1. 上传全部文件，保持原来的目录结构。
2. 打开仓库的 **Actions**，运行或等待 **Build APK**。
3. 成功后下载 `CallBridge-debug`，解压得到 APK。

这是调试版。不同次云端编译的签名可能不同，安装新版前可能要先卸载旧版（配对码会重新生成）。

## 限制

- **不能把普通电话的通话声音传到平板。** 通话仍使用手机或手机连接的耳机。
- 不会给平板增加 SIM 卡或 eSIM 功能。
- 两台设备都需要 Android 12 或以上。
- 重启设备后，需要重新打开 App 启动。
- 系统清理后台、网络休眠时可能漏掉或延迟提醒，**不要用于紧急或重要场合**。
- 平板为了待机接收会多耗电。
- 平板的铃声受音量和勿扰模式设置影响。
- 两台设备时间要准确，超过 60 秒的消息会被丢弃。
- 公共 ntfy 服务有使用限制，也可能暂时无法使用。
- 兼容机型尚未测试。

## 隐私与安全

- 不读取来电号码、联系人、短信或通话声音，只发送通话状态（响铃、接通、结束、测试）。
- 消息内容用 AES-GCM 加密，密钥由 16 位随机配对码生成。
- 远程模式下，服务器仍能看到 IP 地址、频道名、发送时间等信息。
- **配对码等于密码**，不要公开，截图时请遮挡。怀疑泄露时，清除平板上的 App 数据（或卸载重装）生成新的配对码。
- 代码尚未经过独立安全审查。

## English

CallBridge is an experimental Android app that rings your tablet when your Android phone receives a call. Two modes: LAN (same Wi-Fi or hotspot) and remote (relayed through ntfy). Message content is encrypted with AES-GCM. No root; no caller number, contacts or SMS are read. It does **not** transfer call audio or add SIM/eSIM support. Requires Android 12+. v0.1.0 has not yet been compiled or tested on real devices.

## 关键词 / Keywords

安卓平板来电提醒、手机来电同步到平板、iQOO 平板同步来电、远程来电提醒、Android call notification on tablet, phone to tablet call alert, Wi-Fi tablet, ntfy

## 反馈

欢迎在 Issues 提交问题和建议。请注明手机、平板型号和 Android 版本，不要贴出配对码、电话号码等个人信息。
