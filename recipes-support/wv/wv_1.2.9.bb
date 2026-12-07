SUMMARY = "Word document import library for AbiWord"
DESCRIPTION = "wv reads the Microsoft Word and WriteNow formats AbiWord imports."
HOMEPAGE = "https://gitlab.gnome.org/World/AbiWord"
SECTION = "libs"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=6cbca01f1c9178aca280e8ff64d85b2f"

PV = "1.2.9"
# wv was published from the AbiWord project's own servers, which are offline
# now; Debian's snapshot archive serves the identical upstream orig tarball.
SRC_URI = "http://snapshot.debian.org/archive/debian/20120125T034502Z/pool/main/w/wv/wv_${PV}.orig.tar.gz \
           file://0001-print-the-colour-table-entry-as-a-string.patch \
          "
SRC_URI[sha256sum] = "4c730d3b325c0785450dd3a043eeb53e1518598c4f41f155558385dd2635c19d"

S = "${UNPACKDIR}/wv-${PV}"

inherit autotools pkgconfig

# wv's own configure asks pkg-config for libgsf-1 >= 1.13.0: it is a library
# over libgsf, so libgsf has to be built first and pkg.m4 has to be in
# aclocal's reach for autoreconf to get past PKG_CHECK_MODULES at all.
DEPENDS = "libgsf libpng libjpeg-turbo zlib libxml2"
DEPENDS += "gettext-native pkgconfig-native"

# wv's GNUmakefile.am asks automake for AUTHORS and ChangeLog, which the
# published tarball does not carry. autoreconf runs inside do_configure, so the
# two placeholders are made just before it.
do_configure:prepend() {
    touch ${S}/AUTHORS ${S}/ChangeLog
}
