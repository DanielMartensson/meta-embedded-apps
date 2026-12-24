SUMMARY = "FeatherPad - the plain-text editor for the seat's Qt desktop"
DESCRIPTION = "FeatherPad is a lightweight Qt 6 text and code editor: tabs that \
can be detached, search with instant highlighting of every match, column \
selection, syntax highlighting for common languages, spell checking with Hunspell \
and auto-saving."
HOMEPAGE = "https://github.com/tsujan/FeatherPad"
BUGTRACKER = "https://github.com/tsujan/FeatherPad/issues"
SECTION = "editors"

LICENSE = "GPL-3.0-only"
LIC_FILES_CHKSUM = "file://COPYING;md5=8f0e2cd40e05189ec81232da84bd6e1a"

PV = "1.6.5"
# master's head; the ChangeLog's newest entry is V1.6.5.
SRCREV = "a16f4438333a62378b4f268d2f743facecc56ccf"
SRC_URI = "git://github.com/tsujan/FeatherPad.git;protocol=https;branch=master"

# qt6-cmake.bbclass from meta-qt6 is what answers Qt's "To use a cross-
# compiled Qt, set QT_HOST_PATH" and prepends qtbase-native: the host Qt
# supplies the tools (qml/qmlgen, dbus-codegen) that the target Qt's CMake
# config expects beside it.
# Qt6Svg and Qt6DBus are asked for by name, and the DBus adaptor for the
# singleton is generated from org.featherpad.Application.xml by Qt's own
# dbus-codegen, so this is the same Qt 6 the seat already runs Qt WebEngine
# on. QtPrintSupport comes out of qtbase.
DEPENDS = "qtbase qtsvg hunspell"
# Qt's own accessibility bridge (the atspi PACKAGECONFIG entry this distro
# turns on for a Wayland build) puts the GTK 3 client into the link line of
# every Qt program, so the auto-detected runtime deps name gtk+3 and gdk-pixbuf;
# naming those two here is what the build-deps QA check asks for. The hicolor
# icon dir and desktop-file-utils arrive through gtk-icon-cache and mime-xdg.
DEPENDS += "gtk+3 gdk-pixbuf"

# The classes are inherited after the DEPENDS assignments because both classes
# add to DEPENDS themselves, and a plain = assignment after an inherit would
# erase that.
inherit qt6-cmake gtk-icon-cache mime-xdg

# WITHOUT_X11 drops upstream's x11.cpp: the workspace awareness that asks the
# compositor which window is on which desktop. This seat has no X11 client
# library and no X11 in its distro features; FeatherPad keeps its own session
# file, which is what decides which tabs are open.
EXTRA_OECMAKE = "-DWITHOUT_X11=ON"

# upstream ships cmake/Modules/FindHUNSPELL.cmake for exactly this: meta-oe
# builds hunspell with autotools, so there is no CMake package to find.
# The editor needs no hunspell headers beyond the one it includes.
# Qt6LinguistTools is deliberately left out: the .ts files are the editor's
# translations, and this seat's locale is English; without the tool the
# upstream CMakeLists compiles the same executable and installs no .qm.
RDEPENDS:${PN} += "hunspell"

# ${datadir}/metainfo is the app's upstream metadata, outside the usual
# data splits.
FILES:${PN} += "${datadir}/metainfo/featherpad.metainfo.xml \
                ${datadir}/featherpad"
