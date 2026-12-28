# GNU Octave 11.3.0 - numbers for this recipe

Detail file for `recipes-extended/octave/octave_11.3.0.bb`: the interpreter
round, and the drawing round that followed it. The packages that later round
deployed read `octave_11.3.0-r0.4`, and that number is not pinned anywhere:
the recipe has no revision line, `bitbake -e octave` answers `PKGR="r0"`, and
the value buildhistory records is this stack's PR server counting the builds
(`NOTE: Started PRServer with DBfile: .../cache/prserv.sqlite3`), unlike the
`PKGR = "r0.1"` this round wrote by hand in the pdfcraft recipe.

## What this build is, and the one thing it needs from outside

Octave is built here as its **command-line interpreter**. `--without-qt
--without-fltk` is what makes it compilable for a Weston-only board at all:
the Qt GUI front end would otherwise pull a window system and an OpenGL path
into the recipe.

One requirement cannot live in the recipe. This stack's GCC 15.3 turns Fortran
off by default (`meta/recipes-devtools/gcc/gcc-15.3.inc` has `FORTRAN ?= ""`),
so `gcc-cross-aarch64` is configured `--enable-languages=c,c++`, `libgfortran`
is skipped with *"libgfortran needs fortran support to be enabled in the
compiler"*, and Octave's configure stops at *"configure: error: a Fortran
compiler is required to build Octave"* before it looks at any library. So the
build's `conf/local.conf` carries

    FORTRAN:forcevariable = ",fortran"

That builds `gfortran`, `libgfortran` and `libquadmath`, and because it changes
the compiler's sysroot, every C/C++ package in the image is rebuilt once: the
first round after adding it ran **3 138** tasks. With Fortran enabled, the
`--without-blas`/`--without-lapack` options are unnecessary - meta-oe's
Reference LAPACK recipe supplies `liblapack.so`/`libblas.so` and Octave's own
probes find them - and `qhull` is *not* in the option list because 11.3.0 has
no `--without-qhull` switch at all (`configure.ac:1515` only auto-detects it),
so naming it fails `do_configure`'s QA check with *"configure was passed
unrecognised options"*. qhull is absent from this sysroot and configure
warns that some geometry functions are lost.

## Two ways this build's own paths leaked, and how they were closed

Fortran first: Octave's configure ignores the distro's Fortran flags and uses
its own `-g -O2`, so `gfortran` received no debug prefix maps at all - `liboctave`'s
debug info pointed at `${B}`, and gfortran wrote its module search path, inside
`recipe-sysroot-native`, into `DW_AT_producer`. Hence

    export FFLAGS = "-g -O2 ${DEBUG_PREFIX_MAP} -gno-record-gcc-switches"

Second: Octave generates five files through `build-aux/subst-config-vals.sh`
(`default-defs.h`, `build-env.cc`, `octave-config.cc`, `mkoctfile.cc`,
`main.cc`), and what it generates copies configure's compiler flags - so the
build host's temporary directory would land inside `liboctinterp`, inside
`mkoctfile` and inside the debug-source package. `do_compile:prepend` asks
make for those five files first and then rewrites the four path prefixes in
them before the rest of the build reads them.

Measured on the installed files, counting occurrences of the build host's
own home path inside each of them:

    mkoctfile-11.3.0                0
    octave-config-11.3.0            0
    liboctinterp.so.15.0.1          0

An earlier round measured **1** in that last file: a JDK directory from the
build host's own environment, recorded by Octave in `libinterp/build-env.cc`
and compiled into `liboctinterp` as a record of its build environment. That
path lies outside `${TMPDIR}`, so the `buildpaths` test never looks at it and
no QA check names it. This recipe now empties the variable - `export JAVA_HOME
= ""`, the note on it is in the recipe - and the re-measured library on the
seat reads `JAVA_HOME=` with nothing after it.

One build-host path does survive there, and the same `strings` dump of that
library shows it: `BUILD_LDFLAGS` in the recorded environment ends in a
`--dynamic-linker=` naming the build's `sysroots-uninative` folder. It points
at no user directory, nothing on the seat reads it, and it is written here
because it is the only build path left in the installed library rather than
because anything has to be done about it. `do_package_qa` passes with no issue
to fix.

## The packages as they came out

