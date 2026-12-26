# GNU Octave: a math programming language, built here as its command line
# interpreter - the sheet of numbers, the linear algebra through LAPACK, the
# transforms through FFTW, and mkoctfile for compiled functions. Its Qt front end
# is not built here, and the reason is measured rather than a preference: the
# window's graphics toolkit needs desktop OpenGL, which this stack has no way to
# give it and this board has no way to run. See the note on --without-opengl below.
#
# One build-side requirement sits outside this recipe, and it is carried by the
# layer rather than by a hand-edited build configuration: this stack's GCC 15.3
# turns Fortran off by default (meta/recipes-devtools/gcc/gcc-15.3.inc has
# "FORTRAN ?= ""), so gcc-cross gets no gfortran and the libgfortran recipe is
# skipped with "libgfortran needs fortran support to be enabled in the compiler".
# Octave's configure does not care about --without-blas: it stops at "configure:
# error: a Fortran compiler is required to build Octave" before any library
# check, because Octave compiles its own vendored Fortran (liboctave/external/
# amos and cgt sources go into liboctave). conf/layer.conf in this layer now
# carries
#     FORTRAN ?= ",fortran"
# a weak assignment, so a distro that turns Fortran off deliberately keeps its
# own choice and only says so at configure time; for this distro it builds gfortran,
# libgfortran and libquadmath and changes the compiler sysroot, so every C/C++
# package in the image is rebuilt once after the line first appears.
SUMMARY = "GNU Octave: a high-level language for numerical computations"
DESCRIPTION = "GNU Octave is a high-level interpreted language, primarily \
  intended for numerical computations. It provides capabilities for the \
  modeling, analysis, and visualization of data. Installed here as its command \
  line interpreter: the Qt front end needs desktop OpenGL, which this stack \
  cannot build for and this board's driver does not publish - see the note on \
  --without-opengl below."
HOMEPAGE = "https://www.gnu.org/software/octave/"
LICENSE = "GPL-3.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=1ebbd3e34237af26da5dc08a4e440464"

SRC_URI = "${GNU_MIRROR}/octave/octave-${PV}.tar.gz \
           file://0001-configure-name-the-language-fontconfig-s-own-check-is-written-in.patch"
SRC_URI[sha256sum] = "cb589feb3cef84d134854683718c9c13e0b471ea916d0761be7a8c4e261a32d1"

# One patch, filed in octave/ beside this recipe rather than next to it: in this
# release a file:// entry is looked for in ${THISDIR}/${BPN}, ${THISDIR}/files and
# the machine-specific variants, not in ${THISDIR} itself, and a patch placed
# where it is not searched stops the build at parse time with
#   Unable to get checksum for octave SRC_URI entry ...: file could not be found
# followed by the list of paths it did try. pdfcraft's patch sits the same way.
#
# The patch is about a check that cannot pass as written. The sysroot carries the
# library, its header and its pkg-config file, and the cross compiler links it
# on its own, yet configure answers "Fontconfig library not found. OpenGL graphics
# will not be fully functional." because the conftest generated for it is written
# in C++ and handed to the C compiler, which config.log records:
#   conftest.c:638:1: error: unknown type name 'namespace'
#     638 | namespace conftest {
# Octave's own macro makes the language an argument (m4/acinclude.m4:931 defines
# OCTAVE_CHECK_LIB, whose body reads m4_ifnblank([$6], [AC_LANG_PUSH($6)]) ...
# and pops it again), and the fontconfig call at configure.ac:1975 passes that
# argument empty. Naming C asks for the language the library is written in; the
# check then passes, $FONTCONFIG_LIBS joins LIBOCTINTERP_LINK_DEPS
# (configure.ac:3185) and the warning leaves the log.

