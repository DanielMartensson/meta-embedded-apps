SUMMARY = "Word processor for the seat's Wayland desktop"
DESCRIPTION = "AbiWord is the word processor: a GTK+3 window with a document \
that can be written, saved and printed."
HOMEPAGE = "https://gitlab.gnome.org/World/AbiWord"
SECTION = "apps"
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=c5edcc3ccd864b19004d14e9c1c9a26a"

PV = "3.0.8"
# The newest release AbiWord has, taken as the tag's own source archive from
# GNOME's GitLab. Unrelated to the 2.3.1 kept in meta-good-old-games.
SRC_URI = "https://gitlab.gnome.org/World/AbiWord/-/archive/release-${PV}/AbiWord-release-${PV}.tar.gz \
           file://0001-the-gtk-word-processor-does-not-need-x11-headers.patch \
           file://0002-the-geometry-from-the-command-line-is-read-without-x11.patch \
           file://0003-the-combo-box-popdown-is-a-widget.patch \
           file://inline-plugin-lists.py"
SRC_URI[sha256sum] = "7c490e46f0a6143f84d5c7e3fed246f34486ad70cd55f162c792827607cd7e9a"

S = "${UNPACKDIR}/AbiWord-release-${PV}"

inherit autotools pkgconfig mime-xdg

DEPENDS = "gtk+3 glib-2.0 libxml2 libxslt fribidi libjpeg-turbo libpng zlib boost libgsf wv"
DEPENDS += "pango cairo librsvg"
DEPENDS += "gettext-native intltool-native pkgconfig-native autoconf-archive-native"
# src/wp/main/gtk/ folds the icons and menus into abi-resources.c with
# glib-compile-resources, a tool from the native glib.
DEPENDS += "glib-2.0-native"

# mime-xdg.bbclass adds this to DEPENDS itself, but this recipe assigns DEPENDS
# with a plain = below its inherit line, which overwrites what the class put there -
# do_package_qa then saw the runtime dependency the class installs without the build
# dependency behind it ([build-deps]), so it is named here.
DEPENDS += "desktop-file-utils"

# The spell checker wants enchant, which OpenEmbedded no longer carries. Every
# other optional plug-in wants a library of its own (ical, redland/rasqal,
# goffice, evolution's ebook, hildon) that this board has no reason to pull in.
# The editor itself, its menus, the file formats through libgsf and wv and
# printing are all kept.
# --disable-statusbar is not a saving here, it is a break: AbiWord's own
# text layer calls the status bar whatever the configure answer says -
# src/text/fmt/xp/fl_DocListener.cpp:294 (setStatusProgressValue) and
# src/text/ptbl/xp/pd_Document.cpp:764 - while that flag is what leaves
# src/wp/ap/xp/ap_StatusBar.cpp out of the build (src/wp/ap/xp/Makefile.am
# guards it with `if ENABLE_STATUSBAR`, configure.ac line 957). Measured:
# with the flag, do_compile ends at
#   ./.libs/libabiword-3.0.so: undefined reference to
#   `AP_StatusBar::setStatusProgressValue(int)' (and two siblings),
#   collect2: error: ld returned 1 exit status
# so the status bar is left on, as configure's own default says.
EXTRA_OECONF = "--disable-spell --disable-plugins --disable-introspection"

# AbiWord's configure.ac reads plugin-list.m4, written by autogen-common.sh;
# plain autoreconf never makes it. autogen.sh itself is useless here because it
# hands its arguments to ./configure, which knows nothing about them.
# autoconf 2.72 rattles through AbiWord's 2010-era configure.ac: autoupdate
# is its own modernizer, and a sed pass brackets the AC_MSG_* messages the
# modernizer leaves with bare words as arguments.  configure.ac also calls
# AX_CHECK_COMPILE_FLAG and AX_CXX_COMPILE_STDCXX_11, which live in
# autoconf-archive, not in the archive; without it autoconf leaves the macros
# and the AC_MSG_ERROR inside them as literal text and fails the forbidden
# pattern check.  The same autoconf no longer expands m4_include() inside
# AC_CONFIG_FILES(), so the generated plugin lists are pasted into
# configure.ac by the helper.
# aclocal has to be pointed at the source root, where m4_ax_boost_base.m4,
# libgcrypt.m4 and the generated plugin-list.m4 live.
EXTRA_AUTORECONF = "-I ."

do_configure:prepend() {
    cd ${S}
    autoupdate -f configure.ac
    sed -i -e 's|AC_MSG_ERROR(\([A-Za-z$][^)]*\))|AC_MSG_ERROR([\1])|g' \
           -e 's|AC_MSG_WARN(\([A-Za-z$][^)]*\))|AC_MSG_WARN([\1])|g' configure.ac
    sh autogen-common.sh
    python3 ${UNPACKDIR}/inline-plugin-lists.py
    # The seat is a Wayland-only image: x11 is not in DISTRO_FEATURES and there
    # is no x11.pc.  AbiWord only includes X11/Xlib.h under DUMP_CLIPBOARD_PASTE
    # and otherwise keeps X11 keysym numbers as constants, so drop the
    # pkg-config requirement instead of pulling X11 into the image.
    sed -i 's|\$gtk_pkgs x11|$gtk_pkgs|' configure.ac
    # A prepend runs in the same shell as do_configure; leave the build
    # directory where autotools put us rather than the source tree.
    cd ${B}
}

RDEPENDS:${PN} = "gtk+3 libgsf wv"

# What do_install puts on disk is more than the binary, and the names are
# measured from the do_package answer of the round that first got this far
# (abi22.log, "Files/directories were installed but not shipped in any package"):
# the data directory carries the version in its name - /usr/share/abiword-3.0,
# the 26 locale system.profile-* files, readme.abw and readme.txt - the icons
# are the hicolor set from 16x16 to 512x512 plus the scalable svg, and the
# desktop entry's metadata is /usr/share/appdata/abiword.appdata.xml. All of it
# is read at run time by the word processor itself, so it all belongs to the
# one package the seat installs.
# One more runtime file, measured from do_package_qa: AbiWord installs exactly one
# library, and it is a bare ELF named libabiword-3.0.so with no versioned file and
# no symlink beside it, so the default split - which sends ${libdir}/*.so to the
# -dev package - left a live ELF inside abiword-dev (QA dev-elf) and made the word
# processor rdepend on abiword-dev (QA dev-deps). The library is what the binary
# dlopens at run time, so ${PN} claims it; the -dev package keeps only the headers.
FILES:${PN} += "" \
    ${libdir}/libabiword-3.0.so \
    ${datadir}/abiword-*/ \
    ${datadir}/icons/hicolor/ \
    ${datadir}/appdata/ \
""

# The claim above is not enough on its own, measured with bitbake -e: the -dev
# package matches AbiWord's library through its own pattern
# ${libdir}/lib*${SOLIBSDEV}, and the -dev patterns win, so the ELF stayed inside
# abiword-dev (QA dev-elf) and the word processor ended up rdepending on abiword-dev
# (QA dev-deps). Taking that pattern out of the -dev package is what moves the file.
# Nothing else lives directly in ${libdir}, and the plug-ins are below it in
# ${libdir}/abiword-3.0/, which that pattern never matched anyway.
FILES:${PN}-dev:remove = "${libdir}/lib*${SOLIBSDEV}"
