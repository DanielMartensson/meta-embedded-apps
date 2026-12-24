SUMMARY = "Gnumeric - the GNOME spreadsheet for the seat's Wayland desktop"
DESCRIPTION = "Gnumeric is the spreadsheet: a GTK 3 window over a sheet that \
can be typed, filled, sorted, formatted and written out as .gnumeric, .xlsx, \
.xls, .csv or .html."
HOMEPAGE = "https://gnumeric.org/"
BUGTRACKER = "https://gitlab.gnome.org/GNOME/gnumeric/issues"
SECTION = "apps"

LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=be0de417af78dd340558810d1ced52e6"

PV = "1.12.63"
SRC_URI = "https://download.gnome.org/sources/gnumeric/1.12/gnumeric-${PV}.tar.xz"
SRC_URI[sha256sum] = "235dd9961635f9f8d378cfbf53cf63c28090639cf5b6aa9e06fd52a6def1eeb4"

DEPENDS = "gtk+3 glib-2.0 libxml2 libxslt pango fribidi cairo goffice libgsf"
# bison builds the formula grammar (configure stops with "bison or equivalent
# is required" without it); the lexer is gnumeric's own code, so no flex.
# python3-lxml-native is what the itstool in this tree runs on: the help rules
# call gnumeric's tools/itstoolwrapper, which dies with "No module named lxml"
# unless the native interpreter is the one python3native points at.
DEPENDS += "gettext-native intltool-native itstool-native python3-lxml-native gtk-doc-native glib-2.0-native bison-native"

# The classes go after the DEPENDS assignments: gtk-icon-cache and mime-xdg add
# their own DEPENDS (hicolor-icon-theme, gdk-pixbuf, the GTK package,
# desktop-file-utils), and an = assignment after an inherit would erase them.
inherit autotools pkgconfig mime-xdg python3native gtk-icon-cache gsettings

# The two plugin loaders are scripting engines: --without-perl and --without-
# python take out the Perl interpreter and the Python plug-in loader. pygobject
# is not the reason for that: it exists here (openembedded-core's
# python3-pygobject_3.56.1.bb, installed on this seat) - the point is that
# gnumeric's configure probes for it by running this build's own python3,
# measured in the log as "checking for python module gi... Traceback (most
# recent call last):", so a target-side package is invisible to it, and the
# loader it would build is a plug-in importing gi at load time. gda, psiconv
# and paradox are import back-ends for a database, PSICONV and WordPerfect
# files; guile is not an option of this version at all (do_qa_configure reports
# it as unrecognised).
# The distcheck flags upstream use are the same list, which is how upstream
# builds a head of tree without those engines. --disable-introspection for the
# same reason goffice gives it: gnumeric's own introspection.m4 copy asks make
# for a g-ir-scanner-wrapper path it has no rule for.
EXTRA_OECONF = "--without-perl --without-python --without-gda --without-psiconv \
                --without-paradox --disable-introspection \
                --with-goffice-plugins-dir=${libdir}/goffice"

# The doc step renders the Yelp manual in four languages: measured in the image
# as 11M for C plus 2.8M, 2.7M and 2.7M for de, es and sv, 19M in all. The
# program that reads that tree is the Yelp viewer, and it is not installed on
# this seat, so the help stays out of the package and off the rootfs.
do_install:append() {
    rm -rf ${D}${datadir}/help
}

# gsettings ships the .gschema.xml files, gtk-icon-cache the hicolor icons and
# mime-xdg the .desktop registration; the AppData entry is what is left outside
# ${bindir}. --with-goffice-plugins-dir then installs gnumeric's own toolbar
# descriptor and module for GOffice's plug-in loader as a pair in
# ${libdir}/goffice/gnumeric, which no default split covers.
FILES:${PN} += "${datadir}/metainfo \
                ${libdir}/goffice/gnumeric"
# The sheet library is one 16M file: gnumeric builds libspreadsheet without a
# version-info soname pair, so its real name is libspreadsheet-1.12.63.so and
# that is the name the plugins under ${libdir}/gnumeric resolve at load time.
# Left alone, the default split puts it in the -dev package, which both QA
# (a non-symlink .so in a dev package) and the plugins' own dependency then
# complain about; naming it here keeps it with the program that needs it.
FILES:${PN} += "${libdir}/libspreadsheet-1.12.63.so"
# ${PN}-dev is earlier in PACKAGES than ${PN}, and its default pattern
# ${libdir}/lib*${SOLIBSDEV} claims that file first - which is how it ended up
# in the dev package, leaving the programs without their own library. The
# pattern goes back out of the dev split; the plain link name its .pc file
# uses for a compile (-lspreadsheet) stays there.
FILES:${PN}-dev:remove = "${libdir}/lib*${SOLIBSDEV}"
FILES:${PN}-dev += "${libdir}/libspreadsheet.so"
