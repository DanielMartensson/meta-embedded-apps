# GNU Octave: a math programming language, built here as its command line
# interpreter. The Qt/GUI half is switched off (see the notes below) so the
# build needs no window system at all, which is how it can be compiled for a
# Weston-only board at all.
#
# One build-side requirement sits outside this recipe: this stack's GCC 15.3
# turns Fortran off by default (meta/recipes-devtools/gcc/gcc-15.3.inc has
# "FORTRAN ?= ""), so gcc-cross gets no gfortran and libgfortran is skipped with
# "libgfortran needs fortran support to be enabled in the compiler". Octave's
# configure does not care about --without-blas: it stops at "configure: error:
# a Fortran compiler is required to build Octave" before any library check.
# The build's conf/local.conf therefore carries
#     FORTRAN:forcevariable = ",fortran"
# which builds gfortran, libgfortran and libquadmath and changes the compiler
# sysroot, so every C/C++ package in the image is rebuilt once.
SUMMARY = "GNU Octave: a high-level language for numerical computations"
DESCRIPTION = "GNU Octave is a high-level interpreted language, primarily \
  intended for numerical computations. It provides capabilities for the \
  modeling, analysis, and visualization of data. The package installed here \
  is the command line interpreter; the Qt GUI front end is switched off."
HOMEPAGE = "https://www.gnu.org/software/octave/"
LICENSE = "GPL-3.0-or-later"
LIC_FILES_CHKSUM = "file://COPYING;md5=1ebbd3e34237af26da5dc08a4e440464"

SRC_URI = "${GNU_MIRROR}/octave/octave-${PV}.tar.gz"
SRC_URI[sha256sum] = "cb589feb3cef84d134854683718c9c13e0b471ea916d0761be7a8c4e261a32d1"

DEPENDS = "bison-native flex-native gperf-native python3-native readline \
           libpcre2 zlib bzip2 fftw fontconfig freetype lapack"

inherit autotools pkgconfig mime-xdg

# --without-blas/--without-lapack are NOT here: with Fortran enabled the
# meta-oe Reference LAPACK recipe gives liblapack.so/libblas.so and Octave's
# own BLAS/LAPACK probes find them.
EXTRA_OECONF = "--without-qt --without-fltk --without-hdf5 --without-magick \
                --without-portaudio --without-sndfile --without-arpack \
                --without-cholmod --without-openssl \
                --disable-docs --disable-java --disable-openmp \
                --disable-rapidjson"

# Qhull is not in that list because 11.3.0 has no --without-qhull switch:
# configure only auto-detects it (configure.ac:1515 OCTAVE_CHECK_LIB(qhull_r,
# ...)), and passing the option fails do_configure's QA check with
# "configure was passed unrecognised options: --without-qhull". qhull is absent
# from this recipe's sysroot because it is not in DEPENDS - meta-oe carries
# qhull_2020.2.bb, so adding that name is the way to close it - and configure
# then warns that some geometry functions are lost. Left as it is for this
# round: the interpreter's own arithmetic, LAPACK and FFTW paths are the ones
# the seat's worksheet exercises.

# Octave's configure drops the distro's Fortran flags and just uses its
# "-g -O2" default, so gfortran got no debug prefix maps (liboctave's debug
# info pointed at ${B}) and recorded its module search path inside
# recipe-sysroot-native in DW_AT_producer. Give Fortran the same maps as
# C/C++ and stop it recording compiler switches.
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

# Octave installs its application icon and AppStream entry even with the Qt
# GUI disabled; both need naming here or do_package reports them unshipped.
FILES:${PN} += "${libdir}/octave ${datadir}/octave \
                ${datadir}/icons/hicolor ${datadir}/metainfo"
# The unversioned liboctave/liboctinterp/liboctmex .so symlinks belong in
# the dev package like the upstream meta-oe recipe; the versioned libraries
# stay in the main package.
FILES:${PN}-dev += "${libdir}/octave/${PV}/lib*${SOLIBSDEV}"