# What was measured and then dropped, so this is not rediscovered by hand:
# the Qt front end was switched on in a full round (DEPENDS on qtbase/qttools/
# qt5compat/qtsvg plus qtbase-native/qttools-native, and a patch to libgui's
# vendored KDE pty code) and everything configure asked for came back yes -
#   Build Octave Qt GUI:  yes (version: 6)
# with the vendored pty file compiling after three hunks (kpty.cpp needs the
# openpty branch its own AC_SEARCH_LIBS check never enables, since that probe
# does not include <pty.h> where glibc declares it and this GCC calls an implicit
# declaration an error, plus QString::sprintf and a bare endl that Qt 6 removed).
# libgui's graphics toolkit then stopped the build:
#   libgui/graphics/gl-select.h:84:12: error: 'GLuint' was not declared in this scope
#   libgui/graphics/gl-select.cc:39:26: error: 'GL_PROJECTION_MATRIX' was not declared
#   ... 17 errors in that pair of files
# because Octave's OpenGL check (m4/acinclude.m4:1519, headers GL/gl.h and GL/glu.h,
# line 1596 AC_CHECK_LIB([GL], [glEnable], [OPENGL_LIBS="-lGL -lGLU"])) is what
# declares those types, and the toolkit is compiled whenever the GUI is. This stack
# has no desktop GL for it: the sysroot's only GL headers are GLES/gl.h and GLES3/gl3.h
# from the board's own driver package, and the GLU half here is
# meta/recipes-graphics/mesa/libglu_9.0.3.bb, which says REQUIRED_DISTRO_FEATURES =
# "x11 opengl" while this distro's DISTRO_FEATURES are "opengl wayland" - no x11.
# On the seat there is no libGL.so to link against either, in /usr/lib or /vendor/lib:
# only libEGL.so, libGLESv1_CM.so and libGLESv2.so, which is why weston runs with
# --renderer=gl and why FeatherPad draws through Qt's EGL path.

DEPENDS = "bison-native flex-native gperf-native python3-native readline \
           libpcre2 zlib bzip2 fftw fontconfig freetype lapack"

# qhull_r is the reentrant Qhull library, and Octave's check for it looks first for
# the header at libqhull_r/libqhull_r.h (configure.ac:1515), which is exactly where
# meta-oe's qhull_2020.2 installs it: this build's qhull-dev carries
# usr/include/libqhull_r/geom_r.h, ... and the library. Without it configure warns
#   Qhull library not found.  This will result in loss of functionality for
#   some geometry functions.
# which is a real loss on a math language: convhull, dela, dela2, triangulate and
# the Voronoi helpers go through it.
DEPENDS += "qhull"

# Wayland itself is not decoration either: Octave 11.3 asks for the Wayland client
# (configure.ac:1890, OCTAVE_CHECK_LIB(wayland-client, ... [wayland-client.h],
# [wl_display_connect])) and puts $WAYLAND_CLIENT_LIBS into liboctinterp's link
# line (configure.ac:3185), so this recipe names the dependency instead of
# reaching it through another recipe's sysroot. Whether that library shows up in
# the finished package's own Depends is read from the build, not assumed here.
DEPENDS += "wayland"

# No Qt in DEPENDS: the GUI half that would need it is off, for the OpenGL reason
# written out above the patch notes. For the record, this tree does satisfy every
# Qt module Octave's own check asks for (m4/acinclude.m4:2232 names them for Qt
# 6), and with qtbase, qttools, qt5compat, qtsvg and both -native halves on the
# list the check passed in the round described there:
#   checking Qt version 6 ... yes
#   Qt GUI libraries: -lQt6Help -lQt6Sql -lQt6Network -lQt6OpenGLWidgets
#                     -lQt6OpenGL -lQt6PrintSupport -lQt6Widgets -lQt6Gui
#                     -lQt6Xml -lQt6Core5Compat -lQt6Core
# which is why the failure was never about Qt packaging here.  The one recipe in
# this whole tree that could name a desktop GL is
# openembedded-core/meta/recipes-graphics/mesa/mesa-gl.bb, which reads
#   SUMMARY += " (OpenGL only, no EGL/GLES)"
#   PROVIDES = "virtual/libgl virtual/mesa"
# and is not taken, for a reason that has nothing to do with this recipe's taste:
# its own comment above PACKAGECONFIG says "At least one DRI rendering engine is
# required to build mesa", and the engines that file appends are `libclc gallium-
# llvm intel amd nouveau svga` for x86, x86-64 and i686 only, while PLATFORMS there
# come from `bb.utils.filter ('PACKAGECONFIG', 'x11 wayland')` and this distro asks
# for neither. It has not been built here, and the deciding fact is the run time
# anyway: that libGL would need a GL context of its own, while the board's only
# EGL is the Vivante driver advertising OpenGL_ES, which is why weston on this seat
# runs `--renderer=gl` on GLES and Qt draws through EGL. A software-desktop-GL
# Octave window has nowhere to be created in.