| Package | Bytes |
| --- | --- |
| `octave_11.3.0-r0.1_arm64.deb` | 14 052 852 |
| `octave-dbg` | 121 062 980 |
| `octave-dev` | 382 392 |
| `octave-src` | 2 210 832 |

`dpkg -L octave` lists **2 092** paths. The parts that carry the language:

    /usr/lib/octave/11.3.0/liboctinterp.so.15.0.1  20 590 416
    /usr/lib/octave/11.3.0/liboctave.so.13.0.2    19 467 912
    /usr/lib/octave/11.3.0/liboctmex.so.1.0.1        133 264
    /usr/bin/octave-11.3.0                              69 032
    /usr/bin/octave-cli-11.3.0                          67 776
    /usr/bin/octave-config-11.3.0                       67 776
    /usr/bin/mkoctfile-11.3.0                          133 312

with `/usr/bin/octave`, `octave-cli` and `mkoctfile` as 13-, 17- and 16-byte
symlinks onto the versioned names. On the seat the two trees occupy 41 005 746
bytes in `/usr/lib/octave` and 21 816 408 in `/usr/share/octave` (of which the
`site/mkoctfile` part is 2 850).

The runtime libraries this build needs are installed and configured; `dpkg
-C` answers nothing:

    lapack 3.12.1-r0.0        libgfortran5 15.3.0-r0.0   libfftw/libfftwf/libfftwl 3.3.11-r0.1
    libpcre2 10.47-r0.1       libreadline8 8.3-r0.1      libstdc++6 15.3.0-r0.1
    libgcc1 15.3.0-r0.1       libz1 1.3.2-r0.0           libbz2-1 1.0.8-r0.1
    libfreetype6 2.14.3-r0.1  libc6 2.43+git0+…-r1.0      desktop-file-utils 0.28-r0.0

## The worksheet round, at the command line

`octave-worksheet.m` (1 100 B, md5 `221daae11bb6a66a85b4b606c064a9c8`) was
run twice through the packaged interpreter:

    $ octave-cli --version
    GNU Octave (aarch64-ostl-linux-gnu) version 11.3.0

    octave-cli -q --norc -f octave-worksheet.m > octave-out.txt 2> octave.log

`octave-out.txt` (192 B, md5 `52da815a5a54129455edc8bf8a25ed28`) and the CSV
it writes, `octave-proof.csv` (184 B, md5 `25d2731e7b259074ae65559bc4f2e7ff`):

    octave_version,11.3.0
    sqrt2,1.414213562373095
    sin_pi_2,1
    det_A,5.000000000000001
    product_sum,47
    fft_abs_sum,17.65685424949238
    trapz_integral,0.34375
    gcd_1071_462,21
    rank_A,2

`det_A`, `rank_A` and the LU factorisation the script also performs go to
LAPACK; `fft_abs_sum` goes to FFTW; `trapz_integral` is Octave's own
integration over `linspace(0,1,5)`. The same arithmetic set was measured through
Gnumeric (`recipes-gnome/gnumeric/PROOF.md`), where `SQRT(2)` came out 1.4142135623730951
- Gnumeric prints 16 digits of the same double, Octave 15 with its `%.16g`.

`octave.log` is **0 B**. It is not always empty, and that is how it is worth
quoting: two earlier drafts of the script left real errors in it - *"error:
sq_string cannot be indexed with ."* from a space in `x .^ 2`, and *"error:
fprintf: invalid stream number = -1"* from an `fopen` without its `"w"` - each
one pointing at the line and column. The final script is what makes it empty.

## What the interpreter round did not have

- **No way to look at a plot.** `--without-qt --without-fltk` leaves Octave
  with no compiled-in toolkit, and that round installed no drawing program
  either, so a figure could be computed and written nowhere. The last section
  of this file is the round that installs the toolkit gnuplot and measures
  what it draws; what stays impossible here - a window you can see a plot
  in - is written out there, with the GL wall quoted.
- The docs (`--disable-docs`), Java (`--disable-java`), OpenMP, HDF5, Image
  Magick, PortAudio, sndfile, ARPACK, cholmod and OpenSSL are off. `qhull`
  came in through `DEPENDS += "qhull"` in a later round, and it could only
  arrive that way: configure has no `--without-qhull` switch, it just
  auto-detects the library (`configure.ac:1515 OCTAVE_CHECK_LIB(qhull_r, ...)`),
  and passing the option answers `configure was passed unrecognised
  options: --without-qhull`. Which geometry functions that dependency bought
  on this release is in the last section.
