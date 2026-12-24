SUMMARY = "mtPaint - the pixel paint program for the seat's Wayland desktop"
DESCRIPTION = "mtPaint is a small paint program: indexed-palette or 24-bit images, \
channels, layers and animation. It needs nothing beyond GTK 3, libpng and zlib, \
with JPEG, TIFF and WebP file loaders as optional extras built in by the \
PACKAGECONFIG below. It is the lightest of the seat's drawing tools - the whole \
program is 28 C files."
HOMEPAGE = "http://mtpaint.sourceforge.net/"
BUGTRACKER = "https://github.com/wjaguar/mtPaint/issues"
SECTION = "apps"

LICENSE = "GPL-3.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=d32239bcb673463ab874e80d47fae504"

PV = "3.51"
# The GitHub mirror of the mtPaint SVN, pinned to master's head: the README's
# heading and the newest NEWS entry call this 3.51 (the 3.51 NEWS entry is
# still dated 2026-??-??), while configure still sets MT_V="3.50.14" and that
# is what the window title and `mtpaint --version` print. Upstream publishes no
# tags (api.github.com/repos/wjaguar/mtPaint/tags answers []), so the commit is
# the only pin and PV takes the release name the tree documents.
SRC_URI = "git://github.com/wjaguar/mtPaint.git;protocol=https;branch=master"
SRCREV = "8304376e8861a8a603371b0f188db30f9cafdc17"

# ./configure is mtPaint's own shell script: it probes with $CC and pkg-config
# and writes _conf.txt, which the Makefile includes on its first line. It has no
# --srcdir/--builddir, so the build is in the source tree.
B = "${S}"

DEPENDS = "gtk+3 libpng zlib freetype pkgconfig-native"
# doc/Makefile turns mtpaint.pod into the man page with pod2man, so the man
# option costs a native perl.
DEPENDS += "perl-native"

# `gtk3` is the toolkit the seat has: GTK 3.24.52, whose Wayland output driver
# already carries GIMP's window here. mtPaint's configure refuses a GTK 3 older
# than 3.12 and this one is 3.24, so the gtk3 path compiles the GtkWidgets
# widgets mtPaint was written for.
#
# X11 is not asked for: mtPaint adds -lX11 only when `pkg-config gtk+-x11-3.0`
# answers, and this sysroot has that .pc file for the native sysroot only -
# the GTK 3 built for the seat carries no X11 backend - so the X11 clipboard
# path in src/mygtk.c stays behind GDK_WINDOWING_X11 and no X11 library is
# needed by the deb.
PACKAGECONFIG ??= "intl jpeg tiff webp thread"
# gettext-native only builds the .mo files: it must not be named as a runtime
# dependency, which is what the [build-deps] QA check complained about.
PACKAGECONFIG[intl] = "intl,,gettext-native"
PACKAGECONFIG[thread] = "thread,,,"
PACKAGECONFIG[jpeg] = "jpeg,nojpeg,libjpeg-turbo"
PACKAGECONFIG[tiff] = "tiff,notiff,tiff"
PACKAGECONFIG[webp] = "webp,nowebp,libwebp"
# LittleCMS is mtPaint's colour-management engine; it is a 1:1 colour transform
# rather than a window, so it stays off the seat until it is measured.
PACKAGECONFIG[lcms] = "lcms,nolcms,lcms"
# No jp2: the source asks for libopenjpeg/libjasper, neither of which this
# layer has.

# cflags keeps the toolchain's own CFLAGS instead of mtPaint's -O3 set; asneeded
# matches the layer's link line; release is the optimisation set mtPaint's
# own packager uses.
do_configure() {
    ./configure gtk3 cflags asneeded release man ${PACKAGECONFIG_CONFARGS} \
        --prefix=/usr --bindir=${bindir} --mandir=${mandir} \
        --localedir=${datadir}/locale
}

# No class installs this one: mtPaint's Makefile has its own install rules,
# and they are DESTDIR-aware ($(DESTDIR)$(BIN_INSTALL), $(DESTDIR)$(MT_MAN_DEST)
# and friends), which is what puts the binary, the man page (doc/Makefile names
# it mtpaint.1), the .desktop file and the pixmap under ${D}.
do_install() {
    oe_runmake install DESTDIR=${D}
}

# mtPaint's configure adds a "-s" (strip the program at link time) to its
# linker flags for every optimisation set but its own debug set, which leaves
# the package pre-stripped ("File /usr/bin/mtpaint ... was already stripped"
# from do_package_qa) with nothing left for the -dbg package. cflags is the
# set that keeps this toolchain's CFLAGS, so what is corrected here is the
# generated _conf.txt: its LDFLAG line loses the -s and the class strips as
# usual.
do_configure:append() {
    sed -i "/^LDFLAG =/ s/[[:space:]]-s[[:space:]]/ /" ${B}/_conf.txt
}

# mime-xdg because doc/mtpaint.desktop declares MimeType (the image formats
# mtPaint opens): the class registers the file with desktop-file-utils, which
# it adds to DEPENDS itself.
inherit gettext pkgconfig mime-xdg

# Nothing extra is needed in FILES: the default ${PN} split already names
# /usr/share/applications and /usr/share/pixmaps (the .desktop file and the
# pixmap), ${PN}-doc takes ${mandir} (the mtpaint.1 page doc/Makefile builds),
# and the .mo files go to the per-language packages gettext splits out.