# What this package does instead, so that the drawing half is installed rather
# than merely announced. With the GL libs absent Octave's configure prints, from
# the block at configure.ac:3570 (`if test $opengl_graphics = no`),
#   The libraries needed for OpenGL graphics were not found.
#   Creating plots is still possible if gnuplot is installed.
# gnuplot is that second toolkit, and Octave picks it by itself:
# scripts/plot/util/graphics_toolkit.m lines 49-56 try "qt", then "fltk", then
# whatever else `available_graphics_toolkits ()` returns, so with all three
# compiled-out toolkits gone and gnuplot on PATH, gnuplot is the default for new
# figures without any call to `graphics_tool` at all. meta-oe supplies the program
# (meta-oe/recipes-extended/gnuplot/gnuplot_6.0.3.bb, `DEPENDS = "${BPN}-native
# gd readline"`, recipes for `gd`, `cairo` and `pango` all present in this tree)
# and its PACKAGECONFIG default is `cairo` plus only the `x11` a distro asks for,
# so this build gets gnuplot's cairo file output and not its X11 display terminal
# (a separate `${PN}-x11` package in that recipe, "X11 display terminal for Gnuplot.").
# A figure on this seat is therefore written out as an SVG or PNG and looked at
# as a file; live axes in a window is the half this stack does not have, and
# PROOF.md keeps the files this round produced.
RDEPENDS:${PN} += "gnuplot"

inherit autotools pkgconfig mime-xdg

# --without-qt rather than --with-qt=6, and not the option left out: configure
# would otherwise choose the Qt major version itself (configure.ac:1982, "choose
# default depending on compiler support") and then build the front end, which
# cannot compile here - the graphics toolkit needs desktop GL, documented above
# with the 17 errors in libgui/graphics/gl-select.{h,cc} that say so.
#
# --without-blas/--without-lapack are NOT here: with Fortran enabled the
# meta-oe Reference LAPACK recipe gives liblapack.so/libblas.so and Octave's
# own BLAS/LAPACK probes find them.
#
# --without-opengl is not a preference either. Octave's OpenGL graphics check
# (m4/acinclude.m4:1519 for the headers GL/gl.h and GL/glu.h, and line 1596
# AC_CHECK_LIB([GL], [glEnable], [OPENGL_LIBS = "-lGL -lGLU"])) cannot pass in
# this stack: the GLU half here is meta/recipes-graphics/mesa/libglu_9.0.3.bb,
# which declares REQUIRED_DISTRO_FEATURES = "x11 opengl" while this distro runs
# Wayland with DISTRO_FEATURES = "opengl wayland" and no x11, so it is not
# buildable, and the sysroot's only GL headers are GLES/gl.h and GLES3/gl3.h,
# which come from the board's driver package. And the board's own GL is the
# Vivante stack: /usr/lib on the seat carries libEGL.so, libGLESv1_CM.so and
# libGLESv2.so from gcnano-userland-multi-binary-stm32mp and no libGL at all,
# which is why weston runs with --renderer=gl and FeatherPad draws through Qt's
# EGL path. Without the option configure warns
#   OpenGL libs (GL and GLU) not found.  OpenGL graphics will be disabled.
# and carries on: the same sentence is true with or without the switch, and the
# switch is what keeps it a stated choice rather than an unexplained warning.
EXTRA_OECONF = "--without-qt --without-opengl --without-fltk --without-hdf5 --without-magick \
                --without-portaudio --without-sndfile --without-arpack \
                --without-cholmod --without-openssl \
                --disable-docs --disable-java --disable-openmp \
                --disable-rapidjson"

