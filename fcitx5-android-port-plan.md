# fcitx5-android 移植到 V900 平板计划

<a id="etoe-1415-304"></a>

## 2026-12-15 ETOE 1.4.15（304）内测包

- `gradle.properties` 的 `buildVersionName` 与 `build-logic/convention/src/main/kotlin/Versions.kt` 的 `baseVersionName` 均为 `1.4.15`。沿用 `baseVersionCode * 10 + abiId`，本版 arm64 使用 `30 * 10 + 4 = 304`，x86 与 x86_64 分别预留 305、306。本批只构建 arm64。复核时以最终 APK 清单为准。
- 沿用 R10 隔离环境，在 `fcitx5-android/` 运行 `./scripts/assemble-release-local.sh --offline --max-workers=4 --console=plain`。恢复 `KeyView.kt` 后重新核对 65 项构建输入，使用重建产物。通过 `aapt2 dump badging` 确认包名 `com.newlink.etoe.eboard`、版本 1.4.15、版本码 304 和 `arm64-v8a`。用 `dexdump -d` 检查最终 DEX，`ImageKeyView` 直接使用 `Enter`，`InputView` 保留桌面无障碍资源引用。
- 内测包为 `release-output/etoe-1.4.15-304/ETOE-KBoard-1.4.15+304-arm64-v8a-internal-release.apk`，60,838,719 字节，SHA-256 为 `6378b488ec16594e5e5d2221582af8167285ab597d8d71a3e94f481535b39b9f`。唯一平台签名、v1/v2 及 `zipalign -c -P 16 4` 均通过。同批普通包的 955 个非签名文件逐项一致，内测包额外含原授权文件。435 个保留的可译字符串均覆盖 12 种语言，11 份应用 MO 与 R10 一致。仅限受控内测，不入库，未装机。

<a id="etoe-r10-20261215"></a>

## 2026-12-15 ETOE R10 内测包与原生翻译刷新

- 在 R9 的隔离构建目录核对 63 项输入，执行 `./scripts/assemble-release-local.sh --offline --max-workers=4 --console=plain`。本地受控内测包为 `release-output/etoe-12lang-asr-20261215/ETOE-KBoard-1.4.14-303-12lang-asr-r10-arm64-internal-release.apk`，60,838,719 字节，SHA-256 为 `a96e804b3eeebf93d28c3f7ccd9f4060c0bde7d02db2327409a7988afe6cfb36`。包名、ABI 和版本号沿用 R9，以哈希区分。同批普通 Release 的 955 个非签名文件与内测包内容一致，内测包额外包含一个授权文件，限受控分发，禁止入库。
- `apksigner verify --verbose --print-certs "$APK"` 确认唯一平台签名、v1 和 v2 通过，`zipalign -c -P 16 4 "$APK"` 通过。使用 `adb -s "$SERIAL" install -r "$APK"` 后重启应用，已核对生效的 `base.apk` 哈希。未清除数据或改写系统分区。
- 进程内重新启动引擎时，Fcitx 会跳过同名翻译域的重复注册。仅引用预编译 libintl-lite 头文件，复用 `libFcitx5Utils.so` 导出的接口。旧引擎退出并设置新语言环境后，在创建新实例前按域关闭并重新绑定语言包，同时与 Java 直接查译文的入口互斥。切回英文也要释放旧目录。验证时应保持应用进程号不变，冷启动会掩盖缓存问题。
- `aapt2 dump resources "$APK"` 确认打包保留的 435 个可译字符串均有 12 种语言，通用语音错误及麦克风开始、停止共 36 个值与源文件一致。11 份非英语应用 MO 文件头和 GNU gettext 解析通过。本地同目录 `advanced-en.png`、`advanced-ja.png`、`advanced-restored.png` 和 `mic-ui.txt` 保存本轮实机核验结果。

<a id="etoe-r9-20261214"></a>

## 2026-12-14 ETOE R9 十二语种设置与听写内测包

- 沿用下节的隔离 Linux 构建环境和原生依赖。校验 59 项输入文件，在 `fcitx5-android/` 执行 `./scripts/assemble-release-local.sh --offline --max-workers=4 --console=plain`。受控签名流程仅对本次内部批次加入已授权语音资源。与普通 Release 逐项比较，955 个非签名文件内容一致，额外一个内部授权文件。不要把包或授权文件提交到 Git 或公开分发。
- `com.newlink.etoe.eboard`，`arm64-v8a`，1.4.14（303）。本机产物为 `release-output/etoe-12lang-asr-20261214/ETOE-KBoard-1.4.14-303-12lang-asr-r9-arm64-internal-release.apk`，60,834,623 字节。SHA-256 为 `692cc5e5bb7c8df6e0987cf8e717141b57b752325b5991e42ff6615c0cf52093`。版本号相同的多次构建须按哈希辨别。
- 使用 `apksigner verify --verbose --print-certs "$APK"` 校验，仅一个签名者，证书与下节平台指纹一致，v1 和 v2 均通过。`zipalign -c -P 16 4 "$APK"` 通过。按下节命令使用 `adb install -r` 覆盖原应用，重启进程后核对实际生效的 `base.apk`，哈希一致。系统预装分区未修改，未清除用户数据。
- 上游 CMake 在配置阶段枚举 PO。仅新增 PO 时增量编译可能遗漏新语言，R6 曾缺少意、法、葡、阿四种译文。将 `app/src/main/cpp/po/LINGUAS` 加入 `CMAKE_CONFIGURE_DEPENDS`，增加语种时同步更新清单。通过 `aapt2 dump resources "$APK"` 检查实际输出，并在包内确认 11 份非英语 `fcitx5-android.mo` 的魔数为 `de 12 04 95`。使用 GNU gettext 逐条核对设置标签，英语沿用原文。自带引擎还需在加载插件前使用应用的实际 locale 目录注册各自的翻译域。
- 日语系统实机截图位于本地同级 `pad-ui/r9-*.png`。R9 核对 12 个地区码和听写提示，独立编辑器记录最终提交长度，未将预编辑算作最终结果。设备端测试工具与临时样音均已移除。

<a id="etoe-12lang-20261212"></a>

## 2026-12-12 ETOE 多语言键盘构建与覆盖验证

### 原生依赖

本版把日语、韩语和注音引擎编入主 APK。首次隔离构建只准备了 `lib/` 下的子模块，并设置了 `KEMI_SUBMODULES_READY=1`。初始化因此被跳过，Anthy 和 Chewing 在 CMake 的 `add_subdirectory` 阶段找不到 `CMakeLists.txt`。即使不单独构建插件 APK，内置引擎也需要 `fcitx5-android/plugin/` 下的源码。

常规检出让 `scripts/setup-local-native-deps.sh` 完成递归初始化即可。使用预置依赖的隔离目录时，从根仓库核对以下模块及其嵌套依赖，另保留原有的核心库依赖。仅在源码齐备时设置 `KEMI_SUBMODULES_READY=1`。复现本版时使用下表版本，后续版本以目标提交锁定的子模块为准。

| 相对 `fcitx5-android/plugin/` 的路径 | 本版提交 |
| --- | --- |
| `anthy/src/main/cpp/anthy-cmake` | `627b94e` |
| `anthy/src/main/cpp/anthy-cmake/anthy-unicode` | `44a1649` |
| `anthy/src/main/cpp/fcitx5-anthy` | `84bf037` |
| `chewing/src/main/cpp/fcitx5-chewing` | `ff8c71a` |
| `hangul/src/main/cpp/fcitx5-hangul` | `487cd25` |

### 构建、验签和装机

在已准备 SDK、NDK、离线缓存和私有签名环境的 Linux 构建机上，从 `fcitx5-android/` 执行以下命令。本次使用常规 Release 配置，未传入内部批次语音授权资源。

```bash
./scripts/assemble-release-local.sh --offline --max-workers=4 --console=plain
apksigner verify --verbose --print-certs build/kboard.apk
sha256sum build/kboard.apk
```

验签确认仅一个签名者，v1、v2 均通过，平台证书 SHA-256 为 `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`。核对包名 `com.newlink.etoe.eboard`、版本 `1.4.14`（303）及 `arm64-v8a` 后再覆盖安装。在装机主机设置 `DEVICE` 为目标 ADB 序列号、`APK` 为已验签文件路径。

```bash
adb -s "$DEVICE" install -r "$APK"
adb -s "$DEVICE" shell am force-stop com.newlink.etoe.eboard
adb -s "$DEVICE" shell am start -W -n com.newlink.etoe.eboard/org.fcitx.fcitx5.android.ui.main.MainActivity
adb -s "$DEVICE" shell settings get secure default_input_method
adb -s "$DEVICE" shell pm path com.newlink.etoe.eboard
```

用 `adb -s "$DEVICE" shell sha256sum` 加上最后一条命令返回的 `base.apk` 路径，去掉 `package:` 前缀。两次构建沿用同一版本号，需通过文件哈希识别实测包。哈希对应当时的签名产物，重新构建时应与本次安装源文件比对。

