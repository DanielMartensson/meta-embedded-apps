SUMMARY = "Generic struct and file library for AbiWord"
DESCRIPTION = "libgsf is the document model AbiWord reads and writes through: \
it turns the on-disk formats into structs and back again."
HOMEPAGE = "https://gitlab.gnome.org/World/AbiWord"
SECTION = "libs"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=61464cfe342798eeced82efe9ae55f63"

PV = "1.14.53"
# abisource.com, where libgsf was published, has been offline since the AbiWord
# project moved to GNOME's GitLab, and GNOME's own gsf repository is gone.
# Debian's snapshot archive serves the unmodified upstream orig tarball for a
# pinned version, which is what is fetched here.
SRC_URI = "http://snapshot.debian.org/archive/debian/20250129T084328Z/pool/main/libg/libgsf/libgsf_${PV}.orig.tar.xz"
SRC_URI[sha256sum] = "0eb59a86e0c50f97ac9cfe4d8cc1969f623f2ae8c5296f2414571ff0a9e8bcba"

S = "${UNPACKDIR}/libgsf-${PV}"

inherit autotools pkgconfig

DEPENDS = "glib-2.0 libxml2 libjpeg-turbo libpng"
# autopoint comes with gettext, aclocal needs pkg.m4 from pkg-config, and
# autoreconf insists on running gtkdocize because configure.ac asks for it.
DEPENDS += "gettext-native gtk-doc-native pkgconfig-native"

# the doc generation itself is not wanted on this board: only gtkdocize's
# macros are, so the tool is excluded and its macros come with gtk-doc-native.
EXTRA_AUTORECONF = "--exclude=gtkdocize"

# libgsf installs a desktop thumbnailer helper, which no package asked for.
FILES:${PN} += "${datadir}/thumbnailers/"