- Octave's own split carries no locale packages at all - `ls
  tmp/deploy/deb/cortexa35 | grep -c octave-locale` answers **0**, against
  62 for gnumeric and 58 for goffice in the same directory - so the
  interpreter's messages and help are English on this seat.

## The compiler's own lines, counted

The compile log (6 578 828 B) carries **219** lines of
`Warning: Fortran 2018 deleted feature: DO termination statement which is not
END DO or CONTINUE` - all of them from the legacy Fortran Octave vendors under
`liboctave/external/`, starting at `daspk/datv.f:92:72` - and **one** C++
warning, `libinterp/parse-tree/lex.ll:2675:9: warning: comparison is always
true due to limited range of data type [-Wtype-limits]`, inside the
flex-generated lexer. Both are upstream code, and neither is patched here:
they are the compiler's opinion about Octave's own sources, not this recipe's,
and the runtime log above is empty.
## The drawing half, and the one wall it is drawn against

The round that added

    RDEPENDS:${PN} += "gnuplot"

Octave's front-end half cannot be built on a Weston-only board, and that is
not a preference in this recipe either. The configure output says so twice,
verbatim:

    configure: WARNING: The libraries needed for OpenGL graphics were not found.
    configure: WARNING: Creating plots is still possible if gnuplot is installed.

The second of those two sentences is the reason for the line above: as of this
release there is no `--with-gnuplot` switch to hand configure, because the
toolkit is chosen at run time. `scripts/plot/util/graphics_toolkit.m` lines
49-56 try `qt`, then `fltk`, then whatever else `available_graphics_toolkits
()` returns, so with both compiled-out toolkits gone and gnuplot on `PATH`
gnuplot is the toolkit new figures get without a single call to `graphics_tool`
anywhere.

### What the front end would need, read out of the release being built

The tarball this recipe builds was unpacked on the build host and read rather
than reasoned about. Three things came out of it.

`configure.ac` accepts a Qt 6 front end - line 1988 in the Qt block is

    QT_VERSIONS="6 5"

so this is not a release that only knows Qt 5, and `meta-qt6` is in this layer's
neighbourhood, so a Qt is buildable here at all. Where the front end lives in
this release is not `src/qt` - that directory does not exist in the 11.3.0
archive at all, `tar -tzf octave-11.3.0.tar.gz | grep -c src/qt/` answering `0` -
it is `libgui/`, with `octave-11.3.0/libgui/graphics/qt-graphics-toolkit.cc` as
the toolkit's entry and `octave-11.3.0/src/main-gui.cc` as the second `main`.

What it insists on is desktop OpenGL, twice over. `m4/acinclude.m4`'s
`OCTAVE_CHECK_LIB_OPENGL` checks the headers `GL/gl.h`, `OpenGL/gl.h` then
`GL/glu.h`, and its probe program is

    GLint par; glGetIntegerv (GL_VIEWPORT, &par);

and `libgui/graphics/GLCanvas.{cc,h}` is the widget every figure window embeds.
The recipe's own configure line, from `log.do_configure`, says what this build
was told:

    --without-qt --without-opengl --without-fltk

and the summary it printed is `Build Octave Qt GUI: no`, with the warning
quoted above sitting beside it. So the GUI half is switched off here for the
reason the wall below gives, and switching it on would mean handing this
machine a desktop `libGL` and a desktop-GL context.

### Reading the front end itself, to be sure the wall is real and not a flag

The release's own header decides what the front end compiles against.
`octave-11.3.0/libinterp/corefcn/oct-opengl.h`, lines 31-48:

    #if defined (HAVE_OPENGL)
    #  if defined (HAVE_GL_GL_H)
    #    include <GL/gl.h>
    ...
    #  if defined (HAVE_GL_GLU_H)
    #    include <GL/glu.h>
    ...
    #  if defined (HAVE_GL_GLEXT_H)
    #    include <GL/glext.h>

There is no `#else` branch for a GL ES build: this release has one GL front end,
and it is desktop GL. Two more pieces of the same half, read from this release
rather than assumed:

