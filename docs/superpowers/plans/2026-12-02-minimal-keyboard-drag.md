# 极简键盘拖动 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 极简键盘20dp四向图标、空白拖动，交付156测试包并提供待确认的压力测试计划。
**Architecture:** MinimalKeyboard仅在DOWN时按实际子视图键帽/工具按钮区域决定归属；空白整条手势交InputView。InputView复用独立FloatingDragGesture，保留位置保存/屏幕限制。
**Tech Stack:** Kotlin Android Views、JUnit、221 Linux隔离工具链、Windows平台签名/ADB。
**Spec:** docs/superpowers/specs/2026-12-02-minimal-keyboard-drag-design.md（用户对话已批准）。

## Global Constraints

- 不提交或推送Git；根main内增量修改，保留此前双模式改动和全部无关修改。
- 复用221已验证目录，不重新安装SDK/NDK；测试包同版本1.4.12/293、原平台证书与android.uid.system。
- 仅覆盖156；不清数据、不卸载、不自动开麦、不主动重启。ADB不可用则完成构建并明确未部署。
- 压力长循环先列计划，用户确认后执行。

## Review Focus

- DOWN在键帽内随后滑出不能误拖（真机退格边界测试）。
- 空白的按键间隙/状态栏隐藏区域不能被空白KeyView吞掉（几何单测+真机）。
- 原手指抬起后第二指不能跳位接管（既有FloatingDragGestureTest+人工项）。
- CANCEL/模式切换后下一次拖动从新起点开始（单测+基础往返）。
- 系统导航与键盘外部不响应拖动（几何边界单测+系统返回实测）。

### Task 1: 触摸路由与拖动

**Files:** 新增input/keyboard/MinimalKeyboardTouchPolicy.kt及对应Test；修改MinimalKeyboard.kt、InputView.kt。
**Interfaces:** MinimalKeyboardTouchPolicy.canStartDrag(x,y,width,height,protectedAreas):Boolean；Area(left,top,right,bottom)。InputView.onMinimalKeyboardDrag沿用签名。
- [x] 写空白/按钮/边界/隐藏状态区域测试，先用无拖动stub运行并确认断言失败。
- [x] 实现纯几何策略；MinimalKeyboard收集当前可见子视图保护区，DOWN决定拖动归属；旧拖动图标换20dp四向。
- [x] InputView极简独立手势状态，复用touch slop/pointer跟踪；模式退出清状态，不改语音流程。
- [x] 221完整testDebugUnitTest、lintRelease、assembleRelease通过，读取报告并记录警告。
- [x] 新上下文只读审查此次增量；重要问题修复再全量验证。未经授权不提交。

### Task 2: 测试交付

**Files:** diagnostics/minimal-drag-156-20261202/，cl.md。
**Interfaces:** 本次新APK与证据目录，不覆盖上一版文件。
- [x] Windows签名、核对包名/版本/UID/ABI/证书，保存SHA256。
- [x] 156在线时核对设备、备份旧APK、install -r、回读哈希；不在线则如实标记阻塞。
- [x] 基础空白/图标拖动、轻点、按钮、两模式往返与系统返回检查，保留截图/logcat。
- [x] 整理压力计划和实测边界，更新cl.md，仅报告完成的验证。

## 执行记录

- Ruling: 在根main增量修改、不建立worktree或提交——遵循项目main-only与用户仅修改/部署授权。
- Ruling: 已批准对话设计作为执行依据，当前会话原生执行；不再重复请求实施批准。
- Ruling: 复用用户指定221隔离环境替代技能的旧WSL路径——此前已验证且不更动其他项目。
- 预检：221身份richard/221匹配；156 ADB 5555拒绝连接，已告知用户重开ADB。构建继续。
- 初轮RED：131测试，新增3项按预期断言失败；实现后131/131通过、lint0错误161警告，构建成功2m53s。
- 独立审查Important：图标独立onTouch会被第二指拆分DOWN启动；改为父级图标/空白统一原始DOWN归属，移除子监听。新增Session测试RED：136项中4项预期失败；修复后待全量重跑。
- Final: minor (deferred): 纯几何测试不覆盖真实坐标变换；基础实机增加移动后在新位置再拖动与退格，不将该单测描述为坐标集成验收。
- Final: Ruling: 审查未判断的此前双模式、签名与真机结果由既有记录及本次独立部署门禁核对；不将本次审查冒充全项目审查。
- 用户后续明确只安装和基本验证，压力测试稍后。156 ADB已恢复，旧APK已备份且SHA与此前交付一致。
- V2：136/136单测、lint0错误161警告、平台签名/安装/回读通过；顶部空白拖动通过。
- 真机RED：移离底边后，底部96px外层预留区拖动失败，test-bottom-blank.ps1断言DeltaX=0（期望120±4）。根因是MinimalKeyboard只覆盖内容，未覆盖InputView外层导航预留。新增MinimalDragContainer只接管内容之外的应用留白，复用同一原始DOWN归属控制；保留真实系统导航/overlay导航保护。此为已批准“所有内部空白”范围内的补齐，不改布局。
- Task 1: complete。V3构建2m37s；136/136测试、lint0错误161警告；审查重要项Session RED→GREEN，全量通过。
- Task 2: complete。V3签名/安装回读SHA一致；底部真机RED→GREEN，7项基本拖动检查与输入/退格/模式/隐藏/系统返回通过。用户数据未清、测试文字已清理，压力按用户要求暂缓。详情及边界见diagnostics/minimal-drag-156-20261202/RESULT.md。
