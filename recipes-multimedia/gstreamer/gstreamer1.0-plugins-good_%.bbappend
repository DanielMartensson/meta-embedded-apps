# YtGst needs the GStreamer Qt6 QML video sink from gst-plugins-good:
#   - element  : qml6glsink
#   - QML type : org.freedesktop.gstreamer.Qt6GLVideoItem
# Enabling the upstream qt6 meson feature (no source patches involved).
PACKAGECONFIG:append = " qt6"

# Upstream provides the qt6 entry itself from 1.28.5 on (openembedded-core
# gstreamer1.0-plugins-good_1.28.5.bb:55, with QT6WAYLANDDEPENDS), so the
# hand-written one this layer needed against 1.22.12 is gone; the wayland
# dependency it used to carry - qtwayland, so meson takes the "Wayland windowing"
# branch instead of EGLFS and libgstqml6.so can present a frame under Weston -
# is what upstream now spells there.
# extends PATH so meson sees native Qt6 moc uic rcc in the native sysroot usr/libexec
PATH:append = ":${STAGING_LIBEXECDIR_NATIVE}"

# Qt 6.11 exports its module include dirs with the version in them
# (${_IMPORT_PREFIX}/include/6.11.3/QtQuick ... in the staged Qt6*Config.cmake),
# while the headers this recipe sees sit at /usr/include/QtQuick - meson adds
# both sets, so every compile of the qml6 plugin gets -I paths that are absent
# from the sysroot. gcc demotes those to a warning for the ones it can resolve
# inside the sysroot but errors on the versioned ones:
#   cc1plus: error: include location "/usr/include/6.11.3" is unsafe for
#              cross-compilation [-Werror=poison-system-directories]
# The correct -I flags are all present alongside them, so this only removes the
# hard stop on a path that points nowhere: it is confined to this recipe.
TARGET_CFLAGS:append:pn-gstreamer1.0-plugins-good = " -Wno-error=poison-system-directories"


FILES:${PN}-qt6 += "${datadir}/qt6/qml/org/freedesktop/gstreamer/Qt6GLVideoItem \
                    ${libdir}/qt6/qml/org/freedesktop/gstreamer/Qt6GLVideoItem"