* `libgui/graphics/GLCanvas.h` includes `QOffscreenSurface`, `QOpenGLContext`,
  `QOpenGLFramebufferObject` and `QOpenGLWidget`, and `qopengl-functions.h` holds
  a `QOpenGLFunctions_1_1 m_glfcns` member (line 451) - Qt's own fixed-function
  compatibility binding, which asks the driver for a desktop-GL context; this
  board's EGL answers `OpenGL_ES OpenVG` and refuses that request, the same
  `[300c]` refusal PdfCraft's OpenGL half meets and survives.
* `configure.ac` line 2145 needs `gl2ps.h` to print OpenGL graphics, with its
  own warning "gl2ps library not found.  Printing of OpenGL graphics will be
  disabled." This tree has no gl2ps recipe: the only thing by that name in any
  layer is `openembedded-core/meta/files/common-licenses/GL2PS`, a licence text.

And the failure is a warning, not an error: `configure.ac` 1924-1927 reads

    OCTAVE_CHECK_LIB_OPENGL
    if test -z "$OPENGL_LIBS"; then
      warn_opengl_libs="OpenGL libs (GL and GLU) not found.  OpenGL graphics will be disabled."

so `--with-qt` on this machine would build a Qt front end whose graphics canvas
is not compiled at all. That is why the recipe says `--without-qt`: a front end
with no canvas is not a GUI worth shipping, and the lines above name what would
have to arrive first - a desktop `libGL` with its headers for cortexa35, and
gl2ps. What is already there needs no apology: `dpkg -l` on the seat lists
`qtbase 6.11.3-r0.0`, and `/usr/lib/libQt6Core.so.6.11.3` is on disk, so Qt 6
itself is not the missing half.

### Why the sentence about OpenGL is not going to be fixed here

`openembedded-core/meta/recipes-graphics/mesa/mesa-gl.bb` is the recipe this
stack would get a desktop GL from, and it is not built here: its own
`SUMMARY += " (OpenGL only, no EGL/GLES)"`, its comment says "At least one DRI
rendering engine is required to build mesa", and the engine it appends is added
only for x86, x86-64 and i686.

It is pinned to that provider by the vendor's machine include,
`meta-st/meta-st-stm32mp/conf/machine/include/gpu_vivante.inc` line 47:

    PREFERRED_PROVIDER_virtual/libgl ?= "${@bb.utils.contains('PREFERRED_PROVIDER_virtual/egl','mesa','mesa','mesa-gl',d)}"

and because this machine's `virtual/egl` is the Vivante userland rather than
`mesa`, the pin resolves to `mesa-gl`. Asking for the other Mesa in this tree
gets that answer back verbatim:

    $ bitbake mesa
    ERROR: Nothing PROVIDES 'mesa'
    mesa was skipped: PREFERRED_PROVIDER_virtual/libgl set to mesa-gl, not mesa

The other recipe does exist - `mesa/mesa.bb`, `PV = "26.0.5"`, meson-based,
its `GLPROVIDES` line holding `virtual/libgl` whenever `opengl` is in
`PACKAGECONFIG`, which `DISTRO_FEATURES = "opengl wayland"` turns on - so the
desktop-GL half is not absent from this tree, only not the provider this machine
picks. Overriding that pin is a machine-level decision rather than a line in
this recipe, and it has not been measured here: Mesa 26.0.5 cross-built for
cortexa35 with `-Dopengl=true`, then asked to be handed a context by the Vivante
driver, is a chain nothing in this layer has run, on an image already at 85% of
its rootfs. Its `PLATFORMS` come from
`filter('PACKAGECONFIG','x11 wayland')`, and the GLU half this stack has at
all, `meta/recipes-graphics/mesa/libglu_9.0.3.bb`, declares
`REQUIRED_DISTRO_FEATURES = "x11 opengl"` while this distro runs
`DISTRO_FEATURES = "opengl wayland"`. The sysroot's only GL headers are
`GLES/gl.h` and `GLES3/gl3.h`. And on the seat the GL that exists is the
Vivante stack - `libEGL.so`, `libGLESv1_CM.so`, `libGLESv2.so`, no `libGL.so`
- with weston's own log line reading

    EGL client APIs: OpenGL_ES OpenVG

