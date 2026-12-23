# Patches live in this recipe's own directory, like the gstreamer bbappends in this layer.
FILESEXTRAPATHS:prepend := "${THISDIR}/${PN}:"
# GIMP 3.2.4 on a Wayland seat.
#
# Upstream gates this recipe behind REQUIRED_DISTRO_FEATURES = "x11", which
# this distro deliberately does not have.  The gate is about GTK 3's output
# drivers, not about GIMP itself: the GTK 3 built for this seat (3.24.52)
# carries a Wayland backend, so gimp talks to Weston on its own.

REQUIRED_DISTRO_FEATURES = ""

# The x11 feature entry only turns on the optional XPM file format and Xcursor.
# With it off, the XMU library upstream depends on is never referenced.
DEPENDS:remove = " libxmu"

# Upstream's defaults add a sound card, Lua and JavaScript script engines,
# ghostscript, and decoders for JPEG XL, JPEG 2000, MNG and WebP.  The seat
# wants the drawing program, so keep only the vector-icon path: librsvg plus
# shared-mime-info.
PACKAGECONFIG = "vector-icons"

# Those icons are SVG files, and gdk-pixbuf needs librsvg's loader package to
# read them; the loader does not come with the librsvg runtime library.
RDEPENDS:${PN}:append = " librsvg-gtk"

EXTRA_OEMESON:append = " -Dgi-docgen=disabled -Dvala=disabled"

# GIMP's meson files keep the script-fu plugin, its server and its interpreter
# behind "if not meson.is_cross_build()", so a cross-built GIMP has no
# gimp-script-fu-interpreter-3.0 for the shebangs in its own .scm scripts: the
# core process exits with status 1 at start-up and the UI waits for a wire
# that is already closed.  The guard is moved so only the Windows resources and
# the in-build-GIMP bookkeeping stay native.
SRC_URI:append = " file://0001-build-script-fu-for-the-target-when-cross-compiling.patch"

# Upstream meson renders the welcome splash with the GIMP it has just built:
# "splash = custom_target('gimp-splash.png', ...)" in gimp-data/images/meson.build
# runs gimp over gimp-splash.xcf.xz, which a cross build cannot do, so meta-gnome's
# do_configure:append sets build_by_default: false and nothing is installed there.
# The welcome dialog then logs on every start of the UI:
#
#   Failed to open file "/usr/share/gimp/3.0/images/gimp-splash.png": No such file
#   or directory
#
# gimp-splash.png here is upstream's own rendering of upstream's own XCF: it was
# produced with upstream's own step (gimp -nidfs gimp-splash.xcf.xz
# --batch-interpreter=python-fu-eval -b - < export-splash.py) on the seat, with
# the GIMP built from this layer, which is the same 1591x1080 image the upstream
# build would have written.  It is installed where the generated file belongs.
SRC_URI:append = " file://gimp-splash.png"

do_install:append () {
    install -m 0644 ${UNPACKDIR}/gimp-splash.png \
            ${D}${datadir}/gimp/3.0/images/gimp-splash.png
}
