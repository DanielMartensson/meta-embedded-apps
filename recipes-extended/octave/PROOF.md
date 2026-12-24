# GNU Octave 11.3.0 - numbers for this recipe

Detail file for `recipes-extended/octave/octave_11.3.0.bb`. Built `r0.1`.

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

Measured on the installed files:

    grep -ac /home/ubuntu /usr/bin/mkoctfile-11.3.0      0
    grep -ac /home/ubuntu /usr/bin/octave-config-11.3.0  0
    grep -ac /home/ubuntu /usr/lib/octave/11.3.0/liboctinterp.so.15.0.1  1

That single remaining hit is not a temporary directory: it is
`JAVA_HOME=/home/…/opt/jdk` inside the build environment Octave records in
`libinterp/build-env.cc`, on a build host that keeps a JDK there. It is outside
`${TMPDIR}`, so the `buildpaths` test does not look at it, and this recipe
leaves it rather than scrubbing an environment variable Octave thinks it is
worth reporting. `do_package_qa` passes with no issue to fix.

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

## What is not on this seat

- **No Octave graphics window.** `--without-qt --without-fltk`, and no
  `gnuplot` is installed, so a plot can be computed (`fft`, `plot`'s data) but
  nothing draws it on the panel. Octave's Qt front end would also want
  qtsvg/OpenGL and qhull; that is a separate decision with its own cost, not
  something this round leaves half-built.
- The docs (`--disable-docs`), Java (`--disable-java`), OpenMP, HDF5, Image
 Magick, PortAudio, sndfile, ARPACK, cholmod and OpenSSL are off; `qhull` is
  not in this recipe's `DEPENDS` - meta-oe carries `qhull_2020.2.bb`, so naming
  it there is how the gap would close - so the geometry functions that need a
  convex hull are lost, and configure says so in its own warning.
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