| 验证包 | 字节数 | APK SHA-256 |
| --- | ---: | --- |
| R2 双屏选择修复 | 60,558,012 | `4e7d71eabbb0496ae03d7ff395faf3728f590b68b54a6d3ef27c293f129d1b9d` |
| R3 语言名称对齐，最终装机包 | 60,558,038 | `5918401162a6b1957ec9c3bd27987a826a8c1db32ec8a1608f00a9f39f743dfc` |

R3 比 12 月 11 日数字键盘包增加 9,715 字节。两次设备回读哈希均与对应安装包一致。最终本地文件为 `release-output/etoe-12lang-20261212/ETOE-KBoard-1.4.14-303-12lang-r3-arm64-release.apk`。同目录 `pad-ui/r2-*` 记录三种模式及跨屏输入，`pad-ui/r3-before.png`、`r3-ready.png`、`r3-picker.png` 和 `r3-arabic.png` 记录对齐前后、切换弹窗及阿拉伯语输入。APK、构建清单和截图均为本地验证材料，不随源码提交。

## 2026-12-10 ETOE 海外听写构建与安装

**构建内部批次包前，须向负责语音授权的内部人员申请 `WF_SECRET_KEY`。密钥原值、`wf.key` 文件和含密钥的 APK 均不得提交到 Git。**

获批后，在仓库外的私有临时目录创建 `internal-asr/wf.key`，写入密钥的 UTF-8 原值，无 BOM 或换行。向 `:app:assembleRelease` 传入 `-PkboardBatchAsrAssetsDir=<私有临时目录>`，该参数只接收目录路径。常规构建省略该属性。持有批次 APK 的人可以提取其中的共享密钥，因此仅限已授权批次内部分发。受控签名流水线也可在最终签名前向通用产物加入同路径资源，再执行 zipalign、平台签名和验签，以避免真实值进入 Gradle 中间产物。

在准备好本分支原生依赖的 Linux 环境，从 `fcitx5-android/` 运行 `./scripts/assemble-release-local.sh --max-workers=4`。签名环境从私有凭据库加载。本次在 196 的隔离目录用同一原生工具链执行 `:app:assembleRelease`。Anthy 构建需要 `anthy-cmake` 的嵌套 `anthy-unicode` 源码，父模块锁定为 `627b94e`，嵌套模块为 `44a1649`。海外 AAR 附带的 consumer rules 为空，release R8 需要 SparkChain keep 规则及 Gson 注解依赖。

四语种内部验证使用 `:app:assembleDebug :app:assembleDebugAndroidTest`，测试资源位置见仓库根目录 `iflytek_asr_interface_doc.md`。在 system UID 目标机运行前，对 app 和 instrumentation APK 使用项目平台签名并逐个验签。安装使用 `adb -s <设备> install -r <APK>`；若流式安装只返回空错误，可先 push 到 `/data/local/tmp/`，再执行 `adb -s <设备> shell pm install -r <设备端APK>`，成功后移除临时副本。四语种文件验收入口为 `adb -s <设备> shell am instrument -w -e class org.fcitx.fcitx5.android.input.voice.MsftAsrTest#fourLanguageRecordings com.newlink.etoe.eboard.test/androidx.test.runner.AndroidJUnitRunner`。

## 近期构建补充：2026-10-09

- 物理键盘修复测试包的独立 WSL 目录为 `/root/kboard-hardware-key-test-20261009`；基线 main `41cbe8d4a` 加未提交修复，不是干净的正式发布提交。复用 `/opt/android-sdk` 和 JDK 17，签名口令由已有私密文件注入环境，不能输出或归档口令。
- WSL 原生构建应使用 Linux 工具路径：`PATH="$JAVA_HOME/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"`，再前置本项目 gettext 路径。本轮继承 Windows PATH 时，多次观察到 CMake 等待 `p9_client_rpc`；限定路径并复用缓存后，原生配置不再出现此前的长时间等待。不要修改 NDK 头文件或 CMake 查找模块绕过此问题。
- 根仓库及必要内置引擎用本地 Git 对象准备独立检出；仅克隆主 APK 所需库及其递归子模块。独立语言插件不在本次编译范围；使用 `KEMI_SUBMODULES_READY=1` 前已准备固定版本的内置库，标准 native bootstrap 补丁仍正常应用。共享 Git 对象仍依赖原构建仓库，不能随意删除其对象目录。
- Windows→WSL 传递补丁时须明确换行转换，核对源码哈希；不能把 Windows CRLF 的整文件重写误认为业务修改。已有目录若 `.git` 是文件，表示 linked worktree，不能直接复制该文件到新目录复用索引。
- 本轮完整 lint 曾发现远端 InputView 状态栏 API 兼容错误，已修复后重新验证；最终 107 项 JVM 测试通过、完整 lint 0 错误（161 警告）、平台签名及安装回读验证通过。构建脚本与中断/失败/最终日志保存在 `diagnostics/hardware-keyboard-16.85-20261009/`。这是 16.85 用户验收用测试候选，不代表正式发布门禁完成。

---

> 日期: 2026-07-23
> 目标设备: V900 双屏平板 (192.168.3.46:5555)

---

## 1. 目标设备信息

| 项目 | 实测值 |
|------|--------|
| **芯片平台** | V900，HiSilicon hi3781v730 |
| **CPU** | 8核 Cortex-A73 (CPU part 0xd09) |
| **GPU** | Mali-G52, OpenGL ES 3.2 |
| **Android** | 12 (API 31)，userdebug 版本 |
| **构建指纹** | huanglong/hi3781v730_tablet/hi3781v730:12/SP1A.210812.016/eng.yance.20260722.222148:userdebug/dev-keys |
| **RAM** | ~5.6 GB (MemTotal: 5745828 kB) |
| **存储** | 106GB，可用 102GB |
| **ABI** | arm64-v8a |
| **Kernel** | aarch64 |
| **主屏 (Display 0)** | 1920×1280, dpi 320, 内置屏幕 |
| **副屏 (Display 2)** | 1920×1280, dpi 320, HDMI 外接 |
| **当前输入法** | Google Latin IME (AOSP 原生键盘) |

---

## 2. 移植方案

### 第一阶段：源码获取与环境准备

1. Clone fcitx5-android 主仓库
2. Clone 插件仓库（拼音等输入模块）
3. 确认 NDK/CMake 工具链
4. 分析构建依赖

### 第二阶段：适配编译

1. 配置 arm64-v8a 交叉编译
2. 设置 minSdk=31, targetSdk=34
3. 处理平台兼容性问题
4. 编译 APK

### 第三阶段：签名部署

1. 使用 debug.keystore 或 AOSP 平台密钥签名
2. adb install 到平板
3. 启用输入法

### 第四阶段：验证测试

1. 双屏输入法弹出测试
2. 拼音/英文输入功能测试
3. 横屏布局适配验证

---

## 3. 关键风险点

- fcitx5-android 当前 minSdk 可能高于 31，需要降级适配
- NDK 版本兼容性
- 双屏场景下 IME window 弹出位置
- Hisilicon 芯片可能有 GPU 渲染兼容问题（键盘 UI）

---

## 5. 执行记录 (2026-07-23)

### 5.1 构建环境准备

| 依赖 | 状态 | 备注 |
|------|:----:|------|
| JDK 17 | ✅ | Temurin-17.0.19 |
| Android SDK 36 | ✅ | 已通过 sdkmanager 安装 |
| NDK 28.0.13004108 | ✅ | 已安装 |
| CMake 3.31.6 | ✅ | Android SDK 自带 |
| Build-tools 36.1.0 | ✅ | 已安装 |
| Gradle 9.4.1 | ✅ | wrapper 自动下载 |
| ECM 6.14.0 | ✅ | 手动编译安装到 /tmp/ecm-install |
| gettext (msgmerge/msgfmt) | ✅ | 必须生成有效 GNU MO；项目内 `compile_mo.py` 可作为无系统 gettext 时的后备实现 |

### 5.2 网络环境

- 系统代理: 127.0.0.1:7897 (Clash)
- Git 克隆: 需要通过代理，需设置 `http.sslVerify=false`
- Gradle 依赖: 通过 `gradle.properties` 配置 JVM 代理参数
- GitHub SSH: 可用 (`git@github.com`)

### 5.3 关键问题及解决

| 问题 | 解决方案 |
|------|---------|
| Gradle Plugin Portal 找不到 Kotlin 插件 | build-logic/settings.gradle.kts 添加 mavenCentral() 到 pluginManagement |
| git clone 超时 | 配置 http.proxy + http.sslVerify=false |
| 缺少 ECM | 下载源码，用 Android SDK cmake 编译安装 |
| 缺少 gettext | 优先安装 GNU gettext；后备包装器必须将 PO 编译为二进制 MO，禁止直接复制改名 |
| libime 缺少 kenlm 子模块 | `git submodule update --init --recursive` |
| fcitx5 缺少 yoga 子模块 | 同上 |
| Maven 依赖下载 TLS 错误 | gradle.properties 添加 JVM 代理参数 |

### 5.4 构建命令

