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
# r0.8 loads Qt6::WaylandClientPrivate before testing it: Qt 6.11 defines that
#   target in a package of its own, and asking for the module alone compiled the
#   sink-owns-its-window fallback again, so a film opened in a window of its own
#   with nothing to hold the frame and fullscreen with nothing to act on.
# r0.7, two answers to a look at the panel with a film on it:
#   * The three controls a film on the disk has nothing to do - resolution,
#     fullscreen, download - used to be left out of the row, which left holes
#     between the buttons that still work and read as a mistake. They stay in
#     the row now and are drawn the way a disabled control looks: 0.4 opacity,
#     and their MouseArea is switched off, so a press does nothing.
#   * The strip fades away and comes back over a film exactly as it does over
#     the search player's panel: 5 s after the pointer leaves the strip, and 5
#     s of a pointer that does not move at all. A film's panel window is the
#     size of the whole output, so "over the strip" has to be tested by hand -
#     chrome.mapFromItem carries the strip's offset and the panel's scale, so
#     it stays right at M, L and XL too. The window stays mapped while the
#     controls are invisible, so ESC and a click still land where they were.
# r0.6 hid the fullscreen button for a film; this round draws it greyed instead,
# for the reason measured on the seat: the picture's window is already the size
# of the whole output, so a press of that button changed nothing at all.
# r0.9 turns on tsdemux ignore-continuity-counter for the HLS chain: the
# zero-payload padding at the end of each YouTube fragment advances the
# transport counter without payload, and tsdemux dropped the next fragment's
# IDR frame as a continuity mismatch (the smeared picture). The layer's
# GStreamer 1.28.5 backport adds the property; guarded for GStreamer without it.
# r0.11 hands the screen back when a stream Kodi asked for ends or fails: the
#   close on endOfStream was gated on the film being a file on the disk, so a
#   live stream whose CDN refused it (one news channel whose master.m3u8 came
#   back as an Akamai 403 page through the slyguy proxy) left the panel open
#   over a black picture with the player still spending CPU, and Kodi asleep
#   behind it, until the process ended by itself minutes later.
# r0.10 names the three things this player can be handed by Kodi and gives each
# its own answer for the controls that do not belong to it. The address tells
# them apart: the YouTube plugin address keeps speed and CC, while an IPTV
# channel address keeps speed in the row but greyed and deaf, and leaves CC
# available only when that channel actually offers subtitle tracks.
# r0.12 bounds the audio-only HLS queue by buffers and bytes as well as time:
#   hlsdemux emits the raw ADTS segments without usable timestamps, so the
#   time-only queue never filled, the demuxer raced through the playlist at
#   network speed and the player grew until memory ran out about a hundred
#   seconds into playback.
PKGR = "r0.12"

SECTION = "graphics"

# The source is the fork of YtGst kept in this recipe's files/ directory:
# qml/PlayerWindow.qml is that control panel and src/player.cpp is that pipeline,
# with playFile() added. It is a directory rather than a tarball because the diff
# against upstream YtGst is the whole point of reading it.
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI = "file://kodi-gst-player/"
# wrynose unpacks into ${UNPACKDIR} (${WORKDIR}/sources) instead of ${WORKDIR}, so
# this recipe's own files/kodi-gst-player/ directory lands under it: scarthgap found
# it at ${WORKDIR}/kodi-gst-player, this branch at ${UNPACKDIR}/kodi-gst-player.
S = "${UNPACKDIR}/kodi-gst-player"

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
# qtdeclarative-native is what qt_add_qml_module needs at configure time.
# qtwayland-native sat here under scarthgap, where meta-qt6's 6.8 branch gave
# qtwayland a native variant for Qt6WaylandScannerTools. The 6.11 branch has no
# native qtwayland at all, and ytgst - which builds the same Qt6WaylandCompositor
# client - configures and links without it.
DEPENDS:append = " qtdeclarative-native"

# The binary and the QML module only: cmake's own install() puts the binary in
# ${bindir}, and the module under ${B}/KodiGstPlayer (qmldir, *.qmltypes, qml/*.qml)
# is copied verbatim, because main.cpp calls
# engine.loadFromModule("KodiGstPlayer", "PlayerWindow"), which resolves the URI
# against the QML import path (${libdir}/qml on this distro) and otherwise dies
# with "module KodiGstPlayer is not installed".
do_install() {
	install -d ${D}${bindir}
	install -m 0755 ${B}/kodi-gst-player ${D}${bindir}/kodi-gst-player

	install -d ${D}${libdir}/qml/KodiGstPlayer
	cp -a ${B}/KodiGstPlayer/. ${D}${libdir}/qml/KodiGstPlayer/
	# cp -a keeps the build user's ownership; hand the module to root so the
	# packages do not carry the host uid (QA host-user-contaminated).
	chown -R root:root ${D}${libdir}/qml/KodiGstPlayer/
}

# Claim the installed QML module; otherwise do_package fails with
# "installed-vs-shipped" for qmldir, the *.qmltypes and the qml/*.qml files.
# The seat carries this player under the name `vpu-player` (the deb that first
# played films through Kodi's own rule). The name is now `kodi-gst-player`, because
# the app is only ever started by Kodi: name both the conflict and the replacement
# so the package manager can take the new name over the old one in one step.
RCONFLICTS:${PN} += "vpu-player"
RREPLACES:${PN} += "vpu-player"

FILES:${PN} += "${libdir}/qml/KodiGstPlayer"

# The generated kodi-gst-player_qml_module_dir_map.qrc embeds the build directory path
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