# Qhull is not in that list because 11.3.0 has no --without-qhull switch:
# configure only auto-detects it (configure.ac:1515 OCTAVE_CHECK_LIB(qhull_r,
# ...)), and passing the option fails do_configure's QA check with
# "configure was passed unrecognised options: --without-qhull". The dependency
# above is what closes its warning instead.
#
# --disable-docs is a choice, and configure then warns
#   building documentation disabled; make dist will fail.
# which costs nothing on this board: the seat reads help() and docstring
# through Qt's Help library (0002 aside, that is the QHelpEngine in
# libgui/src/documentation.h), not through an installed info page.
#
# The optional libraries this stack cannot give are named here so the warnings
# configure still prints are not read as something this recipe could have
# switched on. Searched for by name across every layer in this tree, none of
# these is carried: qscintilla, glpk, gl2ps, qrupdate, sundials, umfpack, cxsparse
# and the AMD family (AMD, CAMD, COLAMD, CCOLAMD, SPQR). Their warnings, verbatim
# from this build's configure log, and what each costs on the seat, are written
# out in PROOF.md:
#   QScintilla library not found; disabling built-in Qt GUI editor
#   GLPK library not found.  The glpk function for solving linear programs will be
#     disabled.
#   gl2ps library not found.  Printing of OpenGL graphics will be disabled.
#   qrupdate not found.  The QR & Cholesky updating functions will be slow.
#   SUNDIALS NVECTOR serial library not found.  The solvers ode15i and ode15s
#     will be disabled.
#   AMD, CAMD, COLAMD, CCOLAMD, SPQR, CXSparse, UMFPACK library not found. This
#     will result in some lack of functionality for sparse matrices.
# fontconfig was on that list too; 0002 is why it is not on it any more.

# Octave's configure drops the distro's Fortran flags and just uses its
# "-g -O2" default, so gfortran got no debug prefix maps (liboctave's debug
# info pointed at ${B}) and recorded its module search path inside
# recipe-sysroot-native in DW_AT_producer. Give Fortran the same maps as
# C/C++ and stop it recording compiler switches. Measured in the compile log:
# with these flags the 219 "Fortran 2018 deleted feature: DO termination
# statement" notices gfortran 15 prints for the vendored liboctave/external
# sources are the only Fortran output left, and no build-host path reaches
# liboctave.
export FFLAGS = "-g -O2 ${DEBUG_PREFIX_MAP} -gno-record-gcc-switches"

# Octave generates five build files through build-aux/subst-config-vals.sh
# (default-defs.h, build-env.cc, octave-config.cc, mkoctfile.cc and main.cc),
# and the generated text copies configure's compiler flags, so the build
# host's temporary directory would otherwise end up in liboctinterp, mkoctfile
# and the debug source package. Ask make for those five files first, then
# scrub the paths before the rest of the build sees them.
do_compile:prepend() {
    # Out-of-tree make writes generated operator headers into ${B}/liboctave
    # subdirectories before anything creates them; the meta-oe Octave recipe
    # makes the same four directories here.
    for folder in liboctave/operators liboctave/numeric liboctave/array liboctave/util; do
        mkdir -p ${B}/${folder}
    done

    oe_runmake libinterp/corefcn/default-defs.h libinterp/build-env.cc \
        src/octave-config.cc src/mkoctfile.cc src/main.cc

    sed -i \
        -e "s|${RECIPE_SYSROOT_NATIVE}||g" \
        -e "s|${RECIPE_SYSROOT}||g" \
        -e "s|${WORKDIR}|/usr/src/octave|g" \
        -e "s|${TMPDIR}|/opt/octave-build|g" \
        ${B}/libinterp/corefcn/default-defs.h \
        ${B}/libinterp/build-env.cc \
        ${B}/src/octave-config.cc \
        ${B}/src/mkoctfile.cc \
        ${B}/src/main.cc
}

# The one environment variable that gets into the shipped libraries by itself:
# configure.ac:2581 is AC_ARG_VAR([JAVA_HOME]), configure reads it from the
# environment, and build-env.cc - compiled into liboctinterp - records it. A
# build host that has a JDK in its own environment therefore put that host's
# home directory on the seat: the finished liboctinterp.so.15.0.1 on this board
# carried its JDK path in JAVA_HOME after every path map in this recipe
# was in place, and no QA check named it because it lies outside TMPDIR. Java
# support is switched off here, so the value is emptied: the recipe says what
# this build needs, rather than copying whatever the machine building it happens
# to have exported.
export JAVA_HOME = ""

# Octave installs its application icon, AppStream entry and desktop file even
# with the Qt front end off, and all three need naming here or do_package reports
# them unshipped.
FILES:${PN} += "${libdir}/octave ${datadir}/octave \
                ${datadir}/icons/hicolor ${datadir}/metainfo \
                ${datadir}/applications"
# The unversioned liboctave/liboctinterp/liboctmex .so symlinks belong in the dev
# package like the upstream meta-oe recipe; the versioned libraries stay in the
# main package, which is what the seat installs.
FILES:${PN}-dev += "${libdir}/octave/${PV}/lib*${SOLIBSDEV}"