```bash
cd /Users/newlink/kemi/kboard/fcitx5-android
export ECM_DIR=/tmp/ecm/install/share/ECM/cmake
export PATH="/tmp/gettext-install/bin:$PATH"
./gradlew :app:assembleDebug
```

### 5.5 APK 信息

- 路径: `app/build/outputs/apk/debug/org.fcitx.fcitx5.android-0eb0e06-arm64-v8a-debug.apk`
- 大小: 57MB
- 包名 (debug): `org.fcitx.fcitx5.android.debug`
- IME Service: `org.fcitx.fcitx5.android.input.FcitxInputMethodService`

### 5.6 部署命令

```bash
# 安装
adb -s 192.168.3.46:5555 install -r <apk>

# 启用输入法
adb shell ime enable org.fcitx.fcitx5.android.debug/org.fcitx.fcitx5.android.input.FcitxInputMethodService

# 设为默认
adb shell ime set org.fcitx.fcitx5.android.debug/org.fcitx.fcitx5.android.input.FcitxInputMethodService

# 启动配置界面
adb shell monkey -p org.fcitx.fcitx5.android.debug -c android.intent.category.LAUNCHER 1
```

### 5.7 部署状态

- ✅ APK 编译成功
- ✅ 安装到平板 (192.168.3.46)
- ✅ 输入法已启用
- ✅ 已设为默认输入法
- ✅ 应用正常运行（PID 8900, FcitxApplication 初始化成功）
- ⏳ 待测试: 实际输入功能、拼音输入、双屏适配

### 5.8 Fcitx 动态配置中文失效闭环（2026-07-26）

#### 现象

- Android 系统语言为 `zh-CN`。
- 设置首页的 Android 字符串正常显示中文。
- 点击“全局选项”后，`Hotkey`、`Behavior`、`Reset state on Focus In` 等 Fcitx 动态配置全部显示英文。

#### 排除项

```bash
adb shell getprop persist.sys.locale
adb logcat -d | grep -A5 "Starting fcitx with"
```

实测系统为 `zh-CN`，Fcitx 启动参数为 `locale=zh_CN:zh`，因此不是系统 Locale 或 Java 资源匹配问题。

#### 根因

旧的本地 `msgfmt` 占位脚本只执行 PO 文件复制，导致输出文件虽命名为 `.mo`，内容仍是文本：

```bash
xxd -l 16 app/src/main/assets/usr/share/locale/zh_CN/LC_MESSAGES/fcitx5.mo
# 错误文件以 23 20 开头，即文本 "# "
```

Fcitx 的 libintl 无法加载这种伪 MO，于是回退到源码中的英文。Android 界面资源和 Fcitx gettext 是两条独立本地化链路。

#### 修复

- `scripts/compile_mo.py` 负责将 PO 编译为 little-endian GNU MO。
- `scripts/setup-local-native-deps.sh` 的 `msgfmt` 包装器在普通 PO 编译场景调用该脚本。
- 删除旧生成的 `.mo` 后重新执行 `:app:assembleDebug`，避免 Gradle/Ninja 复用错误产物。

#### 判定标准

```bash
xxd -l 8 app/src/main/assets/usr/share/locale/zh_CN/LC_MESSAGES/fcitx5.mo
# 正确 little-endian GNU MO 魔数：de12 0495

python3 - <<'PY'
import gettext
path = "app/src/main/assets/usr/share/locale/zh_CN/LC_MESSAGES/fcitx5.mo"
with open(path, "rb") as stream:
	translations = gettext.GNUTranslations(stream)
print(translations.gettext("Hotkey"))
print(translations.gettext("Behavior"))
PY
# 期望：快捷键、行为
```

最终还需安装 APK、强制停止进程、重新启动，并用 UI dump 或截图确认动态配置页已显示中文。仅检查 `strings.xml` 或构建成功不足以证明修复有效。

### 5.9 中文快速输入响应优化（2026-08-11）

#### 目标与基线

目标设备为 `192.168.3.62:5555`（Android 12、arm64-v8a、Display 0 + HDMI Display 2）。基线在拼音模式连续输入：

```text
zhonghuarenmingongheguo
```

共注入 23 键。按键注入结束后，最终首选“中华人民共和国”仍滞后约 2.04 秒；该轮产生 23 次 InputPanel 和 23 次 CandidateList 热事件。短前缀的候选规模尤其异常：

| 输入 | native 候选总量 | Android 首次消费量 |
|------|----------------:|-------------------:|
| `z` | 2638 | 最多 16 |
| `zh` | 1858 | 最多 16 |
| 完整测试串 | 94 | 最多 16 |

因此，卡顿不是 RecyclerView 单点问题，而是每次按键都在串行 `fcitx-main` 线程完成大候选集合的生成、排序、去重、C++ 对象包装、JNI 事件构造和 Kotlin 分发。

#### 热路径

```text
CommonKeyActionListener
  -> FcitxInputMethodService.postFcitxJob()
  -> FcitxDispatcher（单线程 fcitx-main）
  -> sendKeyToFcitxString()
  -> PinyinEngine::keyEvent()
  -> PinyinContext::update()
  -> PinyinEngine::updateUI()
  -> AndroidFrontend::updateInputPanel()/getCandidates()
  -> Fcitx.JNI.handleFcitxEvent()
  -> SharedFlow / Candidate RecyclerView
```

关键源码：

- Kotlin/JNI 事件入口：`fcitx5-android/app/src/main/java/org/fcitx/fcitx5/android/core/Fcitx.kt`
- Android native frontend：`fcitx5-android/app/src/main/cpp/androidfrontend/androidfrontend.cpp`
- Fcitx Pinyin UI 包装：`fcitx5-android/lib/fcitx5-chinese-addons/src/main/cpp/fcitx5-chinese-addons/im/pinyin/pinyin.cpp`
- libime 候选生成与排序：`fcitx5-android/lib/libime/src/main/cpp/libime/src/libime/pinyin/pinyincontext.cpp`
- libime Android 候选补丁：`fcitx5-android/patches/libime-android-pinyin-fastpath.patch`
- Fcitx Pinyin Android decoder 补丁：`fcitx5-android/patches/fcitx5-chinese-addons-android-decoder-frontier.patch`

#### 第一阶段：移除默认热事件字符串格式化

原 JNI 回调无条件执行：

```kotlin
Timber.d("Handling $event")
```

字符串模板会立即调用 `FcitxEvent.toString()`。CandidateList/InputPanel 事件包含预编辑文本、动作和候选内容，该工作发生在 `fcitx-main`，会直接阻塞后续按键。

修复方法：

1. 增加 `@Volatile verboseEventLog`，保证设置线程和 native 回调线程之间可见。
2. `start()` 和 `setLogRule()` 统一通过 `configureLogging(verbose)` 同步 Java 事件日志与 native log stream。
3. 默认不构造事件字符串；只有开发者明确开启详细日志时才执行完整 `Timber.d`。

该修改不改变候选生成、排序、学习或提交行为。实测默认模式下同一轮输入的 `fcitx-main Handling ...` 日志由 46 条降为 0；开启详细日志后仍可恢复诊断能力。

#### 第二阶段：Android 候选 top-256 部分排序

仅优化日志仍不能解决 native 大候选集合。`PinyinContext::update()` 原来对 `beginSize` 之后的全部 `SentenceResult` 执行：

```cpp
std::sort(candidateBegin, candidates.end(), std::greater<>());
```

随后 Fcitx Pinyin 层会遍历全部结果，生成 `PinyinCandidateWord`、去重表、注释和符号候选；但 Android frontend 初次最多只封送 16 项。

Android 专用策略：

1. 保留 decoder 产生的 n-best 前缀（`[0, beginSize)`），不改变首选句来源。
2. 候选后缀不超过 256 项时继续使用原全量排序。
3. 超过 256 项时使用 `std::partial_sort` 选出分数最高的 256 项，并删除尾部低分项。
4. 后续原有去重、`wordCandidateLimit`、候选包装和分页逻辑保持不变。
5. 代码受 `#if defined(__ANDROID__)` 限定，桌面和其他平台仍使用原算法。

伪代码：

```cpp
if (candidateCount > 256) {
    partial_sort(candidateBegin, candidateBegin + 256, candidateEnd, greater);
    erase(candidateBegin + 256, candidateEnd);
} else {
    sort(candidateBegin, candidateEnd, greater);
}
```

选择 256 而不是直接截成 16 的原因：

- 首屏仍只消费 16 项，能覆盖实际可见候选。
- 保留足够的展开和分页候选，降低罕见字被过早丢弃的风险。
- `partial_sort` 按原分数选 top-N，不是按生成顺序粗暴截断。
- 完整测试串只有 94 项，不触发裁剪，因此“中华人民共和国”等长句候选集合保持原样。

该阶段减少的是数千候选的全量排序以及后续大部分去重/包装开销，但仍会先构造全部 `SentenceResult`，因此只是中间版本。

#### 第三阶段：生成期有界堆与移动端 decoder frontier

再次逐键计时后确认，top-256 部分排序仍有两个问题：

