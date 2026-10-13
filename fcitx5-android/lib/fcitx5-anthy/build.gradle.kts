plugins {
    id("org.fcitx.fcitx5.android.lib-convention")
    id("org.fcitx.fcitx5.android.native-lib-convention")
    id("org.fcitx.fcitx5.android.fcitx-headers")
}

android {
    namespace = "org.fcitx.fcitx5.android.lib.fcitx5_anthy"

    defaultConfig {
        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                targets(
                    // dummy "cmake" target
                    "cmake",
                    // fcitx5-anthy addon module
                    "anthy"
                )
            }
        }
    }

    prefab {
        create("anthy") {
            libraryName = "libanthy"
            // no headers
        }
    }
}

dependencies {
    implementation(project(":lib:fcitx5"))
}
