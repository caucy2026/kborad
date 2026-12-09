# R-NATIVE-PAGING-WITHOUT-CONTEXT

P0，Android/H730。1.4.25/423在47的fcitx-main发生SIGSEGV、fault0x10。输入上下文解绑后activeIC_为空，排队的分页更新仍刷新候选。上层门控不能保证native执行时上下文存在。

最小修改：仅在AndroidFrontend::setCandidatePagingMode保存pagingMode_之后空指针早退；保留下一会话模式，有上下文时保持bulk/paged行为。不改语音协议、布局、拖动或切屏。

## 原生可执行回归

在Linux运行，不在Windows检出目录编译C++：

```bash
python3 scripts/release/test_native_paging_context.py --source fcitx5-android/app/src/main/cpp/androidfrontend/androidfrontend.cpp --output /absolute/new-evidence-directory
```

提取产品真实函数体，最小上下文fixture配合UBSan验证：未激活时两模式安全并保存；激活后各分支正确更新；解绑1000次不访问旧上下文；重绑更新新上下文。三次正向、移除唯一保护的负向必须null pointer失败，再恢复通过。旧函数先以--expect-unguarded取得RED，不删除失败证据。此测试不替代Android真机。

## 真机必测

冻结签名APK SHA256、PID、系统/显示身份。普通显示隐藏、HOME/返回、解绑重绑、熄屏唤醒重开编辑框至少20轮，逐轮实际输入，零新增native崩溃/ANR/未知重启；笔电四场景各20轮及中英候选；远程覆盖层在授权空白接收框实际中英/退格/切屏与返回本地；按住语音熄屏停麦且醒后不迟开麦。按键注入中断与产品错误分开记录，不清logcat。再跑正式门禁和两轮商城升级。

已知失败哈希37acc50440fd69801d56da8f448140d3f8caf1bacb460335a57b495aca325f47，2026-12-09 19:54:57，PID24877；见release/1.4.25/native-paging-crash-20261209.md。本记录不是新包已通过证明。