1. `latticeNode.toSentenceResult()` 会沿完整 lattice 路径创建数组，旧实现仍对数千节点全部执行，再在排序后丢弃。
2. decoder 默认使用桌面参数 `beamSize=20`、`frameSize=40`；长拼音后半段单键可达到 137–359 ms，连续触控会在 `fcitx-main` 形成明显积压。

最终 Android 专用策略如下：

1. 候选枚举阶段维护容量 256 的最小堆，先用 `latticeNode.score() + adjust` 与堆顶比较。
2. 分数无法进入 top-256 的节点不调用 `toSentenceResult()`，从源头避免路径遍历和对象分配。
3. 保留 decoder 产生的 n-best 句子前缀，256 项排序、原去重、学习、分页及提交逻辑继续使用原实现。
4. Fcitx Pinyin 在 Android 构造时将 decoder frontier 设为 `beamSize=8`、`frameSize=16`；`nbest`、词频模型和分数公式不变。
5. 两项修改均受 `#if defined(__ANDROID__)` 约束，桌面及其他平台保持上游默认行为。
6. 两个上游 gitlink 的修改分别保存为根仓库 patch，由 `setup-local-native-deps.sh` 逐项幂等校验和应用。

固定容量堆的核心判断为：

```cpp
const auto score = latticeNode.score() + adjust;
if (heap.size() == 256 && score <= heap.front().score()) {
    return; // 不构造 SentenceResult
}
```

设备端回归测试 `FcitxTest.testPinyinFastPathCandidateQuality` 显式创建并聚焦 Android input context、激活拼音、预热一次模型，然后同步走 `Fcitx.sendKey -> native Pinyin -> getCandidates`。这避免 Display 2 上 ADB 合成触控不能可靠点击 IME 键位的问题，同时仍覆盖实际 native/JNI 候选热路径。

`192.168.3.62` 的同口径结果：

| 版本 | `zhonghuarenmingongheguo` 23 键 |
|------|-----------------------------------------:|
| 生成期有界堆，decoder 20/40 | 2312.87 ms |
| 有界堆，decoder 10/20 | 1219.89 ms |
| 有界堆，decoder 8/16 | 1087.12–1106.88 ms |

8/16 相比 20/40 缩短约 52%。扩展回归集覆盖“你好世界、中华人民共和国、北京、上海、中国、我爱北京、今天天气很好”；期望词均在前 16 项，其中“中华人民共和国”以及后五组实际首选保持正确。冷进程第一次访问某些首字母仍可能触发约 1 秒的字典/模型缓存成本，该成本不应与稳定连续输入耗时混为一谈，后续可单独评估后台预热，避免把卡顿简单转移到键盘启动阶段。

#### 历史性能测试口径（Debug，仅供早期基准）

> 本节保留第三阶段性能基准的复现方法，不是当前交付流程。自 2026-08-17 起，设备安装、正式验收和用户交付只允许 Release；不得把 Debug APK 安装到 `.62`、`.63` 或用户手机。

从 `fcitx5-android/` 执行：

```bash
./scripts/assemble-debug-local.sh
```

不要假定 APK 含固定 Git 哈希，应从 `app/build/outputs/apk/debug/` 查找实际 arm64-v8a 产物。验证必须包含：

1. `adb install -r` 安装新 APK，并确认目标包进程已重启。
2. 主屏输入完整测试串，确认首选仍为“中华人民共和国”。
3. 输入 `z`、`zh` 和完整测试串，记录 CandidateList 总量与最后一次候选事件时间。
4. Display 2 聚焦真实输入框，确认 `mCurTokenDisplayId=2`、`mInputShown=true`。
5. 使用真实副屏触控执行快速连打；该 ROM 的 `adb shell input -d 2 tap` 对 IME 键位只产生按压视觉态，不能代替整句触控计时。
6. 过滤 `FATAL EXCEPTION`、`AndroidRuntime` 及 Fcitx native 错误。

可重复的设备端热路径测试：

```bash
./scripts/assemble-debug-local.sh :app:assembleDebugAndroidTest
adb -s 192.168.3.62:5555 install -r app/build/outputs/apk/debug/*arm64-v8a-debug.apk
adb -s 192.168.3.62:5555 install -r app/build/outputs/apk/androidTest/debug/*debug-androidTest.apk
adb -s 192.168.3.62:5555 shell am instrument -w -r \
  -e class 'org.fcitx.fcitx5.android.FcitxTest#testPinyinFastPathCandidateQuality' \
  org.fcitx.fcitx5.android.debug.test/androidx.test.runner.AndroidJUnitRunner
```

当前验证状态：第三阶段已完成 arm64 NDK/Debug 构建、`192.168.3.62` 覆盖安装和设备端七组候选回归；测试返回 `OK (1 test)`，过滤日志无输入法相关崩溃。Display 2 浏览器输入框确认 `mCurTokenDisplayId=2`、`mInputShown=true`、`mIsInputViewShown=true`。正式 Release `b97ee4b1` 已安装到 `192.168.3.63`，正式服务已启用并设为默认。为避免触发该 ROM 已确认的侧载包清理，本轮正式安装后不再启动定制双屏浏览器。

#### 签名核验

本轮 debug APK 与仓库现有 Release APK 的实际证书相同：

```text
DN: CN=Android Debug, O=Android, C=US
SHA-256: fc84f538928007fb20d1ee43b8fb6bde465708c694b86fdd6a012fef19e2d5aa
```

该证书不是 AOSP platform 证书。签名应以 `apksigner verify --print-certs <apk>` 的实际输出为准，不应依据旧文档名称推断。

#### 子模块集成注意事项

`libime` 与 `fcitx5-chinese-addons` 指向上游 gitlink，不能把只存在本机的子模块提交写入根仓库 gitlink，否则 GitHub 上的项目无法克隆该提交。项目采用根仓库跟踪补丁的方式交付：

- 候选有界堆保存在 `patches/libime-android-pinyin-fastpath.patch`。
- decoder frontier 保存在 `patches/fcitx5-chinese-addons-android-decoder-frontier.patch`。
- `scripts/setup-local-native-deps.sh` 在子模块初始化后逐项执行 `git apply --check` 并应用补丁。
- 脚本用反向检查识别“已经应用”，重复执行不会二次修改。
- 新机器仍从官方 libime gitlink 获取源码，再自动应用 KBoard 补丁，发布构建可复现。

执行本地构建后工作树会显示：

```text
m fcitx5-android/lib/libime/src/main/cpp/libime
m fcitx5-android/lib/fcitx5-chinese-addons/src/main/cpp/fcitx5-chinese-addons
```

这是补丁已应用到子模块工作树的预期状态，不应暂存 gitlink。正式提交只包含根仓库中的补丁、应用脚本、Kotlin 修改与文档；生成目录 `lib/fcitx5/src/main/cpp/prebuilt` 同样不能纳入版本控制。

### V900 Android 12 候选标识、异常连键与 D0/D2 切屏（2026-08-17）

#### 候选视觉状态

- “直命中”不是简单的 `position == 0`，还必须存在活动组合态。软键盘同时跟踪 `ClientPreeditEvent` 与 `InputPanelEvent` 的 `preedit`、`auxUp`、`auxDown`；组合态结束后仍保留的候选属于联想，不着色。
- 软件候选栏使用 `AutoScaleTextView`。该控件的 `onDraw()` 调用 `drawText(text.toString(), ...)`，颜色 Span 不参与绘制；改变候选颜色必须调用 `setTextColor()` 更新 `currentTextColor`。
- 硬件键盘浮动候选使用普通 `TextView`，可通过 Span 单独设置候选正文颜色。两条 UI 路径必须一起验证。
- 全局水族键盘使用固定深色背景，不能直接沿用浅色主题的深色 `candidateTextColor`。`529adb53` 在进入全局模式时只对横向候选正文/注释启用白色覆盖，首个活动组合态仍为 `#4285F4`；退出全局模式时清空覆盖，普通键盘、展开候选页和自定义主题不受影响。若截图中只有首项蓝色可见，先检查其余候选是否以低对比深色实际存在，不要误判为引擎只返回一个。

候选“只显示首项”的排查顺序：

1. 先看截图中是否仍有候选分隔线或暗色字形；有则优先检查前景色/背景色对比度。
2. 再核对 `CandidateListEvent.Data.candidates.size`、`total` 和 `HorizontalCandidateViewAdapter.itemCount`；三者确认是否属于数据截断。
3. 若数据完整但模式切换后颜色没变，检查 `CandidateViewHolder` 是否把颜色覆盖纳入缓存差异条件。只调用 `notifyDataSetChanged()` 不足以保证自定义 Holder 绘制更新，因为 Holder 可能因候选对象与 direct-hit 状态相同而跳过重绘。
4. `AutoScaleTextView` 的自定义 Canvas 绘制会把 Spannable 扁平为字符串，必须更新真实 `currentTextColor`；只增加颜色 Span 在该路径无效。
5. 回归必须覆盖“普通输入候选”“全局输入候选”“选择首项后的联想”“带 comment 候选”“普通/全局来回切换”五种状态，不能只看首次输入的一张截图。

`529adb53` 的模式隔离路径为：

