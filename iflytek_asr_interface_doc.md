# 讯飞 ASR 接口对接说明（可复用）

<a id="etoe-voice-ui"></a>

## 2026-12-15 语音错误提示和麦克风状态

1.4.15（304）沿用 R10 的语种和提示规则。下文的 PAD 观测来自 R9、R10，304 只做了打包和静态核验。麦克风的开始、停止以及通用错误提示共用当前键盘对应的资源，设置界面的语言可与其不同。

`KawaiiBarComponent.localizeVoiceError` 使用当前键盘的资源，先识别授权配置、无语音、网络、权限及录音等已知问题。其他错误只显示 `voice_input_error`，该字符串不接受参数。SDK 详情、错误码和会话标识不得拼入用户提示。原有诊断日志与授权、录音、取消和提交协议未改动。

桌面和极简麦克风由 `updateDesktopVoiceState` 同步图标与无障碍说明。连接、录音和收尾阶段使用停止提示，空闲时恢复开始提示。验证时可用 `adb -s "$SERIAL" exec-out uiautomator dump --windows /dev/tty` 读取输入法窗口，只保留目标麦克风的描述。分别检查按住前、录音期间及取消后，并在录音期间触发布局或网络刷新复核。

## ETOE 海外指定语种听写（2026-12-14）

