cmake_minimum_required(VERSION 3.18)

project(fcitx5-android-lib-fcitx5-anthy VERSION ${VERSION_NAME})

# For reproducible build
add_link_options("LINKER:--hash-style=gnu,--build-id=none")

# prefab dependency
find_package(fcitx5 REQUIRED CONFIG)
get_target_property(FCITX5_CMAKE_MODULES fcitx5::cmake INTERFACE_INCLUDE_DIRECTORIES)
set(CMAKE_MODULE_PATH ${FCITX5_CMAKE_MODULES} ${CMAKE_MODULE_PATH})

find_package(ECM MODULE)
find_package(Fcitx5Core MODULE)
find_package(Fcitx5Module MODULE)

# dummy target to export cmake
add_custom_target(cmake)

option(ENABLE_TEST "" OFF)
set(BUILD_SHARED_LIBS OFF)
# anthy has some GCC pragmas that LLVM does not recognize
add_compile_options("-Wno-unknown-warning-option")
add_subdirectory("${CMAKE_CURRENT_SOURCE_DIR}/../../../../../plugin/anthy/src/main/cpp/anthy-cmake" anthy-cmake)
unset(BUILD_SHARED_LIBS)

set(ANTHY_TARGET anthy-unicode)
add_subdirectory("${CMAKE_CURRENT_SOURCE_DIR}/../../../../../plugin/anthy/src/main/cpp/fcitx5-anthy" fcitx5-anthy)

install(FILES
        "${PREBUILT_DIR}/anthy-dict/anthy.dic"
        "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../plugin/anthy/src/main/cpp/anthy-unicode.conf"
        DESTINATION "${FCITX_INSTALL_DATADIR}/anthy"
        COMPONENT prebuilt-assets
        )