```text
KeyboardWindow.notifyBarLayoutChanged()
  -> InputView.setDesktopKeyboardMode(enabled)
  -> KawaiiBarComponent.setDesktopKeyboardMode(enabled)
  -> HorizontalCandidateComponent.setDesktopKeyboardMode(enabled)
  -> HorizontalCandidateViewAdapter.setCandidateColorOverride(...)
  -> CandidateViewHolder.update(...颜色状态...)
  -> CandidateItemUi.updateCandidate() / AutoScaleTextView.setTextColor()
```

这个链路只处理表现层。严禁为了修复对比度去修改 native 候选上限、拼音预测数量、排序或提交逻辑；否则会把纯视觉缺陷扩大成输入行为变化。

#### 物理键盘去毛刺

- 过滤维度为 `(deviceId, keyCode)`，只处理真实物理设备的可打印键；虚拟键、`FLAG_VIRTUAL_HARD_KEY`、修饰键和控制键不进入过滤。
- 当上一可打印键已经释放、另一可打印键在 `[0, 12ms)` 内按下时，丢弃该按下以及同键对应的释放。负间隔表示真实按键重叠，不能丢弃；`repeatCount > 0` 也必须保留。
- 每次 `onStartInput()` 清空状态，避免跨编辑器残留。日志只记录实际被丢弃的异常按下，不在正常按键热路径输出。

#### 厂商双屏协议与 token 中继

V900 系统包 `com.newlink.device.ime` 暴露受控广播：

```text
action: com.newlink.action.SET_DISPLAY_IME_POLICY
package: com.newlink.device.ime
extras: display_id=2, mode=local|fallback
```

- `local` 对应 Display 2 本地 IME（D2），`fallback` 对应回退到默认显示屏（D0）。
- Android 12 仅在创建新 IME token 时应用该策略；`requestHideSelf()`/`forceShowSelf()` 会复用旧 token，不能迁移。
- KBoard 使用 ordered broadcast，等待厂商 receiver 应用策略后切到同包 `DisplaySwitchInputMethodService`。中继获得新 token 后立即调用 `switchInputMethod()` 返回主 `FcitxInputMethodService`，因此最终默认输入法仍是 KBoard。
- 中继必须在目标设备一次性启用：

```bash
adb -s 192.168.3.62:5555 shell ime enable \
  org.fcitx.fcitx5.android/.input.DisplaySwitchInputMethodService
adb -s 192.168.3.62:5555 shell ime set \
  org.fcitx.fcitx5.android/.input.FcitxInputMethodService
```

验收时分别点击 D2 与 D0 的切屏键，并检查：

```bash
adb -s 192.168.3.62:5555 shell settings get secure default_input_method
adb -s 192.168.3.62:5555 shell dumpsys window windows
```

期望默认输入法始终是主 KBoard，IME window 的 `mDisplayId` 按顺序为 2→0→2。中继 APK 组件由 `BIND_INPUT_METHOD` 权限保护，不创建输入视图，也不读取、提交或保存用户文本。

### 单仓库合并操作（2026-08-04）

原根项目与 `fcitx5-android/` 各有一套独立 Git 历史，无共同祖先。合并过程：

1. 将 `fcitx5-android` 提交树完整导入为根仓库的 `fcitx5-android/` 子目录：
   ```bash
   git rm -r --cached fcitx5-android
   git read-tree --prefix=fcitx5-android/ origin/main
   ```

2. 用无关历史合并保留源码提交 `3c62d79d` 作为第二父节点，不改变工作树：
   ```bash
   git merge --strategy=ours --allow-unrelated-histories --no-edit origin/main
   ```

3. 在根 `.gitmodules` 中为所有 gitlink 添加 `fcitx5-android/` 前缀路径映射，复制嵌套 `.gitmodules` 中的 URL 和 shallow 属性。

4. 将旧嵌套仓库的 `modules/` 子模块元数据迁移到根 `.git/modules/fcitx5-android/`，批量重写各 gitfile 指针和 `core.worktree`：
   ```bash
   # 记录映射
   while read -r gitfile; do
     worktree="${gitfile%/.git}"
     old_gitdir=$(git -C "$worktree" rev-parse --absolute-git-dir)
     printf '%s\t%s\n' "$worktree" "$old_gitdir"
   done < <(find fcitx5-android -type f -name .git)
   # 移动 modules 目录 → .git/modules/fcitx5-android/
   # 更新所有 gitfile 和 core.worktree 配置
   ```

5. 将旧嵌套 `.git` 移出工作树归档（`/Volumes/ORICO/kemi/.kboard-fcitx5-android.git-archive-20260804`），确保 `fcitx5-android/` 不再作为独立仓库。

6. 适配构建脚本：`setup-local-native-deps.sh` 的 `bootstrap_submodules()` 检测根仓库顶层 ≠ `$ROOT_DIR` 时，计算 `submodule_path` 并限定子模块操作范围（`-- fcitx5-android`）。

验证：
- `git -C fcitx5-android rev-parse --show-toplevel` 返回 `/Volumes/ORICO/kemi/kboard`
- `git submodule status --recursive` 无 `-U+` 前缀
- `./scripts/assemble-debug-local.sh` 构建成功

### V900 全键盘视觉比例（2026-08-17）

- 全键盘必须使用 `KeyboardWindow` 注入的活动主题，不得固定传入 `AMOLEDBlack`；`InputView.setDesktopKeyboardMode()` 中也不得再覆盖为纯黑背景。
- 六行桌面键盘不能使用不受限制的整屏 `matchParent`。高度以可用宽度、15 键单位和 6 行主键为基础计算，并限制在屏高 35%–72%，当前 V900 左右各保留 12dp；全键盘键帽使用 3dp 间距与 10dp 圆角，不能沿用普通三行键盘的 6dp 间距。
- 颜色职责保持一致：`keyboardColor` 为面板底色，`keyBackgroundColor` 为字符键，`altKeyBackgroundColor` 为功能键，`accentKeyBackgroundColor` 为激活态；候选直命中仍独立使用 `#4285F4`，不受本次视觉改版影响。
- 验收时必须同时观察空闲态、拼音候选态和修饰键选中态，并确认退出全键盘、语音、Ctrl+Space、方向键、D0/D2 切屏入口行为未改变。

### Release-only 发布、平台签名与远程回车（2026-08-17）

#### 当前发布口径

- 所有设备安装、交互验收和交付只使用 `org.fcitx.fcitx5.android` Release；Debug 包不得作为设备验证或交付产物。
- 从 `fcitx5-android/` 执行 `./scripts/assemble-release-local.sh`。签名参数通过本机环境变量注入，不把口令写入源码、脚本或文档。
- 不假定 APK 文件名。构建后从 `app/build/outputs/apk/release/` 读取实际的 `org.fcitx.fcitx5.android-<git>-arm64-v8a-release.apk`。
- 发布前必须用 `aapt dump badging` 核对包名、`versionCode`、`versionName` 和 ABI，再用 `apksigner verify --verbose --print-certs` 核对 v1/v2 签名。
- 当前正式签名为 AOSP Android 平台证书，SHA-256：`c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`。早期文档中的 `fc84f5...` 是另一把 Android Debug 证书，只适用于对应历史产物，不能再用于当前设备覆盖安装。
- 2026-08-17 当前安装到 `.63` 的正式版本为 `f6b7271c`；安装后首次启动或首次唤起 KBoard 会自动启用同包中继，默认输入法仍必须保持主 `FcitxInputMethodService`。

#### KBoard 实际正式签名输入（2026-08-24）

- KBoard 当前升级链使用 `/Users/newlink/kemi/keystore/debug.keystore`。`debug.keystore` 是历史文件名，不能据此判定为 Debug 身份；发布前必须核对 alias `androiddebugkey` 和证书 SHA-256 `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`。
- 密码只保存在私密 `/Users/newlink/kemi/priv/xtqx.md`，不得复制到本仓库、GitHub、构建日志或 APK 旁的校验文件。
- 从 `fcitx5-android/` 运行：
  ```bash
  SIGN_KEY_FILE=/Users/newlink/kemi/keystore/debug.keystore \
  SIGN_KEY_PWD='<从私密 xtqx.md 读取>' \
  SIGN_KEY_ALIAS=androiddebugkey \
  ./scripts/assemble-release-local.sh
  ```
- 构建后先执行 `apksigner verify --verbose --print-certs build/kboard.apk`，只有 v1/v2 成功且证书指纹与上面一致，才允许执行 `adb -s 192.168.3.63:5555 install -r build/kboard.apk`。不要安装 `*-release-unsigned.apk`，不要因应用使用系统能力就跳过签名。
- 2026-08-24 当前最终闭环：`versionName=529adb53`、`versionCode=112`、APK SHA-256 `35008f75e71616782fa8c657f752b502cd942444f4e6a4bd4d3c2430b86d07d7`，63 覆盖安装返回 `Success`。该包延续证书 SHA-256 `c8a2e9...92ab8`，不得改用未签名包或仅依据 keystore 文件名判断发布身份。
- 2026-08-24 新的 `bin` 正式发布基线为 KBoard `0.1.4`：源码/`versionName=207449fb`、arm64 `versionCode=122`、APK SHA-256 `67d93022042ed0ef9e36e900382753bdbfd5ca90290603bc917d9f6085d4644b`，文件名 `KEMI-0.1.4-122-207449fb-arm64-v8a-release.apk`。版本号遵守 `baseVersionCode*10+abiId`，不得把 arm64 的 112 直接改成 113。

