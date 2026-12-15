plugins {
    id("org.fcitx.fcitx5.android.app-convention")
    id("org.fcitx.fcitx5.android.native-app-convention")
    id("org.fcitx.fcitx5.android.build-metadata")
    id("org.fcitx.fcitx5.android.data-descriptor")
    id("org.fcitx.fcitx5.android.fcitx-component")
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "org.fcitx.fcitx5.android"

    // 内部验证凭据仅由显式准备的 debug 目录提供。
    sourceSets.getByName("debug").assets.srcDir("build/internal-asr-assets")
    sourceSets.getByName("androidTest").assets.srcDir("build/internal-asr-samples")

    // 只允许显式指定包含单个领码配置的私有资源目录，普通构建不携带该配置。
    providers.gradleProperty("kboardBatchAsrAssetsDir").orNull?.let { path ->
        val directory = file(path)
        val key = directory.resolve("internal-asr/wf.key")
        require(key.isFile && directory.walkTopDown().filter { it.isFile }.all { it == key }) {
            "Batch ASR assets must contain only internal-asr/wf.key"
        }
        sourceSets.getByName("release").assets.srcDir(directory)
    }

    defaultConfig {
        // Keep the new product id as the default. The explicit override is only for signed
        // maintenance builds that must update already deployed legacy-package devices in place.
        applicationId = providers.gradleProperty("kboardApplicationId")
            .getOrElse("com.newlink.etoe.eboard")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Lint 9.2 still reads this legacy model field for translation coverage.
        // Match the packaged locales; do not suppress MissingTranslation globally.
        @Suppress("DEPRECATION")
        // 听写提示按键盘语种取资源，应用语言选择列表仍由 locales_config.xml 管理。
        resourceConfigurations += listOf(
            "en", "zh-rCN", "zh-rTW", "ja-rJP", "ko-rKR",
            "it-rIT", "fr-rFR", "de-rDE", "es-rES", "pt-rPT", "ru-rRU", "ar-rSA"
        )

        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                targets(
                    // jni
                    "native-lib",
                    // copy fcitx5 built-in addon libraries
                    "copy-fcitx5-modules",
                    // android specific modules
                    "androidfrontend",
                    "androidkeyboard",
                    "androidnotification"
                )
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
        }
    }

    buildFeatures {
        viewBinding = true
        resValues = true
    }

    buildTypes {
        release {
            resValue("mipmap", "app_icon", "@mipmap/ic_launcher_debug")
            resValue("mipmap", "app_icon_round", "@mipmap/ic_launcher_round_debug")
            resValue("string", "app_name", "@string/app_name_release")
            proguardFile("proguard-rules.pro")
        }
        debug {
            resValue("mipmap", "app_icon", "@mipmap/ic_launcher_debug")
            resValue("mipmap", "app_icon_round", "@mipmap/ic_launcher_round_debug")
            resValue("string", "app_name", "@string/app_name_debug")
        }
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        // Explicit XML keeps Android 13's language picker aligned with lint's locale scope.
        generateLocaleConfig = false
        // resourceConfigurations above filters both packaging and lint in AGP 9.2.
        // Do not combine it with localeFilters: AGP rejects simultaneous locale filters.
    }
}

// Lint reads generated assets too. Declare their producer so combined lint/build invocations
// cannot inspect a stale descriptor or fail Gradle's implicit-dependency validation.
tasks.configureEach {
    if (name.startsWith("lintAnalyze") || name.startsWith("lintVitalAnalyze") ||
        (name.startsWith("generate") && name.contains("Lint") && name.endsWith("Model"))) {
        dependsOn("generateDataDescriptor")
    }
}

fcitxComponent {
    includeLibs = listOf(
        "fcitx5",
        "fcitx5-lua",
        "libime",
        "fcitx5-chinese-addons",
        "fcitx5-anthy",
        "fcitx5-hangul",
        "fcitx5-chewing"
    )
    // exclude (delete immediately after install) tables that nobody would use
    excludeFiles = listOf("cangjie", "erbi", "qxm", "wanfeng").map {
        "usr/share/fcitx5/inputmethod/$it.conf"
    }
    installPrebuiltAssets = true
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(files("libs/SparkChain.aar"))
    // 海外 AAR 的模型使用 SerializedName，本地 AAR 没有传递依赖元数据。
    implementation("com.google.code.gson:gson:2.11.0")
    compileOnly(files("hidden-api-stubs/android12-task-stack-stubs.jar"))
    ksp(project(":codegen"))
    implementation(project(":lib:fcitx5"))
    implementation(project(":lib:fcitx5-lua"))
    implementation(project(":lib:libime"))
    implementation(project(":lib:fcitx5-chinese-addons"))
    implementation(project(":lib:fcitx5-anthy"))
    implementation(project(":lib:fcitx5-hangul"))
    implementation(project(":lib:fcitx5-chewing"))
    implementation(project(":lib:common"))
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.coordinatorlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.common)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)
    implementation(libs.androidx.paging)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.recyclerview)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    implementation(libs.androidx.startup)
    implementation(libs.androidx.viewpager2)
    implementation(libs.material)
    implementation(libs.arrow.core)
    implementation(libs.arrow.functions)
    implementation(libs.imagecropper)
    implementation(libs.flexbox)
    implementation(libs.dependency)
    implementation(libs.timber)
    implementation(libs.okhttp)
    implementation(libs.splitties.bitflags)
    implementation(libs.splitties.dimensions)
    implementation(libs.splitties.resources)
    implementation(libs.splitties.views.dsl)
    implementation(libs.splitties.views.dsl.appcompat)
    implementation(libs.splitties.views.dsl.constraintlayout)
    implementation(libs.splitties.views.dsl.coordinatorlayout)
    implementation(libs.splitties.views.dsl.recyclerview)
    implementation(libs.splitties.views.recyclerview)
    implementation(libs.aboutlibraries.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.lifecycle.testing)
    androidTestImplementation(libs.junit)
}

configurations {
    all {
        // remove Baseline Profile Installer or whatever it is...
        exclude(group = "androidx.profileinstaller", module = "profileinstaller")
        // remove unwanted splitties libraries...
        exclude(group = "com.louiscad.splitties", module = "splitties-appctx")
        exclude(group = "com.louiscad.splitties", module = "splitties-systemservices")
    }
}
