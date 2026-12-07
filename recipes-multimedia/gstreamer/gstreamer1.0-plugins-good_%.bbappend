# YtGst needs the GStreamer Qt6 QML video sink from gst-plugins-good:
#   - element  : qml6glsink
#   - QML type : org.freedesktop.gstreamer.Qt6GLVideoItem
# Enabling the upstream qt6 meson feature; the patch is about where its Qt
# private headers come from in a sysrooted cross build.
PACKAGECONFIG:append = " qt6"
FILESEXTRAPATHS:prepend := "${THISDIR}/${BPN}:"
SRC_URI += "file://0001-ext-qt6-take-the-private-Qt-headers-from-the-sysroot.patch"

# Upstream provides the qt6 entry itself from 1.28.5 on (openembedded-core
# gstreamer1.0-plugins-good_1.28.5.bb:55, with QT6WAYLANDDEPENDS), so the
# hand-written one this layer needed against 1.22.12 is gone; the wayland
# dependency it used to carry - qtwayland, so meson takes the "Wayland windowing"
# branch instead of EGLFS and libgstqml6.so can present a frame under Weston -
# is what upstream now spells there.
# extends PATH so meson sees native Qt6 moc uic rcc in the native sysroot usr/libexec
PATH:append = ":${STAGING_LIBEXECDIR_NATIVE}"

FILES:${PN}-qt6 += "${datadir}/qt6/qml/org/freedesktop/gstreamer/Qt6GLVideoItem \
                    ${libdir}/qt6/qml/org/freedesktop/gstreamer/Qt6GLVideoItem"
