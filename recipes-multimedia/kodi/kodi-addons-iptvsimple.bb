# Kodi's IPTV Simple PVR client: the PVR backend that reads an M3U/M3U8
# playlist and an optional XMLTV guide. Kodi's own mirrors publish no Linux
# binary build of pvr.iptvsimple, so this recipe builds the add-on from source
# against the Kodi headers and cmake modules the kodi recipe beside it installs.

# The add-on's addon.xml.in declares three inputstream add-ons this collection
# does not carry: inputstream.ffmpegdirect, inputstream.adaptive and
# inputstream.rtmp. Kodi refuses to enable an add-on with an absent required
# import, so the patch drops those three lines. The add-on's own defaults then
# send HLS streams through Kodi's built-in inputstream (FFmpeg), which is what
# the seat already uses for its playlists; the adaptive-for-HLS switch stays at
# its default false and no add-on here depends on the dropped half.

# The repository carries this mechanism, not the Free-TV/IPTV channel addresses
# or the filtered playlist: upstream publishes no LICENSE file, so the
# playlist lives on the seat's card under /gamedata/iptv and the seat userdata
# pointing at it is written by st-image-weston.bbappend, never committed here.

SUMMARY = "Kodi's IPTV Simple PVR client for local M3U playlists"
DESCRIPTION = "pvr.iptvsimple from the Kodi Omega branch, built as a binary \
PVR add-on against the seat's Kodi and reading the seat's local Swedish and \
French M3U playlist without the inputstream add-ons this collection does not \
carry."
HOMEPAGE = "https://github.com/kodi-pvr/pvr.iptvsimple"
BUGTRACKER = "https://github.com/kodi-pvr/pvr.iptvsimple/issues"

SECTION = "multimedia"

LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://LICENSE.md;md5=435d4178fd08b25f9cf911f1c3a0ce1d"

# The Omega branch head has moved past the 21.11.0-Omega tag with pipeline-only
# commits, so the branch is named in the URL and SRCREV pins the tag's commit:
# bitbake verifies the commit is reachable from the branch and refuses a tag
# plus an SRCREV pair that names two different things.
SRC_URI = " \
    git://github.com/kodi-pvr/pvr.iptvsimple.git;protocol=https;branch=Omega \
    file://0001-pvr.iptvsimple-drop-the-inputstreams-the-seat-does-not-carry.patch \
"
SRCREV = "fe95755432cd16acfdadac2926780bac088179ac"

PV = "21.11.0+git${SRCPV}"

# PKGR pinned as the rest of this layer pins.
PKGR = "r0.1"

inherit cmake

# pugixml, zlib and xz provide the three libraries pvr.iptvsimple's own
# CMakeLists finds by name (pugixml, ZLIB, lzma); kodi provides the add-on
# headers and the KodiConfig/AddonHelpers cmake modules. The add-on is a
# shared library loaded by the running Kodi, hence the runtime dependency on
# the package that owns the binary.
DEPENDS = "kodi pugixml xz zlib"
RDEPENDS:${PN} += "kodi"

# A Kodi add-on's .so is not a development symlink: it is the add-on's payload,
# loaded by the running Kodi from its add-on directory. The dev-so check expects
# .so files only in a -dev package, so it has to be skipped for the add-on.
INSANE_SKIP:${PN} += "dev-so"

# KodiConfig.cmake lives under /usr/lib/kodi/cmake, and the variables in that
# file carry the install paths as the final root sees them: /usr/include/kodi,
# /usr/lib/kodi and /usr/share/kodi. AddonHelpers does not ask the compiler for
# the header it needs, it reads /usr/include/kodi/versions.h itself, and cmake's
# file(READ) does not apply the sysroot to an absolute path. So the staging tree
# has to be named directly. OVERRIDE_PATHS and the two GNU install directories
# then keep the paths relative to the prefix for cmake's install step, rather
# than replacing them by the root-layout paths above: that is where /usr/lib/kodi
# and /usr/share/kodi end up under DESTDIR, and the add-on's own library and
# addon.xml land in the package.
EXTRA_OECMAKE = " \
    -DKodi_DIR=${STAGING_LIBDIR}/kodi/cmake \
    -DKODI_INCLUDE_DIR=${STAGING_INCDIR}/kodi \
    -DKODI_LIB_DIR=${STAGING_LIBDIR}/kodi \
    -DKODI_DATA_DIR=${STAGING_DATADIR}/kodi \
    -DOVERRIDE_PATHS=1 \
    -DCMAKE_INSTALL_LIBDIR=lib/kodi \
    -DCMAKE_INSTALL_DATADIR=share/kodi \
    -DCMAKE_MODULE_PATH=${STAGING_DATADIR}/kodi/cmake \
"

# AddonHelpers installs the binary library under /usr/lib/kodi/addons and the
# generated addon.xml, icon and resources under /usr/share/kodi/addons.
FILES:${PN} += " \
    ${libdir}/kodi/addons/pvr.iptvsimple \
    ${datadir}/kodi/addons/pvr.iptvsimple \
"
