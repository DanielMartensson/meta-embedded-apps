# MyPaint brush presets for a GIMP seat.
#
# GIMP 3.x loads the MyPaint presets from mypaint-data/2.0/brushes on start-up
# (strace shows it opening every entry of that tree), and the presets shipped
# here are the v2 series.  Twelve of them modulate settings through
# "surfacemap_x" and "surfacemap_y", inputs that only exist in the unfinished
# libmypaint 2.x series: the 1.6.1 release linked here has never heard of them,
# reports each one and then ignores it.  That is the source of the
#
#   Warning: Unknown input_id: -1 for input: surfacemap_x
#
# twelve times on every start of GIMP, both in the GUI and in batch runs.
# libmypaint's own 1.x branch has no surface map support even at its tip, and
# GIMP's meson files still ask for the 1.x API, so updating the library is not
# an option: the two dead entries are dropped from the installed presets instead.
# The presets paint exactly as they did before - the values were never read -
# and the log goes quiet.
#
# A bbappend's file:// entries are searched in the bbappend's own recipe-name
# directory only once FILESEXTRAPATHS points there, which is what the line
# below does (same shape as this layer's gstreamer bbappends).  The unpacked
# copy is then read from ${UNPACKDIR}, like everywhere else in this layer.
FILESEXTRAPATHS:prepend := "${THISDIR}/${PN}:"

SRC_URI:append = " file://strip-unsupported-brush-inputs.py"

inherit python3native

do_install:append () {
    python3 ${UNPACKDIR}/strip-unsupported-brush-inputs.py \
            "${D}${datadir}/mypaint-data/2.0/brushes"
}
