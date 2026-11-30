SUMMARY = "Word processor for the seat's Wayland desktop"
DESCRIPTION = "AbiWord is the word processor: a GTK+3 window with a document \
that can be written, saved and printed."
HOMEPAGE = "https://gitlab.gnome.org/World/AbiWord"
SECTION = "apps"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=c5edcc3ccd864b19004d14e9c1c9a26a"

PV = "3.0.8"
# The newest release AbiWord has, 3.0.8, taken as the tag's own source archive
# from GNOME's GitLab: this is the "latest and greatest" upstream offers, and
# it is unrelated to the 2.3.1 kept in meta-good-old-games.
SRC_URI = "https://gitlab.gnome.org/World/AbiWord/-/archive/release-${PV}/AbiWord-release-${PV}.tar.gz"
SRC_URI[sha256sum] = "7c490e46f0a6143f84d5c7e3fed246f34486ad70cd55f162c792827607cd7e9a"

S = "${WORKDIR}/AbiWord-release-${PV}"

inherit autotools pkgconfig

DEPENDS = "gtk+3 glib-2.0 libxml2 libxslt fribidi libjpeg-turbo libpng zlib boost libgsf wv"
DEPENDS += "pango cairo librsvg gettext-native intltool-native"
# aclocal has to see pkg.m4 or every PKG_CHECK_MODULES in configure.ac expands
# to "possibly undefined macro: AC_MSG_ERROR".
DEPENDS += "pkgconfig-native"

# The spell checker wants enchant, which OpenEmbedded no longer carries. Every
# other optional plug-in wants a library of its own (ical, redland/rasqal,
# goffice, evolution's ebook, hildon) that this board has no reason to pull in.
# The editor itself, its menus, the file formats through libgsf and wv and
# printing are all kept.
EXTRA_OECONF = "--disable-spell --disable-plugins --disable-statusbar \
                --disable-introspection"
# AbiWord's own m4 files are in the source root (m4_ax_boost_base.m4,
# libgcrypt.m4) together with the plugin-list.m4 autogen-common.sh writes, and
# aclocal has to be told to look there; without them the macros next to them
# are undefined and autoconf blames the AC_MSG_ERROR.
EXTRA_AUTORECONF = "-I ."

# autoconf 2.72 also refuses AbiWord's unbracketed macro arguments:
# configure.ac:70 AC_MSG_ERROR(bad value $enableval for --enable-embedded) is
# plain text, and autoconf reads the bare word as a macro call. Every message
# that is not already bracketed gets brackets before autoreconf runs.
do_configure:prepend() {
    cd ${S}
    sed -i -e "s|AC_MSG_ERROR(\([A-Za-z$][^)]*\))|AC_MSG_ERROR([\1])|g" \
           -e "s|AC_MSG_WARN(\([A-Za-z$][^)]*\))|AC_MSG_WARN([\1])|g" configure.ac
    sh autogen-common.sh
}

RDEPENDS:${PN} = "gtk+3 libgsf wv"

FILES:${PN} += "${datadir}/abiword/"
