# KBoard 双模式与底部拖动 Implementation Plan

> **For agentic workers:** Use superpowers:executing-plans task-by-task. 用户已批准交互方案并要求直接实现、覆盖 156。

**Goal:** 只保留悬浮小键盘和极简键盘，底部空白带可拖动，生成现场体验测试包。

**Architecture:** 模式恢复边界归一化旧值，设备加密存储记录 boot_count 和模式；保留窗口、语音和按键布局，仅扩展底部拖动热区。

**Tech Stack:** Kotlin / Android Views / JUnit4 / 221 Linux Gradle / Windows 平台签名与 ADB。

**Spec:** 本对话已批准方案：悬浮与极简两种；开机首次默认悬浮；原入口切换；小四向箭头；底部空白均可拖动。

## Global Constraints

- 当前 main 工作区修改，保留无关改动，不提交、不推送、不上架。
- 沿用 1.4.12/293、com.newlink.kemi.kboard、android.uid.system 及既有平台证书。
- 数字、符号、表情保留；极简返回按钮及其余四个功能按钮位置不变。
- 仅 172.21.16.156，install -r；不清数据、不刷机。

## Review Focus

- 旧 normal/desktop/损坏偏好及 overlay 恢复只能回到悬浮。
- 同次开机重建保留极简；下次开机回悬浮，未解锁也可读。
- 轻触不移动，拖到底部不变大键盘，取消后无迟触发。
- 拖动区域不能挡按键、缩放按钮、系统返回手势。
- 极简、数字、符号返回仍为悬浮。

### Task 1: 模式与启动策略

**Files:** KeyboardPresentationMode.kt、KeyboardPresentationStore.kt、KeyboardWindow.kt、AppPrefs.kt、ButtonsBarUi.kt、InputView.kt；KeyboardPresentationModeTest.kt。

**Interfaces:** decode/decodePrevious 归一化；startupMode(value,savedBootCount,currentBootCount)；Store.initialize(context)/remember(context,mode)。

- [ ] 改归一化测试，221 观察旧实现失败。
- [ ] 添加开机策略测试，实现恢复和切换，隐藏入口；运行测试。

### Task 2: 整条底边拖动

**Files:** InputView.kt、FloatingDragGesture.kt、FloatingDragGestureTest.kt、ic_move_four_way_20.xml。

**Interfaces:** begin(x,y)、move(x,y) 返回过阈值的位移或 null、end() 清状态。

- [ ] 测试轻触、阈值、四方向、取消后事件。
- [ ] 底部48dp热区、中心20dp图标，缩放按钮上层，移除自动停靠。
- [ ] 全部JVM、lintRelease、assembleRelease；本机签名核证书。

### Task 3: 真机交付

**Files:** diagnostics/two-modes-156-20261202/；cl.md。

- [ ] 备份、覆盖、回读哈希。
- [ ] 两模式、左右空白拖动、轻触、边界、缩放、中英文、数字符号、返回、重建验证。
- [ ] 完整差异审查，更新记录，交付用户；未测项明确标注。

## 执行记录

- 基线9366c60abf416a005792a7e9957e3b44ead879e4；按用户指定复用221独立目录，不按旧技能默认地址操作。
- 用户已批准直接实施；不新建分支或提交。221身份与156 ADB已核实。
- Task 1: complete；模式归一化2项先红，启动与恢复测试随后全量通过。
- Task 2: complete；126项全量JVM测试与lint/Release通过，新增单触点保护解决审查发现的双指跳位风险。
- Task 3: 本轮交付验证完成；156已安装并回读哈希一致，9轮生命周期及实际拖动/输入/返回通过；未授权整机重启，明确保留此项人工验证，不声称正式发布验收完成。
- Ruling: 沿用用户指定221环境、156设备、main本地修改和同版本测试，不新建分支或提交；不满足干净正式发布门禁，产物只作为体验包。
- Ruling: boot_count不可读时保留当前模式，避免每次重建重置；代价是此类非156环境不能保证跨开机默认悬浮。156实测boot_count=3。
- 审查未覆盖的导航手势、贴底触摸已补真机验证；跨面板/远程overlay、多窗口同步、真实双指保留未测，不据静态审查声称通过。无未处理的已确认严重问题。
- 证据与当前交付状态：diagnostics/two-modes-156-20261202/RESULT.md。
- 后续授权补充：156已真实重启一次，重启前极简、boot_count 3→4、首次调用自动悬浮，实际中文输入通过；带凭据锁屏未解锁用例仍未测。本次仅补测试与记录，不改源码或APK。