which is the same wall PdfCraft's window meets from its side, the `[300c]`
refusal in `recipes-support/pdfcraft/PROOF.md`. A desktop-GL `libGL.so`
built by mesa would still have to be handed a desktop-GL context by that
driver, and it does not offer one, so the Qt front end is not a missing
option in this recipe but a missing half of the board.

### gnuplot, as this tree builds it

`meta-oe/recipes-extended/gnuplot/gnuplot_6.0.3.bb` (`LICENSE = "gnuplot"`,
`DEPENDS = "${BPN}-native gd readline"`) builds without a window system;
its own summary says which terminals survive the cross build:

      x11 (X Window System) :   no (requires X libraries)
      cairo-based pdf png  : yes
      Readline library: GNU readline library with  -lncurses

so the interactive x11 terminal is off and the cairo raster/vector terminals
are on. On the seat: `gnuplot 6.0.3-r0.0` 857 904 B pulling `libgd3_2.3.3-r0.0`
90 840 B, `gnuplot --version` answering `gnuplot 6.0 patchlevel 3`, and
`gnuplot-x11` 1 496 B, empty, as it must be with x11 off.

### Measured on the seat

`available_graphics_toolkits ()` returns one name, `gnuplot`, and a new
figure's `graphics_toolkit ()` is `gnuplot`; `plot (1:3)` exits 0. Octave's
own warning fires every time, in its own words, and is not this layer's to
fix:

    warning: using the gnuplot graphics toolkit is discouraged
    ...
    The qt toolkit is recommended instead.

The drawing then works: `print (f, "-dsvg", ...)` wrote `octave-plot.svg`,
70 139 B, `<title>Gnuplot</title>` and 167 `<path>` elements in it, i.e. the
curves are gnuplot's cairo output rather than a placeholder box. gnuplot's
cairo PNG terminal on its own writes a real file too: `gnuplot-cairo.png`,
29 767 B, the `PNG` magic in its first bytes.

`print (f, "-dpng", ...)` and `-deps` do not. They stop inside
`__ghostscript__ at line 68`, and this is the honest gap of the drawing
half on this seat: the raster paths hand their work to Ghostscript, which
`openembedded-core/meta/recipes-extended/ghostscript/ghostscript_10.06.0.bb`
(`LICENSE = "AGPL-3.0-or-later"`) provides but this image does not install
(`dpkg-query: no packages found matching ghostscript`), and the rootfs at
`633M free (85%)` is not a place to spend on it unasked. The vector path is
the one that works here; say so rather than list a plot format that does not.

### The numbers this interpreter produced

From the worksheet run on the board, all of them Octave's own
(`det`/`trace` on a 4×4 integer matrix, `singvals`, `fft` round-trip, a
2000×2000 busy sum sampled from `/proc`):

    det=286 trace=13
    singvals -0.851865 0.242941 -0.281808
    fft mag2=31.734467 round-trip err=2.78e-16
    busy sums 2.00003e+09, VmRSS 105 512 kB, exit 0

the linear algebra going through `-lblas` and `-llapack` exactly as the
configure summary reports (`BLAS libraries: -lblas`, `LAPACK
libraries: -llapack`), and `liboctinterp.so.15` on the board naming
`libblas.so.3`, `liblapack.so.3`, `libfftw3.so.3` and
`libwayland-client.so.0` in its `NEEDED`.

The geometry functions `DEPENDS = "... qhull"` buys are fewer than one
would expect from the function list, and that is worth recording because a
worksheet written against Octave's documentation failed on it: what this
11.3.0 install has is `convhull` (`/usr/share/octave/11.3.0/m/geometry/convhull.m`),
`convhulln` (`.oct`), `dsearchn` and the deprecated `dsearch`, and what it
does *not* have is `dela2`, `delaunage` or `triangulate` (`error:
'triangulate' undefined`), while `dsearch` needs its five-argument form
(`error: Invalid call to dsearch.  Correct usage is: ... IDX = dsearch (X, Y, TRI, XI, YI)`).
Measured with the names that exist: `convhull=5 convhulln=4 dsearchn=5`.

`mkoctfile-11.3.0` is installed and asks for a compiler this image does not
carry - `exit=127`, `sh: g++: not found`, `dev packages installed: 0` - so
compiling an `.oct` function is a build-host activity here, exactly as it is
on a desktop distribution without a dev package installed.
