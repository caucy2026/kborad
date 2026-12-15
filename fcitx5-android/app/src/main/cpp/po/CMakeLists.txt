# 上游仅在配置阶段枚举翻译文件。更新语言清单时重新配置，避免增量构建漏装新语种。
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/LINGUAS")
fcitx5_install_translation(fcitx5-android)