#### `.63` Mali-G52 水族渲染验证（2026-08-21）

- `.63` 为 Android 12/API 31、arm64-v8a、Mali-G52、OpenGL ES 3.2，D0/D2 均为 1920×1280@60Hz；全局键盘内部水面限制到 1440 宽。
- Release 构建成功不代表 GLSL 可在目标驱动运行。Mali 编译器会拒绝保留标识符 `patch`，首版因此在 `KBoardAquarium` 日志中停止；改用 `koiPatch` 后程序正常链接。
- `f4da0687` Release 的 D0 实测内部 surface 为 1440×471，10 条鱼连续 29.3–29.9 FPS，未发生 EGL/GL 或应用崩溃。`ccbb58d7` 首次共享 `swimPhase` 时发生双重门控，`c8c710b0` 虽恢复速度但仍缺少左右胸鳍物理和群体行为，`027a4630` 建立了五层池塘代理。当前 `44fdc79e` 进一步把投喂急转、摆鳍、推力和到点制动闭环：左右胸鳍以固定鳍根做三维铰接形变，背对触点时张鳍制动并把尾鳍推力重定向为转身，对准后才释放高速推进；水面改为低振幅微涟漪。最终 Release 已在 `.63` 启动并以普通字母键实测，平均触点距离从 `0.615` 降至 3.11 秒 `0.115`，最远鱼 `0.181`，10 条鱼保持 29.2–29.9 FPS，无 EGL/GL 或应用崩溃。APK SHA-256 为 `b8b433d9466867207498ed7c815921208f079dedae0faea8d83477961e0c10b8`。
- 全局语音键恢复为底部白色麦克风，语音链恢复 160ms 按住阈值、移动取消、partial 实时字幕、松开校准、final 预览 600ms 后单次提交；真机确认 `RECORD_AUDIO`、`INTERNET`、`ACCESS_NETWORK_STATE` 权限链未被水族界面改动破坏。远程触发会把现场音频发送至讯飞，必须得到该项明确授权后再做完整会话测试。
- 设备安装与性能验收仍按 Release-only 流程执行；水滴音的听感必须由真机扬声器人工确认，日志只能证明音轨创建和播放路径没有异常。
- 2026-08-21 后续水族迭代把内部宽度从 1440 降到 1080；同一 Mali-G52 在 1080×451、10 条鱼时恢复 29.3–29.9 FPS。最终 `e2e1813b` 使用连续 6×5 尾幕网格、根尖延迟行波、摆尾完成事件推进、C 型卷尾与一次性启动偏航脉冲、慢速胸鳍，Release 构建成功并覆盖安装到 `.63`。本轮遵照“用户自己测试、只推送”未远程启动或触摸，最终 Shader 观感仍以现场验收为准。
- 2026-08-24 水草 program 在 Mali-G52 链接阶段因顶点/片元 `uSeed` 精度不一致导致整个 `KBoardAquarium` renderer 停止，表现为金鱼、涟漪同时消失。`a167e34d` 已完整删除水草 program、网格、uniform、Draw Call、触摸状态和草根碰撞，最终只保留水面与鱼体两个 program；不要只隐藏水草图像而保留旧 Shader。
- `d2d5fa9f` 将水面重做为接触凹陷、扩张 crown、`0.245 UV/s` 外扩前导波、`72/37` 双频后随波列、波峰/波谷明暗和 `0.0065/0.0085` 法线折射。`.63` 受控 H/J 键触摸截图已看到按键下凹陷、亮脊和衰减波列；AudioTrack 创建正常，水滴听感仍需现场扬声器人工确认。
- 每次普通键盘切入全局键盘会新建引擎并重新读取本地星期。2026-08-24 星期一真机日志完整输出 `digit=1 phase=FORM/HOLD/DEPART/DONE`，DONE 为 `activities=route:4,follow:3,play:3`；1080×451、10 条鱼保持 28.8–29.9 FPS，无 EGL、GLSL、renderer stopped 或应用崩溃。
- 后续 `808aa72a` 修复触水首帧不可见、旋转后缓冲比例残留、语音覆盖层不参与水族触控和底栏遮住第六行：水面首帧加入非对称凹陷/偏心高光，尺寸变化同步重配 `SurfaceTexture` 缓冲；语音触摸以不消费事件的方式镜像到鱼群；全局键盘用真实 44dp 底部约束占位恢复 `Ctrl / Alt / 中/英 / 空格 / Cmd / 方向键`，普通键盘的默认占位仍为 0。`.63` 修复版截图已确认完整第六行，用户主动进入的全局模式在换输入框和旋转重建时保持到主动退出。
- `808aa72a` Release 的 APK SHA-256 为 `ca5d149b2713172df7af2bfa89fb0e96e4d68501e913251be31a412e157bfd22`，覆盖安装 `.63` 返回 `Success`。普通/全局语音统一为按下提示、partial 实时显示、松开校准、final 预览 600ms 后单次提交；全局候选栏根尺寸固定以消除语音按下时的跳动。未远程触发麦克风，现场语音内容没有上传。
- `feca3b94` 将全局语音提示移到候选状态机外的固定覆盖层，修复非 Idle 候选页看不到提示/partial 以及冗余 `Idle` 回调清空按下提示的问题；partial 恢复编辑器临时组合文本，final 使用纠正文本整体替换后单次确认。鱼群改为语音触点周围分层目标，“英中”键按当前输入法将对应字符标蓝。Release APK SHA-256 为 `f90251d76c7f4b47e95d209e84988fec29aecf86fe69af172d0a8a77a48d4915`，已覆盖安装 `.63`；默认输入法未变，未远程触发麦克风。
- `f85c2c28` 进一步消除第一次语音的视觉放大：`.63` 现场日志确认 GLES Surface 始终为 `1080×451`，因此把语音覆盖层改为永久测量、仅以 alpha 显隐，并按屏幕配置锁存全局键盘高度；同一配置内 ASR/候选回调不再触发尺寸重算。APK SHA-256 为 `46c8ad924e5818fd9cd401f0e7d9e6005021e921c41606fc226bde16e7e17e2e`，已覆盖安装 `.63`，未远程触发麦克风。
- `e2d28913` 根据同一次首按日志进一步确认 IME 窗口和 `1080×451` 水族 Surface 均未变化，剩余视觉位移来自目标便签的 `adjustPan` 在首次 composing 写入时平移客户端。全局模式现只在固定覆盖层显示实时 partial，监听期不修改 InputConnection，final 校准后一次性 `commitText`；普通键盘继续保留编辑器 composing 预览。Release APK SHA-256 为 `85278f459789be6ce881e42befc6035de41ca2b234a1d728cdbe9e5b8a9879bc`，已覆盖安装 `.63`，未远程触发麦克风。
- `bf7a8e13` 将全局空格与中英状态文字改为固定测量、仅重绘，避免 `IMChangeEvent` 中 `TextView.setText()` 触发 IME/`adjustPan` 客户端重新布局；中文显示“中/英”、英文显示“英/中”，当前语言首字符为蓝色。Release APK SHA-256 为 `bbdd0e5af70bf3d0eaf2cd9402afd86ccf3b7edd47bbdfa98c309bcc59b0cf85`，已覆盖安装 `.63`。完整水族复刻规范见 `kemi-rd/gm/KBoard摸鱼水族键盘复刻设计.md`。
- 2026-08-24 当前性能基线只移除视觉涟漪：不再维护 4 个 ripple 槽、不再查询/上传 `uResolution/uRipples`，水面片元不再执行每触点波列/凹陷/法线折射。鱼群 DOWN/MOVE/UP、C-start、语音触点镜像、按键触觉和普通键盘均保留；水面只剩单 `uTime` 的渐变/低成本流光。按键单次水滴声是明确保留项，仍由 `SoundPool` 异步预加载 4 个样本并只在 DOWN 播放，MOVE/UP 不叠加。
- 上述修正正式 Release 为 `versionName=80325aee`、`versionCode=122`、APK SHA-256 `f658a757aeb09768c687d1e5be12782b8524d1f53d84009cfa6634a3b58f3003`；v1/v2 签名及正式证书验证通过，APK 中 4 个水滴 WAV 均存在，63 `install -r` 返回 `Success`，默认输入法未改变。
- 远程桌面隐藏后重新显示 IME 时若闪一下普通键盘，责任在 KBoard 的首帧创建顺序：`KeyboardWindow.onCreateView()` 不能固定 `attachLayout(TextKeyboard.Name)` 后再等 `onStartInput()` 异步恢复全局模式；必须依据进程内 `desktopModeRequested` 直接首挂 `DesktopKeyboard`。远程桌面只需正常请求显示/隐藏，无需添加延时或遮罩。进程完全重启后仍回普通键盘是独立的既有安全策略。
- `64b1471b/122` 不得发布：63 在 InputView 重建时于 `InputView.setDesktopKeyboardMode()` 发生主线程 NPE。原因是首挂 `DesktopKeyboard` 后 `KeyboardWindow.onAttached()` 在 `InputView.keyboardView` 初始化前就应用桌面样式。正确实现必须让 `setDesktopKeyboardMode()` 在 `keyboardView` 未初始化时缓存最后状态，并在根布局构造完成后一次性应用；不能回退为先画普通键盘，也不能直接访问半构造 View。
- 构造时序修复版为 `6c5be9c4/122`：`InputView` 以独立的 hierarchy-ready 标记缓存构造期桌面模式，在根视图、约束和操作栏全部初始化后一次性应用。正式 Release SHA-256 为 `044f9ef21f98f11853f8c73b96d97bbddc9430143eb95e3730102862fd08bb53`，v1/v2 及既定证书验证通过，63 覆盖安装成功且默认输入法未变。清空旧日志后，远程桌面真实重新拉起修复版 KBoard，多次 IME View/Surface 重建和连续触摸后进程持续存活，无旧 NPE 或任何 `FATAL EXCEPTION`；水族为 10 条鱼、1080×425、29.9–30.1 FPS，AudioTrack 与 `touchFeed` 均正常。

