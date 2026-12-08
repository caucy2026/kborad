# 1.4.22 三模式恢复与 47 部署记录

## 交付身份

- 日期：2026-12-08。源码基线 `a3d471f386229271bb086e5848fc892c0823594d` 加本地未提交补丁，不是干净提交冻结的商城候选。
- 正式构建类型 Release，`com.newlink.kemi.kboard`，1.4.22 / 393，arm64-v8a，`android.uid.system`，非 debuggable。
- APK：`release-output/kboard-1.4.22-three-modes-20261208/kboard-1.4.22-393-arm64-release.apk`。
- SHA-256：`df8661ac3f18b5c6ff3390376c52e8db308dad9f11cf6d7378c87e9ef9697bdd`。
- 平台证书 SHA-256：`c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`；v1/v2/v3 验证通过。
- 设备 `172.21.16.47:5555`，ADB server 5041；install -r 成功，活动 base.apk SHA-256 一致，运行 UID 1000、版本 393。未清数据、未卸载 KBoard、未推送 Git、未操作商城。

## 变更边界

以 `9366c60ab` 的原交互恢复半屏、悬浮、语音小键盘与横杠拖动入口。移除本轮四向箭头、扩大空白拖动、高亮和动态底部边界在 InputView 的运行引用；原悬浮贴底返回半屏行为恢复。首次升级到三模式方案或新 boot 默认 Normal，同次 boot 隐藏重开保留选择。

Desktop 全屏键盘不再实例化，旧配置、直接布局请求、兼容方法、历史 overlay 恢复均归到 Normal。保留笔电 A、普通浮窗透明/外部触摸、远程 overlay 透明区域修复，以及单指 UP 终点补算/多指保护和当前不透明面板。没有修改 ASR 或系统全局输入法设置。旧实验 helper/test 文件未删除，但不再被 InputView 使用。

## 构建证据

- 221 复用既有 chroot/JDK17/SDK/NDK/Gradle，未安装工具链。9 个关键本地/远端源码 SHA-256 一致，含 InputView、KeyboardWindow 和笔电服务。
- 策略测试先 RED：原 5 项中 4 失败；实现后增加直接 Desktop 入口解析测试。最终全部 JVM **153/153**，0 失败、0 错误、0 跳过。
- Release lint **0 错误 / 164 警告**，assembleRelease 成功。警告未作为已修复问题。
- 首轮组装发现本机及远端被忽略的 gradle.properties 仍带 buildVersionName=1.4.16；废弃该产物，明确 BUILD_VERSION_NAME=1.4.22 重建后按 APK 实际元数据验证，不是改文件名冒充新版本。
- 一次只读审查无阻断；低风险备注：退役窗口收到不存在实际调用者的旧 Desktop 请求时，generation 检查前可能写 Normal。未扩大本轮改动。
- 证据根目录：`diagnostics/three-modes-47-20261208/`，含 red.log、build-final.log、junit、lint.xml、source-sha256.json 及真机截图/窗口树。

## 本包实机已完成

1. 安装后第一次普通输入框显示半屏全键盘；截图 `initial/0001-half-default.png`。
2. 半屏→悬浮；横杠从 (624,936) 拖至 (824,776)，面板对应移动 (200,-160)。外部空白隐藏，重新打开保留模式与位置；见 floating、floating-drag。
3. 悬浮横杠拖至底部恢复半屏；半屏→语音小键盘。语音横杠拖动 (-200,-200)，外部空白隐藏，重开保留模式及位置，返回键回半屏；见 dock-minimal、minimal-drag。两小面板周围显示接收应用，而非横向白色遮挡条。
4. 半屏真实触屏 nihao + 空格上屏“你好”；见 half-input 和 half-paced。
5. 下屏真实五指手势进入笔电，确认实际属性及 KEMI Laptop Keyboard HID；普通面板触摸区为空，显示语言标识。真实下屏 HID 输入 abc、退格、Shift 切中英、nihao 候选及空格上屏“你好”、退格清空通过。退出笔电后重开恢复半屏；见 laptop-a，共 10 组状态证据。
6. 全程观测 KBoard PID 28713 未变化；本次 PID 日志未见 FATAL EXCEPTION / Fatal signal / ANR / SecurityException / ActivityNotFoundException。结束属性 laptop_mode=0，默认输入法未更改。

## 未通过断言与验证限制

- 半屏拼音上屏后，第一次退格收起了联想候选但保留文字，测试原先预期立即删除一字，断言失败。随后退格可以删除；此处不能当作防抖问题或宣称已修复。失败证据 half-input、half-paced 保留。
- 后续补测 delete-two 时窗口树没有测试输入框，截图出现脚本没有请求的悬浮模式切换，故停止输入注入，不将该轮计算为通过；见 half-delete-after-prediction。未认定原因必然是人工操作。
- 此次仅按用户要求构建安装与基本验证，不是完整商城门禁。未重启设备验证新 boot（策略单测通过）、未实测 ASR/首次权限、未跑长压测/远程桌面跨屏全矩阵/两轮商城升级。没有继承旧包结果。
- 因现场状态变化停止写操作，临时 laptopeditor/touchprobe 与上轮 boundaryeditor 测试工具仍在设备，均为自建可移除工具；没有清除用户数据。
