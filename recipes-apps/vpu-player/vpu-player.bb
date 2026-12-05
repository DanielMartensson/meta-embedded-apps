SUMMARY = "A film on the disk: the VPU decodes it, a control panel rides on top"
DESCRIPTION = "One film, two windows, one pipeline. Kodi hands the file over \
through its external-player rule; filesrc reads it and one qtdemux hands out the \
picture's pad and the sound's pad, so pause, playback rate and a drag of the \
progress bar move both streams by construction. h264parse feeds v4l2slh264dec, the \
platform's stateless V4L2 decoder, which is the VPU rather than the CPU, and \
waylandsink draws the frames into a Wayland sub-surface of the application's own \
window - the only way the picture gets a window at all on this compositor, which draws \
none of its own. The second window is the control panel: transparent, frameless, and \
the picture window's own Wayland child, so the controls stay over the film - a \
progress bar you can drag to seek, play/pause, speed, volume, subtitles, fullscreen \
and ESC, which ends this process and hands the screen back to Kodi. The source is \
YtGst's (MIT): its pipeline and its panel are the shape measured on this SoC, and \
what this recipe adds is the film that is already on the disk - Player::playFile() with \
filesrc, in place of the network source."
HOMEPAGE = "https://github.com/DanielMartensson/YtGst"

LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=19b5c44dd600b05d43b5bb78ad0bd491"
# PKGR: the PR-server counter (PRAUTO) resets to r0.0 whenever the recipe
# changes, so it is pinned above what the boards already carry (r0.4 went on
# the STM32MP25 seat by hand during the measurement runs). Pinning keeps a
# later build from producing a deb that dpkg would refuse to install over it.
PKGR = "r0.5"

SECTION = "graphics"

# The source is the fork of YtGst kept in this recipe's files/ directory:
# qml/PlayerWindow.qml is that control panel and src/player.cpp is that pipeline,
# with playFile() added. It is a directory rather than a tarball because the diff
# against upstream YtGst is the whole point of reading it.
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI = "file://vpu-player/"
S = "${WORKDIR}/vpu-player"

DEPENDS = " \
    qtbase \
    qtdeclarative \
    qtwayland \
    gstreamer1.0 \
    gstreamer1.0-plugins-base \
    gstreamer1.0-plugins-bad \
    wayland \
"

# Which decoder the video chain names explicitly (see Player::buildPipeline());
# a machine without the V4L2 codec plugin overrides this in its own config.
YTGST_VIDEO_DECODER ?= "v4l2slh264dec"

# OpenGL for the panel, not Vulkan: on this SoC the VeriSilicon driver freezes a
# Qt Quick Wayland window as soon as it is exposed or restacked, and YtGst measured
# 0.79 s to the panel's first frame against 4.05 s, with 39.1 % of a core instead
# of 46.6 %. The film itself is drawn by waylandsink either way.
EXTRA_OECMAKE:append = " -DYTGST_VIDEO_DECODER=${YTGST_VIDEO_DECODER}"
EXTRA_OECMAKE:append = " -DYTGST_DEFAULT_RENDERER=opengl"
# The session's sound server owns the HDMI audio device, so the sound goes there
# rather than to ALSA.
EXTRA_OECMAKE:append = " -DYTGST_AUDIO_SINK=pulsesink"

inherit qt6-cmake pkgconfig
# qtwayland-native: Qt6WaylandScannerTools, which the Qt6WaylandCompositor
# config file requires at configure time; qtdeclarative-native for qmltools.
DEPENDS:append = " qtdeclarative-native qtwayland-native"

# The binary and the QML module only: cmake's own install() puts the binary in
# ${bindir}, and the module under ${B}/VpuPlayer (qmldir, *.qmltypes, qml/*.qml)
# is copied verbatim, because main.cpp calls
# engine.loadFromModule("VpuPlayer", "PlayerWindow"), which resolves the URI
# against the QML import path (${libdir}/qml on this distro) and otherwise dies
# with "module VpuPlayer is not installed".
do_install() {
	install -d ${D}${bindir}
	install -m 0755 ${B}/vpu-player ${D}${bindir}/vpu-player

	install -d ${D}${libdir}/qml/VpuPlayer
	cp -a ${B}/VpuPlayer/. ${D}${libdir}/qml/VpuPlayer/
	# cp -a keeps the build user's ownership; hand the module to root so the
	# packages do not carry the host uid (QA host-user-contaminated).
	chown -R root:root ${D}${libdir}/qml/VpuPlayer/
}

# Claim the installed QML module; otherwise do_package fails with
# "installed-vs-shipped" for qmldir, the *.qmltypes and the qml/*.qml files.
FILES:${PN} += "${libdir}/qml/VpuPlayer"

# The generated vpu-player_qml_module_dir_map.qrc embeds the build directory path
# (Qt writes it as the qresource alias target). It is only a build-time map of the
# module directory; the installed files are what the QML engine reads, so the
# leaked path is harmless and the check is skipped.
INSANE_SKIP:${PN} += "buildpaths"

# GStreamer elements this fork actually runs:
#   filesrc, qtdemux (the container of the file on the disk), h264parse, queues
#                -> base + good
#   v4l2slh264dec -> the platform's stateless H.264 decoder. It comes from the
#                   image's V4L2 codec plugin, which the platform provides; it
#                   is not named here, so a machine without it is not pulled in.
#   waylandsink, and its helper library libgstwayland-1.0.so
#                -> gstreamer1.0-plugins-bad-waylandsink
#   audioconvert, audioresample, pulsesink -> base, and the pulseaudio client
# No yt-dlp and no ffmpeg at run time: nothing is fetched, nothing is remuxed.
RDEPENDS:${PN} += " \
    qtbase-plugins \
    qtdeclarative-qmlplugins \
    qtwayland-qmlplugins \
    gstreamer1.0 \
    gstreamer1.0-plugins-base \
    gstreamer1.0-plugins-good \
    gstreamer1.0-plugins-bad-waylandsink \
    pulseaudio \
"