#### RustDesk/KEMI 远程回车

- KEMI 远程客户端包名为 `com.newlinksz.kemi.remote`。它的 Flutter/RustDesk 输入代理把组合文本、Android 编辑器动作和特殊键分成不同通路；编辑器动作可能返回成功，但 Windows 主机仍未收到 Enter。
- 仅当 `EditorInfo.packageName` 精确匹配该包时，KBoard 将回车作为一次完整的 `KEYCODE_ENTER` 按下/释放发送，使远端映射为 `VK_ENTER`；不再同时发送 `performEditorAction()`，避免 Mac 端重复提交。
- 普通 Android 应用继续遵循 `IME_ACTION_GO/SEARCH/SEND/NEXT/DONE`；目标编辑器拒绝标准动作时再兜底实体 Enter。中文仍保持两阶段确认：存在预编辑时先确认候选，预编辑为空时再提交表单或发送 Enter。
- 远程回车必须分别连接 Windows 和 Mac 做真实交互复测。Windows 无效而 Mac 有效通常表示远端特殊键路由问题，不能通过对所有应用同时发送“编辑器动作 + 实体键”解决，否则会产生双回车风险。

#### RustDesk/KEMI 桌面功能键（2026-08-23）

- 全局键盘的 Esc、F1–F12、Backspace、Tab、Caps Lock、Return 和方向键必须由 `DesktopKeyboard` 按非 Virtual 事件发送。若添加 `KeyState.Virtual`，无 Unicode 且未被服务端特殊处理的功能键会在到达 KEMI 前被消费。
- 该规则只属于 `DesktopKeyboard`，不得把普通中文/英文布局全部改成原始 KeyEvent；否则会破坏拼音预编辑、候选和 Unicode 文本输入。
- Ctrl、Alt、Meta 组合键和上述原始控制键保留完整 modifier states；因此 Shift+Tab、Alt+F4、Ctrl+方向键、Command+方向键与 Command+Shift+3/4/5 均继续走现有标准 `InputConnection.sendKeyEvent()` 链路，不需要新建私有广播或第二套协议。
- KEMI 接收端 `RemoteFunctionKeyMapper`/`KeyboardProxyActivity` 已实现 Android keyCode 到 RustDesk `VK_*` 的映射；KBoard 修复的职责是让标准 KeyEvent 到达该代理。验收时必须对 Windows/macOS 实际会话分别测试，不能用 Android 本地编译成功替代跨端验收。

#### RustDesk/KEMI 修饰键与鼠标协同（2026-08-24）

- 全局键盘的 Ctrl、Alt、Shift、⌘ 不再只是 KBoard 内部的组合提示状态。触摸 DOWN 会通过当前标准 `InputConnection` 发送对应左侧 Android 修饰键 DOWN，触摸 UP/CANCEL 发送配对 UP，因此 KEMI 的远程鼠标点击、拖动和滚轮可以发生在同一个修饰键按住区间内。
- `ModifierStateAction` 是有生命周期的边沿事件，直接由 `CommonKeyActionListener` 交给 `FcitxInputMethodService`；不得改回一次性 `ModifierAction`，不得进入 Fcitx native、提交文字、调用编辑器动作或用 `sendCombinationKeyEvents()` 立即收尾。
- 服务端 `pressedDesktopModifiers` 才是“已经向远端发送 DOWN”的最终真值。重复 DOWN 被忽略；两枚 Shift 只产生一组 DOWN/UP；每个 UP 使用原 DOWN 的 downTime，metaState 包含当前全部修饰键的通用位和 LEFT 位。
- `DesktopKeyboard.onDetach()`、`onWindowHidden()`、`onFinishInputView()`、`onFinishInput()`、`onUnbindInput()` 和 `onDestroy()` 都必须先释放仍按下的修饰键。以后增加全局键盘退出入口时也必须走这些兜底，不能只清 UI 高亮。
- Windows/Linux 多选使用 Ctrl+鼠标，macOS Finder 多选使用 ⌘+鼠标；KBoard 不根据远端系统交换 Ctrl 与 Command。最终验收必须在真实远程会话完成，Android 本地编辑器只能验证事件配对，不能证明远端文件管理器语义。
- `a83a4179` 正式 Release 已在 63 无损覆盖：`versionCode=112`，APK SHA-256 `d82f37e40b1c8cdb243a3524aaa5a04fbbe48b833f4d5347e1679a79291a6873`，v1/v2 签名和平台证书指纹均通过。真机受控 Ctrl DOWN/UP 与 Alt DOWN/CANCEL 已确认高亮、组合提示和释放复原一致，且没有崩溃；KEMI 真实远程鼠标复选仍须由连接中的 Windows/macOS 会话验收。

#### V900 隐藏键盘触摸穿透（2026-08-24）

- 隐藏按钮和候选栏下滑入口必须完整消费 ACTION_DOWN/UP，在 ACTION_UP 完成后由根 View 延后 100ms 单次调用 `requestHideSelf(0)`。立即移除 IME 窗口会让 V900 Android 12 把同一手势尾部重新命中 KEMI 下层按钮。
- 延时期间触发 View 禁用，重复隐藏请求合并；ACTION_CANCEL 只复位状态，不隐藏；`InputView.onDetachedFromWindow()` 取消尚未执行的任务并恢复按钮。不要增加长期悬浮遮罩，也不要让 KEMI 永久禁用底栏按钮。
- 真机验收必须在 D0/D2 两个方向各循环 30 次，并同时检查 KEMI 页面、键盘是否异常回弹以及来源屏 `PointerDown/open_timeout` 日志；仅观察键盘消失不算通过。
- `a83a4179` 在 63 完成一次主屏隐藏路径检查，`mInputShown` 正常变为 false，过滤日志无 `PointerDown`、`open_timeout` 和崩溃；这只是烟雾验证，不能替代上述双向各 30 次循环。

#### 中继自动启用与全键盘单音效

- `DisplaySwitchInputMethodService` 与主服务位于同一 APK，不是需要用户另行安装的输入法。平台签名 V900 包通过 `WRITE_SECURE_SETTINGS` 调用系统 `ime enable` 接口，仅启用这个固定同包组件；不得直接改写 enabled IME 字符串，也不得修改默认输入法或关闭其他输入法。
- Android 安装后在应用进程首次启动前不会执行代码；主 KBoard 首次被系统唤起时自动完成中继启用，用户无需进入输入法列表单独授权。非平台签名设备无法获得该签名权限，必须保持失败可见，不得绕过系统安全模型。
- 全键盘机械视觉仍保留按下位移和释放回弹，但声音只在 `ACTION_DOWN` 播放一次。桌面字符键、功能键、退出键和语音键的 `physicalReleaseSoundEnabled` 均关闭，语音完成后也不再补播释放音。

#### Android 12 双屏输入连接边界

- V900 的 `local`/`fallback` 策略决定“当前输入客户的 IME window 显示在哪个屏幕”，不会迁移输入客户本身。
- 当 `mCurClient.displayId=2` 时，`local` 使 `mCurTokenDisplayId=2`，`fallback` 使 `mCurTokenDisplayId=0`；`.62` 连续 12 次双向切换全部成功。
- 当 `mCurClient.displayId=0` 时，切换为 `local` 后 token 仍由 Android 12 绑定在 D0。日志中出现切屏请求和 IME window 重建不代表最终迁移成功，验收必须同时检查 `mCurClient.displayId` 和 `mCurTokenDisplayId`。
- 要支持 D0 输入框的键盘显示到 D2，需要目标屏代理输入客户和转发协议；仅调整中继时序、广播延迟或重选 IME 无法绕过这个系统约束。

#### Android 12 IME token 竞态回归（2026-09-06）

