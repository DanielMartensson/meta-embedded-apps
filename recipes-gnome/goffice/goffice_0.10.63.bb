SUMMARY = "GOffice - the sheet and UI library Gnumeric builds on"
DESCRIPTION = "GOffice is the part of the GNOME spreadsheet stack that draws \
cells, toolbars and format dialogs; gnumeric builds on it and does not \
contain it. Gnumeric 1.12.63 asks for libgoffice-0.10 >= 0.10.63 by name."
HOMEPAGE = "https://gitlab.gnome.org/GNOME/goffice"
SECTION = "graphical/spreadsheet"

LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=6dc33ff21e1ba1ac1a2a1069d361e29e"

PV = "0.10.63"
# GNOME publishes this module under the `goffice` name while the library it
# installs is libgoffice-0.10: the version gnumeric 1.12.63 requires.
SRC_URI = "https://download.gnome.org/sources/goffice/0.10/goffice-${PV}.tar.xz"
SRC_URI[sha256sum] = "ccadf51f861084571c2d3507a0d0ece45a399bfeae4a6cad8201ee1c0ebf2cce"

inherit autotools pkgconfig

DEPENDS = "gtk+3 glib-2.0 libxml2 libxslt pango cairo gdk-pixbuf libgsf librsvg"
DEPENDS += "gettext-native gtk-doc-native pkgconfig-native glib-2.0-native"

# lasem (the GNOME formula renderer) is optional and asked for by name;
# equation support in graphs then reads "disabled by request" in the
# configure summary. libspectre and libgs - embedded EPS and the print path
# through Ghostscript - are auto-detected (AC_CHECK_LIB/PKG_CHECK_MODULES, no
# option of their own) and both are absent from these layers, so they stay
# out of the sheet without being asked.
#
# --disable-introspection: goffice ships its own copy of introspection.m4, and
# that copy records the scanner as ${bindir}/g-ir-scanner-wrapper taken from
# the target gobject-introspection .pc, which the make step then has no rule
# for ("No rule to make target '/usr/bin/g-ir-scanner-wrapper', needed by
# 'GOffice-0.10.gir'"). OE's own answer is gobject-introspection.bbclass, which
# swaps in its fixed introspection.m4 and drags in the target g-i package plus
# qemu-native to generate .gir and .typelib files - data only PyGObject-style
# readers use, and nothing is installed on this seat that reads them. Switching
# the generation off is the cheaper build and the same choice this layer already
# makes for abiword.
EXTRA_OECONF = "--without-lasem --disable-introspection"

# Each plugin's Makefile turns plugin.xml.in into the toolbar descriptor with
# `GETTEXTDATADIR=$(top_srcdir) msgfmt --xml --template`, and the ITS rules that
# say which strings are translatable (<name>, <description>) are goffice's own
# its/goffice-plugin.its plus its/goffice-plugin.loc selector. This gettext
# (1.0.x) ships every executable as a wrapper that re-exports GETTEXTDATADIR as
# the native gettext's own ITS dir (share/gettext-1.0/), so the per-command value
# never reaches msgfmt and the build stops with "cannot locate ITS rules for
# .../plugin.xml.in". Copying goffice's two files into that dir in this recipe's
# private native sysroot is the smallest fix: the .loc file is matched by path
# pattern, so only these plugin XML files change behaviour, and the extracted
# strings stay English - the seat has no locales installed.
do_configure:prepend() {
    mkdir -p ${RECIPE_SYSROOT_NATIVE}/usr/share/gettext-1.0/its
    cp ${S}/its/goffice-plugin.its ${S}/its/goffice-plugin.loc \
       ${RECIPE_SYSROOT_NATIVE}/usr/share/gettext-1.0/its/
}

# goffice also installs that same ITS rule pair into ${datadir}/gettext/its of
# the image, for an app that wants to translate the plugin descriptors at build
# time; gnumeric reads the finished plugin.xml, so those two files belong to
# the dev package here rather than to the seat.
FILES:${PN}-dev += "${datadir}/gettext/"
