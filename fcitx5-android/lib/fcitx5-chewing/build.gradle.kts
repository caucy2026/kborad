plugins {
    id("org.fcitx.fcitx5.android.lib-convention")
    id("org.fcitx.fcitx5.android.native-lib-convention")
    id("org.fcitx.fcitx5.android.fcitx-headers")
}

android {
    namespace = "org.fcitx.fcitx5.android.lib.fcitx5_chewing"

    defaultConfig {
        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                targets(
                    // dummy "cmake" target
                    "cmake",
                    // fcitx5-chewing addon module
                    "chewing"
                )
            }
        }
    }

    prefab {
        create("chewing") {
            libraryName = "libchewing"
            // no headers
        }
    }
}

dependencies {
    implementation(project(":lib:fcitx5"))
}
