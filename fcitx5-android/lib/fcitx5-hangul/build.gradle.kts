plugins {
    id("org.fcitx.fcitx5.android.lib-convention")
    id("org.fcitx.fcitx5.android.native-lib-convention")
    id("org.fcitx.fcitx5.android.fcitx-headers")
}

android {
    namespace = "org.fcitx.fcitx5.android.lib.fcitx5_hangul"

    defaultConfig {
        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                targets(
                    // dummy "cmake" target
                    "cmake",
                    // fcitx5-hangul addon module
                    "hangul"
                )
            }
        }
    }

    prefab {
        create("hangul") {
            libraryName = "libhangul"
            // no headers
        }
    }
}

dependencies {
    implementation(project(":lib:fcitx5"))
}