`WF_SECRET_KEY` 是生产领码接口的 HMAC-SHA256 签名密钥，须向负责语音授权的内部人员申请。密钥原值不得写入 Git、文档或日志。内部批次包的配置步骤见[构建与安装说明](fcitx5-android-port-plan.md#2026-12-10-etoe-海外听写构建与安装)。

普通、悬浮和桌面键盘在长按麦克风达到 160 毫秒后读取当前 Fcitx 输入法，由 `VoiceInputLanguage` 选择单个 `language_name`。更改系统语言不会改变听写语种。映射依据为随海外 Demo 提供的《讯飞原始 RTASR 文档》中的 MSFT 转写类型表。

| 输入语言 | 识别地区码 | 输入语言 | 识别地区码 |
| --- | --- | --- | --- |
| 简体中文（拼音） | `zh-CN` | 繁体中文（注音） | `zh-TW` |
| 英语 | `en-US` | 日语 | `ja-JP` |
| 韩语 | `ko-KR` | 意大利语 | `it-IT` |
| 法语 | `fr-FR` | 德语 | `de-DE` |
| 西班牙语 | `es-ES` | 葡萄牙语 | `pt-PT` |
| 俄语 | `ru-RU` | 阿拉伯语 | `ar-SA` |

设置界面使用应用或系统语言，无匹配资源时回退英文。语音启动、监听、识别处理和错误提示按当前键盘选取资源，切换输入语言不改全局语言。R9 在日语系统下对照 12 种键盘截图和会话地区码，11 种扬声器回放有最终提交。日语真人此前验证通过，R9 回放未检出语音。该结果不衡量转写准确率。

旧版注音的 `uniqueName=chewing` 即使只报告 `zh` 也使用 `zh-TW`。中文标签含 `TW` 或 `Hant` 时同样使用繁体。未知语言保留提示并跳过开麦。海外会话使用附件 SparkChain、`TYPE_SG` 和 `MSFT_TYPE`。日志中 `MSFT listening locale=` 只表示 SDK 和录音已启动，验收时还需确认最终文本长度与独立编辑器的提交记录。

普通编辑框原位更新预编辑，跨屏浮层仅预览。状态 1 替换当前句，0/2 累积已定稿的句子，3 结束整段。松手停止录音并等待最多 20 秒。移动或松手时任一方向偏离按下位置超过 24 dp，或收到系统取消事件，沿用会话取消流程并撤回预编辑。录音中离开编辑器会释放麦克风。

生产首次使用时从系统 `iflytek_params.wifi_mac` 读取固定 Wi-Fi MAC，按 `etoe_kboard` 项目申请授权。客户端优先使用 Android Keystore 的 HMAC-SHA256 密钥（别名 `${applicationId}.asr.wf`）。未预置该密钥时，内部批次 Release 可读取显式打入的 `assets/internal-asr/wf.key`。每次领码和重试都重新签名。两种配置均缺失时提示用户。HTTP 200 且业务码为 0 时，客户端核对项目及 MAC，用包级 Keystore AES-GCM 密钥加密缓存响应，并将项目和 MAC 作为关联数据。

接口将 `xunfei.token` 定义为海外授权码，同一设备再次领取返回原授权码。响应另含 `sdk_app_id`、`sdk_api_key`、`sdk_api_secret`。Demo 直接读取测试配置中的 `uid` 初始化 SDK。当前生产适配将 `xunfei.token` 传入 `SparkChainConfig.uid`，已在一台 S1 上用生产配置完成中、英、韩键盘听写。诊断只记录阶段、错误码和 SDK 返回的 SID。

内部调试可将附件测试账号文件放在 `fcitx5-android/app/build/internal-asr-assets/msft-asr-test.json`，只会进入 debug APK。文件验收将四个 PCM 放在 `app/build/internal-asr-samples/audio/`（相对于 `fcitx5-android/`），仅进入 androidTest APK。两种包含内部资源的测试包都只供内部使用。正式包签名及凭据分别通过构建环境和设备生产授权提供。

本文档描述本仓库**实际接入**的讯飞语音听写（ASR）链路，供其他 Android / 业务项目复用。

- **范围**：从系统级缓存读取讯飞参数 → HTTP 鉴权 → WebSocket 流式听写 → 两种业务用法（按住说话 / 自动聆听）
- **不含**：TTS（合成）、未使用的场景（粤语/英文 scene、Opus 编码等）
- **MAC / auth_id 细节**：见同目录 [`讯飞WiFi-MAC获取说明.md`](./讯飞WiFi-MAC获取说明.md)

---

## 0. 能力分层（先选模式）

对接前先明确业务交互，再选参数：

| 模式 | 典型 UI | 谁决定「一句话结束」 | `cloud_vad_eos`（本项目取值） |
|------|---------|----------------------|------------------------------|
| **按住说话** | 按下开麦 → 松手发送 | **客户端**：松手发 `--end--` | `60000`（拉长服务端 VAD，避免按住期间被断句关会话） |
| **自动聆听** | 开窗即开麦，说完自动提交 | **服务端云端 VAD** | `3000`（约 3 秒静音结束） |

两种模式共用同一套 HTTP 鉴权 + WebSocket 协议，差异主要在：

1. WebSocket `param.cloud_vad_eos`
2. 是否在松手时主动发送 `--end--`
3. 按住期间如何处理服务端的 `is_finish`（见第 5 节）

---

## 1. 总体调用顺序

每次听写会话建议按固定顺序：

```
① 从 Settings.Global 读取讯飞参数缓存（其中包含设备 WiFi MAC 等信息）
② 使用读取到的参数执行 HTTP POST 鉴权（license=token）
③ 用 app_id + api_key 签名，连接 WebSocket
④ 收到 action=started 后再开麦、推 PCM
⑤ 持续 send 二进制音频帧
⑥ 结束：发 "--end--" 或等待云端 VAD
⑦ 收 Final 文本 → 关连接
```

对外集成时可按以下职责拆分：

| 步骤 | 说明 |
|------|------|
| ① | 从 Settings.Global 读取讯飞参数缓存，其中应包含 WiFi MAC 等信息 |
| ② | 执行 HTTP 鉴权，拿到 `license` |
| ③～⑦ | 按协议建立 WebSocket、推送 PCM、处理结果流 |

其他项目可只复用协议与第 5、6 节的状态机，不必依赖任何特定源码结构。

---

## 2. 凭证来源：Settings.Global

在鉴权与 WebSocket 之前，需要 `token` / `app_id` / `api_key`。其他应用只需要从系统级全局设置读取，不需要自己从服务器申请。

### 2.1 读取位置

| 项 | 值 |
|----|-----|
| 读取方式 | `Settings.Global.getString(context.contentResolver, "iflytek_params")` |
| 数据格式 | JSON 字符串（完整参数，含 `token` / `app_id` / `api_key` 等） |

### 2.2 读取到的字段

读取到的 JSON 中应包含：

- `token` → 后续 HTTP 鉴权的 `license`
- `app_id` → WebSocket `appid`
- `api_key` → 用于计算 `checksum`（**不要**放到 WS URL 明文以外的用途）
- `auth_id` → 由 MAC 计算得到的鉴权 ID
- `wifi_mac` → 当前设备 WiFi MAC
- `sn` / `system_version` → 其余鉴权或上报信息

> 其他应用直接从 Settings.Global 读取参数并使用即可；如需配合设备身份，可参考 [`讯飞WiFi-MAC获取说明.md`](./讯飞WiFi-MAC获取说明.md) 里的 MAC 规则。 

---

## 3. 会话前鉴权（HTTP）

每个 ASR 会话开始前调用一次；成功后再连 WebSocket。

| 项 | 值 |
|----|-----|
| URL | `http://api.voice.gskiot.com/voice-api/voice/auth` |
| 方法 | `POST` |
| Content-Type | `application/json; charset=utf-8` |

### 请求体示例

```json
{
  "xiriSn": "1C:79:2D:02:F6:2D",
  "license": "<token>",
  "channel": "NEWLINK01",
  "devicewifiMac": "1C:79:2D:02:F6:2D",
  "deviceMac": "1C:79:2D:02:F6:2D",
  "sn": "QUALMETA-1C:79:2D:02:F6:2D",
  "clientVersion": "V1.0.1.2:2026-06-02:V1.4.4",
  "timestamp": "1780889790077"
}
```

### 字段说明

| 字段 | 说明 |
|------|------|
| `xiriSn` / `devicewifiMac` | WiFi MAC，**大写**、冒号分隔 |
| `license` | 申请接口返回的 `token` |
| `channel` | 本项目固定 `NEWLINK01`（其他项目按渠道约定） |
| `deviceMac` | 本项目与 WiFi MAC 相同；若有独立有线 MAC 可分开传 |
| `sn` | 本项目：`"QUALMETA-" + WIFI_MAC`（大写） |
| `clientVersion` | 客户端版本字符串 |
| `timestamp` | **毫秒**时间戳字符串 |

### 成功判定

```json
{
  "code": "00000",
  "data": { "status": 0, "msg": "成功" }
}
```

需同时满足：`code == "00000"` 且 `data.status == 0`。

---

## 4. 流式听写（WebSocket）

| 项 | 值 |
|----|-----|
| URL | `ws://wsapi.xfyun.cn/v1/aiui` |
| Origin | `http://wsapi.xfyun.cn` |
| 签名类型 | `signtype=sha256` |

### 4.1 握手 URL

```
ws://wsapi.xfyun.cn/v1/aiui?appid=<appid>&checksum=<checksum>&curtime=<curtime>&param=<paramBase64>&signtype=sha256
```

计算步骤：

1. `curtime` = 秒级时间戳：`System.currentTimeMillis() / 1000`
2. 构造 `param` JSON（见下），UTF-8 → Base64 → `paramBase64`
3. `checksum` = `SHA256(apiKey + curtime + paramBase64)` 的**小写十六进制**
4. 发起 WebSocket；Header 带 `Origin: http://wsapi.xfyun.cn`

### 4.2 `param`（本项目实际发送）

```json
{
  "result_level": "plain",
  "auth_id": "<MD5(wifiMac去冒号小写)>",
  "data_type": "audio",
  "aue": "raw",
  "scene": "main",
  "sample_rate": "16000",
  "dwa": "wpgs",
  "cloud_vad_eos": "60000"
}
```

| 字段 | 本项目取值 | 说明 |
|------|------------|------|
| `auth_id` | 由 MAC 计算 | **不要**写死示例串；算法见 MAC 说明文档 |
| `aue` | `raw` | 未压缩 PCM |
| `scene` | `main` | 普通话主场景 |
| `sample_rate` | `"16000"` | 与采集一致 |
| `dwa` | `wpgs` | 动态修正，便于流式 Partial |
| `cloud_vad_eos` | 见下表 | 云端静音判停（毫秒字符串） |

| 业务模式 | `cloud_vad_eos` | 含义 |
|----------|----------------|------|
| 按住说话 | `"60000"` | 按住期间几乎不靠 VAD 关会话，等客户端 `--end--` |
| 自动聆听 | `"3000"` | 约 3 秒静音由服务端结束一句 |

### 4.3 音频帧

| 项 | 本项目 |
|----|--------|
| 格式 | 16 kHz、单声道、16-bit PCM（小端） |
| 发送 | WebSocket **二进制帧**（非 JSON） |
| 分片 | 约 **3200 字节 / ~100 ms**（`16000×2×0.1`） |
| 开麦时机 | 收到服务端 `action: "started"` **之后**再 `AudioRecord.startRecording` |

结束会话时发送 ASCII：

```text
--end--
```

对应字节：`[45, 45, 101, 110, 100, 45, 45]`。

### 4.4 服务端下行（本项目实际使用的字段）

```json
{
  "action": "result",
  "code": 0,
  "data": {
    "text": "今天天气真好",
    "is_finish": false,
    "is_last": false
  }
}
```

| 字段 | 用法 |
|------|------|
| `code` | `≠0` → 会话错误 |
| `action` | `started`：可开麦；`result`：识别结果 |
| `data.text` | 当前识别文本（可能为空） |
| `data.is_finish` | 云端认为「一句/一段」结束 |
| `data.is_last` | 本连接最后一包；可关 WebSocket |

本项目**未依赖**：`sid`、`data.sub`、`result_id`、`json_args` 等（可记日志，非协议必需）。

### 4.5 结果语义建议

对接层建议抽象成三种事件（便于 UI 解耦）：

| 事件 | 条件（示意） |
|------|----------------|
| `Partial(text, segmentEnd)` | 有文本；`segmentEnd = is_finish`（按住模式多段拼接用） |
| `Final(text)` | `is_finish \|\| is_last`，且业务允许结束 |
| `Error(msg)` | `code ≠ 0` 或鉴权/网络失败 |

---

## 5. 按住说话（Hold-to-Speak）——推荐实现

目标：手指按下开始识别，**松手才提交**；按住过程中可显示实时字幕，中途 VAD 断句**不能**误触发「发送」。

### 5.1 状态建议

```
IDLE
  │ 按下
  ▼
HOLDING（开麦 + 显示「松手发送」）
  │ 松手且有效
  ▼
WAITING_FINAL（停麦 + 发 --end-- + 等 Final）
  │ 收到 Final / 超时
  ▼
IDLE（把文本交给业务：发 LLM、写入聊天等）
```

无效松手示例：按住不足 1 秒、上滑取消 → 不发 `--end--` 的「提交」，直接取消会话。

### 5.2 参数与开关

```
holdOpenUntilEnd = true
autoListenMode   = false
cloud_vad_eos    = "60000"
```

### 5.3 时序

```
用户按下
  → HTTP 鉴权 + WS 连接
  → 收到 started → AudioRecord 开麦
  → 循环 sendAudio(PCM chunk)
  → 服务端可能多次 is_finish=true（云端分段）
       ※ 按住未松手：只当 Partial(segmentEnd=true)，拼到本地缓冲区
       ※ 禁止当作 Final / 禁止关会话
用户松手（有效）
  → stop AudioRecord
  → send("--end--")
  → 等待 Final（建议超时 3～5 秒，超时可 Final("")）
  → close WebSocket
  → 业务使用最终文本
```

### 5.4 关键规则（易踩坑）

1. **按住期间丢弃过早的 Final**  
   即使服务端偶发终态包，只要还没松手、还没进入「等 Final」，就不要往业务层抛「可发送」的 Final。

2. **多段拼接**  
   当 `is_finish=true` 且仍在按住：把当前 `text` 视为一段结束，追加到「已确认文案」，下一段 Partial 再刷新「当前段」。  
   展示文案 = `已确认 + 当前段`。

3. **松手后才 sendEndFlag**  
   `--end--` 表示客户端主动结束本次听写；与 `cloud_vad_eos=60000` 搭配，避免「还在按住就被 VAD 关掉」。

4. **短按**  
   本项目：按住 &lt; 1s → 取消识别并提示「说话时间太短」，不进入 WAITING_FINAL。

5. **取消**  
   本项目：上滑超过阈值 → `cancel`（关麦、关 WS、不提交文本）。

### 5.5 伪代码

```text
onFingerDown:
  startSession(holdOpen=true, vadEos=60000)
  showListeningUI()

onPartial(text, segmentEnd):
  if segmentEnd: commitSegment(text) else refreshCurrent(text)
  updateSubtitle(committed + current)

onFingerUp(valid):
  if not valid: cancel(); return
  stopMic()
  sendEndFlag("--end--")
  wait Final (timeout 5s)
  submitToBusiness(finalText)

onFinal(text):  // 仅在已松手、waitingFinal 时处理
  submitToBusiness(text)
  teardownSession()
```

---

## 6. 自动聆听（可选）

目标：进入页面即开麦，用户说完一句自动提交，无需按住。

### 6.1 参数

```
holdOpenUntilEnd = false
autoListenMode   = true
cloud_vad_eos    = "3000"
```

### 6.2 行为差异

- **不**在客户端主动发 `--end--` 作为「用户松手」（本项目自动聆听路径依赖云端 VAD 出 `Final`）
- 收到 `Final` 且文本非空 → 交给业务；可选择是否立刻再开下一轮聆听  
  （本项目：开窗时触发一轮；空结果会有限次重试，**对话回合结束后默认不自动下一轮**）

### 6.3 与按住说话并存

若同一界面两种入口：自动聆听中用户按下「按住说话」，应先中断自动会话，再按第 5 节开手动会话。

---

## 7. 采集与权限（Android）

| 项 | 要求 |
|----|------|
| 权限 | `RECORD_AUDIO`；Android 9+ 后台采麦需符合前台服务类型（本项目浮窗使用麦克风 FGS） |
| `AudioRecord` | `MIC` / `16000` / `CHANNEL_IN_MONO` / `ENCODING_PCM_16BIT` |
| 开麦时机 | WebSocket `started` 之后，避免先灌无效音频 |

---

## 8. 其他项目最小接入清单

- [ ] 能稳定读到 WiFi MAC，并算出 `auth_id`
- [ ] 从 Settings.Global 读取 `iflytek_params`，并验证 `wifi_mac` 与当前设备一致
- [ ] 每次会话前 HTTP auth 成功
- [ ] WS 签名与 `param` 正确；`aue=raw` 与 PCM 一致
- [ ] 明确只用「按住」或「自动」之一，或按第 5/6 节切换
- [ ] 按住模式：`vad=60000` + 松手 `--end--` + 按住期不把 `is_finish` 当提交
- [ ] 自动模式：`vad=3000` + 以 `Final` 为提交点
- [ ] 错误码、鉴权失败、Final 超时有可恢复策略

---

## 9. 与旧版本文档的差异（避免照抄过时内容）

| 旧描述 | 本项目现状 |
|--------|------------|
| `auth_id` 写死示例 | 由设备 MAC 计算 MD5 |
| 默认 `cloud_vad_eos=1000` | 业务上只用 `60000` / `3000` |
| 建议 9600 字节 / 300ms 一帧 | 实现为约 3200 字节 / 100ms |
| 本文档含 TTS | TTS 已拆出，不在本文范围 |
| 文中附带某台设备真实 token | 仅作联调参考，**禁止**当通用密钥下发 |
| 需要自己申请讯飞参数 | 现在改为从 Settings.Global 读取，不再由其他应用自行申请 |

---

## 10. Android 真机稳定性与调试闭环（2026-07-26）

### 10.1 必需 Manifest 项

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

- `VoicePermissionActivity` 必须在 application 中声明且 `exported=false`。
- 使用 `ConnectivityManager.activeNetwork` 做断网预检时，缺少 `ACCESS_NETWORK_STATE` 会直接抛 `SecurityException`。
- 即使 WebSocket 库已接入，缺少 `INTERNET` 仍会导致连接阶段失败。

### 10.2 明文 HTTP/WS 策略

本项目鉴权 URL 是 HTTP，听写 URL 是 WS。Android 默认明文策略可能阻止两者，application 必须绑定 `networkSecurityConfig`，并仅对实际使用的域名放行，避免全局开放明文流量。

排查时重点搜索：

```bash
adb logcat -d | grep -iE "cleartext|CLEARTEXT|UnknownServiceException|SecurityException"
```

### 10.3 已遇到的故障签名

| 现象 | 日志/根因 | 修复 |
|------|-----------|------|
| 点击语音立即崩溃 | `ActivityNotFoundException: VoicePermissionActivity` | 注册 Activity，核对 debug 包最终合并 Manifest |
| 开始识别后无响应 | 缺少 `INTERNET` 或 HTTP/WS 被明文策略拦截 | 补权限并绑定域名白名单网络配置 |
| 增加断网判断后崩溃 | `SecurityException`，缺少 `ACCESS_NETWORK_STATE` | 补权限；网络读取增加异常兜底 |
| 短按误触发录音 | 触摸按下立即启动会话 | 增加按住阈值、移动取消和权限页节流 |

### 10.4 用户提示与风险控制

- 无网：直接提示“当前未联网，请连接网络后再使用语音输入”，不启动录音。
- 未授权：中文说明麦克风权限用途，并限制权限页重复弹出频率。
- 参数缺失、鉴权失败、网络策略拦截、麦克风不可用：映射成可读中文错误，不直接展示底层异常。
- 活动态：识别期间语音图标使用系统绿色；会话结束或取消后恢复默认色。
- Android 系统麦克风隐私指示器由系统控制，应用不能隐藏，只能通过延迟启动和取消策略减少误触发。

### 10.5 推荐闭环命令

```bash
# 1. 构建并安装
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/<debug-apk>

# 2. 清日志并彻底重启进程
adb shell am force-stop org.fcitx.fcitx5.android.debug
adb logcat -c
adb shell am start -n \
  org.fcitx.fcitx5.android.debug/org.fcitx.fcitx5.android.ui.main.MainActivity

# 3. 操作一次语音输入后检查关键故障
adb logcat -d | grep -iE \
  "FATAL EXCEPTION|ActivityNotFoundException|SecurityException|cleartext|WebSocket|ASR"
```

判定完成不能只看 APK 构建成功。至少需要：安装成功、目标进程重启、实际触发 ASR、logcat 无旧崩溃签名、界面状态和中文提示符合预期。

### 10.6 普通键盘与全局键盘统一 UI 时序（2026-08-21）

2026-09-22候选更正：下述历史“按下/Starting即正在听”会误导用户。当前候选按下及Starting显示“正在连接语音，请按住稍候”，只有Listening才显示“正在听，请继续说”。Starting松手必须取消连接并明确提示未就绪，不可延后开麦；空结果必须发出终止UI的错误回调，不得只发Idle而留下校准状态。该候选不缓存或提前采集音频，完整端到端验收仍待完成。

普通键盘与全局键盘使用同一个 ASR 会话状态机，界面时序固定为：

1. `ACTION_DOWN` 立即显示“正在听，请继续说…”，但仍需达到 160ms 按住阈值才真正启动录音。
2. `Starting / Listening` 保持该提示；收到 partial 后实时显示当前合并识别文本。普通键盘可用 composing 在编辑器内预览，全局键盘只在固定状态层预览，不能在识别过程中修改目标编辑器。
3. `ACTION_UP` 结束音频并发送 `--end--`，界面进入“正在校准…”。移动超限、权限失败和离线检查仍按原取消路径处理。
4. final 到达后预览 600ms，再通过 `commitText` 只提交一次并清理本次会话；不得同时走编辑器动作或重复提交。

- 全局键盘的候选/语音栏根视图必须始终保留固定尺寸。空闲态只能隐藏内部控件，不能通过切换根视图 `VISIBLE / INVISIBLE` 改变水族 Surface 尺寸，否则按下语音时会出现画面跳动或缩放。
- 覆盖在水族层上方的语音按钮可以用不消费事件的观察器把 `DOWN / MOVE / UP` 镜像给鱼群和涟漪，但 ASR 手势处理器仍是录音生命周期的唯一所有者。
- 普通键盘不启用水族底部占位、触摸镜像或全局模式保持；本节只要求两种模式共享语音提示与识别提交时序。
- 真机完整语音验证会采集现场声音并发送至讯飞，远程触发前必须取得明确授权。

### 10.7 固定全局状态层与编辑器纠正闭环（2026-08-21）

- 不要假设候选栏当前一定显示 `IdleUi`。全局语音提示应覆盖在候选状态机外层的固定尺寸容器中；候选、标题和空闲子页继续留在原 `ViewAnimator`，语音状态层只覆盖显示，不能切换根视图尺寸。
- 已处于 `Idle` 时不要为了开始新会话再次调用 `cancel()`；异步 `Idle` 回调可能清除同一事件中刚显示的按下提示。
- 普通键盘达到按住阈值后调用 `beginVoiceComposing()`，partial 同时更新界面提示与 `updateVoiceComposing(text)`。final 调用 `commitVoiceComposing(correctedText)` 替换整个临时组合区域，错误、移动取消、短按和输入框切换调用 `cancelVoiceComposing()`。
- `IflytekAsrClient.finish()` 会先发布 `Idle`，再把 final 投递到主线程。状态回调不能无条件在 `Idle` 清空文本；final、error 和显式取消路径应各自负责清理，避免 final 闪烁或消失。
- 普通键盘仍可使用 `IdleUi` 展示同一组状态；固定全局覆盖层和水族触控只在 `desktopKeyboardMode` 启用。
- 在 Android IME 中，子 View 即使尺寸相同，首次切换 `VISIBLE / INVISIBLE` 仍可能请求外层 layout 并触发 Insets 动画。需要绝对稳定的全局界面时，状态覆盖层应永久保持已测量的 `VISIBLE`，只用 `alpha` 显隐；候选子页也不要在 ASR 期间改变 visibility。

### 10.8 `adjustPan` 客户端与全局键盘 ASR 隔离（2026-08-21）

- 判断“第一次按语音放大”不能只看截图。应同时核对 IME Insets/relayout、输入法 Surface 尺寸、目标应用窗口 soft-input mode 和第一次 InputConnection 变更时刻；若前三项稳定而客户端是 `adjustPan`，首个 composing 变更可能平移目标应用自身画面。
- 全局键盘识别过程中不得调用 `beginVoiceComposing()` 或 `updateVoiceComposing()`。按下提示、partial、校准和 final 全部显示在永久测量的固定覆盖层，final 预览结束后再用 `commitText(correctedText)` 一次性提交。
- 普通键盘没有沉浸式整屏视觉约束，继续保留 `begin/update/commitVoiceComposing`，因此仍能在编辑框内看到实时识别并用 final 整体纠正。两种模式共用同一个 ASR 会话、权限和错误处理，但编辑器预览策略不能强行统一。
- 可在进入全局模式时只读一次 ASR 客户端状态完成对象预热，避免第一次 DOWN 帧承担 Handler 或网络客户端初始化；预热不得启动录音、连接 WebSocket 或请求权限。
- 全局模式的取消路径只清理 ASR 会话和固定提示层，因为监听期没有创建编辑器组合区；不得为了“保险”调用 `cancelVoiceComposing()`，否则同样可能触发客户端 selection/composing 更新。

---

### 10.9 启动可靠性修复候选（2026-09-23，待真机验收）

- 16.24 现场记录过按下约 5.2 秒才完成 HTTP 鉴权，亦有按住数秒后松手仍处于 Starting 的记录。卡点在鉴权完成之前；现有证据不能区分 DNS、TCP、连接复用或服务端响应延迟，也不能断言是最近提交引入。
- 参考 H730 桌面语音助手的 `XunfeiCredentialProvider` / `IflytekASRClient`：每个会话仍先鉴权；HTTP 在后台执行，响应完整读取并关闭后才建立独立 WebSocket。不能缓存“鉴权成功”代替下次鉴权。
- 候选的 HTTP 单次完整调用期限为 2500ms，网络传输故障或 HTTP 502/503/504 最多重试一次；业务拒绝鉴权不重试、不绕过。Starting 设置 8000ms 主线程超时保护，涵盖鉴权和 WebSocket 未返回 `started`。它不是实时调度保证：主线程阻塞时超时任务会延后，仍需补绝对期限边界验证。这些数值是候选策略，不代表实测启动耗时承诺。
- 取消、网络回调、`started` 开麦和异常结束必须在同一会话锁下判断 generation 并更新状态。迟到的成功或失败均不得影响下一轮；Starting 松手仍取消，不允许延后开麦。已通过鉴权且收到 `started` 后才尝试启动 AudioRecord。
- 记录不含凭证的阶段耗时：`auth_dns_start/end`、`auth_connect_start`、`auth_request_start`、`auth_response_start`（开始等响应）、`auth_response_headers`（已收到响应头）、`auth_body_end`、`websocket_open/started`、`microphone_started`。不得记录请求体、签名 URL、识别文本或原始服务端响应。
- 验收应覆盖冷启动、连续按住、Starting 松手后立即重试、闲置后再次使用、断网恢复、服务端拒绝与关闭连接。单元测试的本机模拟网络通过不等于讯飞真实服务或 H730 录音验收通过；现场开麦仍需授权。

### 10.10 16.24 间歇性鉴权停顿的进一步定位（2026-09-23）

- 16.24 的已安装候选出现多次 `auth_request_start` 后 2500ms 内没有响应，也没有 DNS/TCP 建连事件；重试建立新 TCP 连接后，多数在约 50ms 收到 HTTP 200、约 100ms 收到 WS `started`。这直接指向首次请求复用一条闲置的旧 HTTP 连接。另一次新建连接也等满 2500ms，说明真实网络/服务端偶发无响应仍需超时重试。
- 在本机模拟服务保持上一条 HTTP socket 打开、但不回应下一条请求时，默认 OkHttp 连接池的新会话确实被拖住；`AsrAuthRequestTest.nextAuthorizationDoesNotWaitOnPreviousIdleSocket` 在原配置下失败。此项测试不使用设备凭证，也不录音。
- 修复候选将鉴权 HTTP 客户端的闲置连接数设为 0，每次完整鉴权请求建立新 TCP 连接。仍逐次鉴权，鉴权失败仍不得连接 WebSocket 或开启麦克风。设备上对启动耗时与识别功能的效果待新候选安装后验证。

*文档版本：2026-09，按讯飞 ASR 协议与通用 Android 集成经验整理，面向跨项目复用。*