- `InputMethodImpl.showSoftInput` 使用 `InputMethod.SHOW_EXPLICIT=1`，而 `requestShowSelf` 使用 `InputMethodManager.SHOW_IMPLICIT=1`，延后重新申请显示不能直接复用原 flags。显式请求转换为 0，隐式请求为 1，强制请求为 2。
- 原 `WithToken` 请求必须当次结束；token/输入连接就绪后通过系统重新申请，不能在 Handler 中直接调用 `super.showSoftInput`，Android 12 对 targetSdk >= 30 要求系统调用上下文。
- 已准备本地依赖时，用 `.local-deps/ecm/install/share/ECM/cmake` 作 `ECM_DIR`，`.local-deps/gettext/bin` 放入 PATH，使用本机 JDK 17。签名仍按上述私密环境配置，执行 `./gradlew :app:testDebugUnitTest --tests 'org.fcitx.fcitx5.android.input.ImeShowGateTest' :app:assembleRelease -PkboardApplicationId=com.newlink.kemi.kboard`。本仓库没有 `testReleaseUnitTest` 任务；JVM debug 单元测试不要求安装 Debug APK。
- 真机脚本：`python3 scripts/test-ime-window-lifecycle.py --serial 192.168.3.75:5555 --interval 3 --output /private/tmp/kboard-token-regression/final-paced`。默认使用 `com.newlink.notes/.NotesActivity` 的搜索框 `(300,180)`，其他设备通过 `--editor/--x/--y` 指定已存在的真实编辑器。三阶段各 20 轮：显示/隐藏、HOME/恢复、同包中继/主服务重建；`--interval` 默认 3 秒，控制测试动作间隔。
- ADB 触摸前通过 UIAutomator 等待界面空闲，再逐次轮询实际状态；不在应用显示逻辑增加固定延时。Android 12 的 dump 字段 `mIsInputViewShown` 隐藏后可能仍为 true，它是布局决策缓存；必须用 `mInputShown` 和 `mWindowVisible/mDecorViewVisible` 验证实际显示/隐藏。
- 脚本保存每次 dumpsys、PID、截图、完整 logcat 和 JSON 汇总；无需 `pm clear` 或清理系统日志。回归结束恢复主 IME。

---

## 2026-09-18 物理屏 Overlay 最终技术路线与排障索引

### 当前路线（后续开发只沿用这一条）

KBoard 不再为跨屏键盘创建 VirtualDisplay 或 Relay Activity。KEMI 通过签名保护的 AIDL 请求 `KBoardOverlayService`；服务在目标物理 Display 的 `WindowManager` 上添加底部 `TYPE_APPLICATION_OVERLAY`，并向唯一的 `FcitxInputMethodService` 请求一棵完整原生 `InputView`。View 内部以 `overlayRequestId` 区分输出通道：物理会话回传 Binder，普通系统输入继续使用 `InputConnection`。跨屏时先释放旧 View 的修饰键、鼠标按钮和生命周期资源，再在另一物理 Display 重建同布局 View。

冷启动的 IMS 生命周期采用“短暂 started-state + 内部 binding + 系统 binding 交接”：`startService` 只负责创建实例，随后立即 `stopService` 清 started-state；内部 binding 保证系统 IMMS 接管前实例不被销毁；Android 12 `InputMethodImpl.attachToken` 成功后调用 `onSystemImeAttached()`，Overlay 在主线程释放内部 binding。不要尝试覆盖 `AbstractInputMethodService.onBind()`，该方法是 final；也不要把内部 binding 保持到 Overlay 关闭，否则系统解绑后旧 IMS 仍可能存活并在下次 initialize 崩溃。

### 已淘汰代码/策略的识别

- `KBoardOverlayActivity`、`OverlayImeStartGate`、`OverlayVirtualDisplayPolicy`、`OverlaySurfacePolicy`、`OverlayDesktopLayoutPolicy` 及相应测试记录了早期 VirtualDisplay 探索，它们不代表当前运行路径。Manifest 已不注册 Overlay Activity，当前 Service 不应创建 VD 或启动它。后续清理前保留文件是为了追踪失败实验；任何人若重新接线，必须先证明不会复现镜像、黑屏、HDMI 退出和短画布压缩。
- 当前必须存在的运行路径是 `KBoardOverlayService`、`KBoardOverlaySession`、`PhysicalOverlayWindowPolicy`、完整 `InputView`、`FcitxInputMethodService` 和两条 AIDL。判断架构时以最终合并 Manifest 和实际调用链为准，不能只看目录里仍存在的历史类。
- Release 的 `android.uid.system`、平台签名和 KEMI 调用方签名校验共同构成升级及 IPC 前提。证书或 shared UID 任一变化，都可能导致覆盖安装失败或权限能力下降。

### 现场问题到证据的最短映射

| 现象 | 优先检查 | 常见根因 |
| --- | --- | --- |
| 首次点击直接关闭/超时 | Overlay start attempt、IMS create 日志、Fcitx ready、回调 reason | 主 IMS 未冷启动、内部 binding 提前释放、Fcitx context 未激活 |
| `onInitialize can be called only once` | IMS identity、create/release、attachToken、unbind 时间线 | started-state 或内部 binding 让旧 IMS 跨系统解绑存活 |
| 显示 English 但不能打字 | 当前 context UID、focus/activate、outputRouteRequestId、Binder input 回调 | 只有 UI 状态恢复，没有有效 Fcitx InputContext 或路由所有权 |
| 桌面键盘居中变窄 | floating preference、desktop mode、keyboardView width/translation | 浮动几何未与桌面模式互斥 |
| 底部白条/灰条/少一行 | KBoard window frame、真实 NavigationBar frame、bottomPaddingSpace | Window Insets、真实系统栏、内部模拟栏重复占高 |
| 一次点击两声或误触有声 | accepted action 日志、DOWN/UP/CANCEL、Enter/语音独立通道 | 音效绑在原始 DOWN，或本地与远端反馈重复 |
| HDMI 黑屏/壁纸镜像 | Display 列表、VirtualDisplay、portui lifecycle、Surface frameindex | 误恢复 VD/Activity 路径，或 Overlay 抢焦点/系统合成层 |
| 关闭后串字/卡组合键 | requestId/sessionId、queued Fcitx job、modifier/mouse UP | 异步任务未复核所有权，销毁未补释放边沿 |

### 每次候选必须保存的追踪字段

1. APK SHA-256、签名证书 SHA-256、包名、versionCode/versionName、安装方式与安装结果。
2. 设备编号、Android 版本、D0/D2 physical size、密度、KBoard Window frame、真实 NavigationBar frame。
3. Overlay `requestId/sessionId`、source/target display、关闭 reason、调用方 UID/包签名校验结果。
4. 主 IMS instance identity、PID、create/release、system attachToken、bind/unbind/start/finish input 顺序。
5. 当前 layout name、desktop/floating 状态、keyboard width/height/translation、底栏高度与实际可点击边界。
6. HDMI/portui Activity 的 RESUMED 状态、Surface shown 状态和测试前后 frameindex。
7. 测试轮数、失败轮次、首个失败操作序列、FATAL/ANR/WindowLeaked/输入超时过滤结果，以及测试前后 PSS/CPU/GPU/绘制帧率。

完整回归编号、触发步骤、预期、失败判据和源码映射见根目录 `cl.md` 的“2026-09-18：当日物理屏键盘改造总结、架构边界与风险追踪”。

### system UID 升级链检查

遇到 `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE` 时，不要反复 `install -r`，也不要编辑 `/data/system/packages.xml`。先分别提取系统底包和 `/data` 更新层的 APK，检查包名、`sharedUserId`、签名证书和版本，再读取 `dumpsys package` 的 `userId`、`codePath`、`resourcePath`、用户安装状态及当前默认 IME。平台签名相同不等于 shared UID 一定兼容；现装包创建时的 shared UID 身份也是升级约束。

截至 2026-09-18，63 只证明“原链已经是 UID 1000，补回 Release sharedUserId 后可覆盖”，没有记录普通 UID 原地迁移为 UID 1000。75 在处理前是 UID 10049 且带系统底包与 `/data` 更新层，本次已经完成 system UID 安装链迁移，并通过 100 轮 Overlay 打开/关闭与 200 次跨屏切换；这份结果只证明该设备本次迁移和窗口生命周期可用。迁移后的启用状态必须同时检查主 IME 与同包 `DisplaySwitchInputMethodService` relay，但 relay 启用只解决系统 token 路径：75 补启用后 `mCurTokenDisplayId=0` 且短时 `shown=true`，KEMI 却没有收到回调或重建 host，Overlay request 仍指向 D2，不能判定切屏成功。静态对比确认候选工作树遗漏了主仓已有的 `EXPANDED_KEYBOARD` 标记判断与 `SWITCH_EXPANDED_KEYBOARD` 广播；修复和验收必须同时证明 KEMI receiver、host、Overlay request、截图与连续状态一致。历史 `.62` 删除系统底包后安装普通用户应用的 overlayfs 流程目标相反，不得复用为 UID 1000 迁移方案；其他设备仍须逐项核对底包、更新层、shared UID、证书、主/relay 启用状态和数据备份。
