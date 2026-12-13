cmake_minimum_required(VERSION 3.16)

# kodi-gst-player: one film, the compositor's own window, and a control panel over it.
#
# The source is YtGst's (qml/PlayerWindow.qml is that control panel, src/player.cpp
# is that pipeline), kept in the shape the board measured: the picture is drawn by
# waylandsink into a Wayland sub-surface of the application's own window, the panel
# is a transparent frameless window that rides on top of it, the video decoder is
# the platform's stateless V4L2 one, and the sound goes to the session's sound
# server. What the fork adds is the file on the disk: Player::playFile() opens a
# film that is already there (Kodi's external-player rule), filesrc takes it, and
# one qtdemux hands out both the picture's pad and the sound's pad, so pause,
# rate and a bar drag move both streams by construction.

project(KodiGstPlayer VERSION 0.1 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_AUTOMOC ON)

# The scene graph renders the panel with the RHI chosen in main.cpp (OpenGL on
# this board: 0.79 s to the first frame against 4.05 s on Vulkan, and 7 points
# less CPU for the same panel - see the YtGst README). The film is drawn by
# waylandsink either way and never enters the scene graph.
find_package(Qt6 6.8 REQUIRED COMPONENTS Quick Network Widgets)

find_package(PkgConfig REQUIRED)
pkg_check_modules(GST REQUIRED IMPORTED_TARGET gstreamer-1.0 gstreamer-gl-1.0 gstreamer-app-1.0)

# The names of these flags are YtGst's, kept so a diff against that project
# reads as the fork and not as a rename.
set(YTGST_VIDEO_DECODER "v4l2slh264dec" CACHE STRING
    "Preferred GStreamer video decoder (the platform's stateless V4L2 one)")
message(STATUS "Video decoder: ${YTGST_VIDEO_DECODER}")

set(YTGST_AUDIO_SINK "pulsesink" CACHE STRING
    "GStreamer audio sink (the session's sound server owns the HDMI device)")
message(STATUS "Audio sink: ${YTGST_AUDIO_SINK}")

set(YTGST_DEFAULT_RENDERER "opengl" CACHE STRING
    "Default graphics backend: auto, opengl or vulkan")
if(NOT YTGST_DEFAULT_RENDERER MATCHES "^(auto|opengl|vulkan)$")
    message(FATAL_ERROR "YTGST_DEFAULT_RENDERER must be auto, opengl or vulkan")
endif()
message(STATUS "Graphics backend: ${YTGST_DEFAULT_RENDERER}")

qt_standard_project_setup(REQUIRES 6.8)

qt_add_executable(kodi-gst-player
    src/main.cpp
)

qt_add_qml_module(kodi-gst-player
    URI KodiGstPlayer
    VERSION 1.0
    QML_FILES
        qml/PlayerWindow.qml
        qml/VideoWindow.qml
    SOURCES
        src/player.cpp
)

target_sources(kodi-gst-player PRIVATE
    src/player.h
)

target_link_libraries(kodi-gst-player PRIVATE Qt6::Quick Qt6::Network Qt6::Widgets
    PkgConfig::GST)

# --- Picture window embedding --------------------------------------------
# The picture's window is the application's own (VideoWindow.qml) and the sink
# draws the film into a Wayland sub-surface of it; that is what gives the film a
# movable window, since this compositor draws none of its own. Doing so needs
# waylandsink's Wayland helper library and the private headers of Qt's Wayland
# platform plugin. Without them the player still builds and runs - the sink then
# opens a window of its own, which can neither be dragged nor resized, and the
# panel keeps working over it.
find_package(Qt6 QUIET COMPONENTS WaylandClient)
# Qt 6.11 keeps the private target in a package of its own: finding the module
# defines Qt6::WaylandClient but not Qt6::WaylandClientPrivate, so the check
# below answered no and every build took the sink's-own-window fallback. Ask for
# the private package by name before testing the target.
if(NOT TARGET Qt6::WaylandClientPrivate)
    find_package(Qt6 QUIET COMPONENTS WaylandClientPrivate)
endif()
pkg_check_modules(GST_WAYLAND QUIET IMPORTED_TARGET gstreamer-wayland-1.0)
if(TARGET Qt6::WaylandClientPrivate AND GST_WAYLAND_FOUND)
    target_compile_definitions(kodi-gst-player PRIVATE YTGST_WAYLAND_EMBED)
    target_link_libraries(kodi-gst-player PRIVATE Qt6::WaylandClient Qt6::WaylandClientPrivate
        PkgConfig::GST_WAYLAND)
    message(STATUS "picture window embedding: enabled")
else()
    message(STATUS "picture window embedding: disabled "
        "(need Qt6::WaylandClientPrivate and gstreamer-wayland-1.0)")
endif()

target_compile_definitions(kodi-gst-player PRIVATE
    YTGST_VIDEO_DECODER="${YTGST_VIDEO_DECODER}"
    YTGST_AUDIO_SINK="${YTGST_AUDIO_SINK}"
    YTGST_DEFAULT_RENDERER="${YTGST_DEFAULT_RENDERER}"
    YTGST_AUDIO_DECODER=""
    YTGST_VIDEO_SINK=""
    YTGST_VAAPI_DRIVER=""
)

target_include_directories(kodi-gst-player PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
)

qt_finalize_executable(kodi-gst-player)

install(TARGETS kodi-gst-player RUNTIME DESTINATION bin)
