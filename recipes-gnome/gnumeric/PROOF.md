# Gnumeric 1.12.63 and GOffice 0.10.63 - numbers for these recipes

Detail file for `recipes-gnome/gnumeric/gnumeric_1.12.63.bb`. The library it
links is written up in `recipes-gnome/goffice/PROOF.md`; the two are measured
together here because one cannot be started without the other: gnumeric's sheet
library and its toolbar both link `libgoffice-0.10.so.10`.

## What the two builds are told, and why

Both recipes pass `--disable-introspection`, and the reason is the same one,
measured twice: each ships its own copy of `introspection.m4`, and that copy asks
make for a `g-ir-scanner-wrapper` path the makefile has no rule for. GOffice
stops with

    No rule to make target '/usr/bin/g-ir-scanner-wrapper', needed by
    'GOffice-0.10.gir'

OE's own answer (`gobject-introspection.bbclass`) fixes the macro but drags the
target `gobject-introspection` package into the rootfs, which is what these
two recipes avoid. GOffice needs one further thing no other recipe here asks
for - goffice's own ITS rule pair copied into this gettext's ITS directory,
measured as the `cannot locate ITS rules for ...` stop - and `recipes-gnome/goffice/PROOF.md`
carries that story and its numbers.

Gnumeric's configure line is

    --without-perl --without-python --without-gda --without-psiconv
    --without-paradox --disable-introspection
    --with-goffice-plugins-dir=${libdir}/goffice

`--without-perl`/`--without-python` take out the two scripting *loaders* (the
Perl interpreter, and the Python one) and not the sheet. pygobject is not the
reason for that: it exists in this tree - openembedded-core's `python3-pygobject_3.56.1.bb`,
installed on the seat at 3.56.1-r0.0 - but gnumeric's configure probes for it by
running this build's own `python3`, measured in the log as
`checking for python module gi... Traceback (most recent call last):`, so a
target-side package is invisible to that probe, and the loader it would build
imports `gi` at load time; `gda`, `psiconv` and `paradox` are import back-ends for a database,
PSICONV and WordPerfect files; `guile` is not an option of this version at all
(`do_qa_configure` reports it as unrecognised). Upstream's own distcheck flags
are the same list, which is how upstream builds a head of tree without those
engines. Configure's own summary says the same in its own words:

    Python plugin support:            Disabled by request
    Introspection python support:     No, introspection disabled

and 38 plug-ins are installed anyway under `/usr/lib/gnumeric/1.12.63/plugins`
(38 `.so` files, 5 214 756 B): the `fn-*` function libraries and the other file
readers - `excel`, `lotus`, `sylk`, `xbase`, `openoffice`, `oleo`, `qpro` and
friends - while nothing for the two scripting loaders is there at all:
`find /usr/lib/gnumeric -name "*python*" -o -name "*perl*" | wc -l` answers
**0**.

The Yelp manual is deleted in `do_install:append`, and that is a measured number
rather than a guess: rendered into the image it came out at **11 M** for `C`
plus 2.8 M, 2.7 M and 2.7 M for `de`, `es` and `sv`, **19 M** in all, on a seat
whose rootfs had 1.1 G free - and the program that reads that tree, the Yelp
viewer, is not installed here.

## The packages as they came out

| Package | Bytes |
| --- | --- |
| `gnumeric_1.12.63-r0.2_arm64.deb` | 2 146 408 |
| `gnumeric-dbg` | 5 581 660 |
| `gnumeric-dev` | 89 532 |
| `gnumeric-doc` | 9 152 |
| `gnumeric-src` | 2 313 076 |
| `gnumeric-locale-*` | 62 packages |
| `libgoffice-0.10-10_0.10.63-r0.0_arm64.deb` | 1 068 624 |
| `libgoffice-0.10-dbg` | 2 164 100 |
| `libgoffice-0.10-dev` | 64 588 |
| `libgoffice-0.10-src` | 959 724 |
| `libgoffice-0.10-locale-*` | 58 packages |

On the seat, both packages are configured and `dpkg -C` is silent. `dpkg -L
gnumeric` lists **208** paths, `dpkg -L libgoffice-0.10-10` **56**. The two
libraries the sheet needs are

    /usr/lib/libspreadsheet-1.12.63.so   5 451 656
    /usr/lib/libgoffice-0.10.so.10.0.63  2 048 144

- the first named with its version because gnumeric builds it without a
version-info soname pair, and that is the name the plug-ins under
`${libdir}/gnumeric` resolve at load time. `/usr/bin/gnumeric` is a 16-byte
symlink onto `/usr/bin/gnumeric-1.12.63` (67 760), beside `ssconvert` (67 760)
and `ssgrep` (67 752). `/usr/share/gnumeric/1.12.63` occupies 244 844, the
desktop entry `org.gnumeric.gnumeric.desktop` 10 846, and six `hicolor` icons
from 16x16 to 256x256 are installed by `gtk-icon-cache`.
`dpkg -L gnumeric | grep -c gio` answers **0**: the GObject typelib directory
`/usr/lib/gio` holds only glib's own two modules, because turning introspection
off left nothing to generate there. `dpkg -L gnumeric | grep -c help` answers
**0**: the manual really is gone, and `dpkg -L gnumeric-dev` answers nothing
because the dev package is not on the seat.

`gnumeric --version` answers with the version and the two directories it will
read:

    gnumeric version '1.12.63'
    datadir := '/usr/share/gnumeric/1.12.63'
    libdir := '/usr/lib/gnumeric/1.12.63'

## The sheet round, on the panel

Two files were opened in the window: `amath.gnumeric` (46 705 B, the sheet
carrying the seat's own arithmetic set) and `proof.gnumeric` (1 040 B, ten
formula cells, md5 `57970d68c52dbbac68626c58482190df`). The window frame was
kept as `wayland-screenshot-2026-12-24_09-40-32.png` (748 998 B).

The formulas were then read back by the converter, which needs no compositor:

    ssconvert --export-type=Gnumeric_stf:stf_csv proof.gnumeric /home/weston/proof/proof.csv

`proof.csv` (263 B, md5 `076c5f25ed45a863d8aba706bfb7682f`, rc 0) is

    "Gnumeric 1.12.63 on Weston",
    ,
    expression,"computed value"
    SQRT(2),1.4142135623730951
    SIN(PI()/2),1
    SUM(B4:B5),2.414213562373095
    1/3,0.3333333333333333
    "POWER(2,10)",1024
    "COMBIN(49,6)",13983816
    UPPER('weston'),WESTON
    "IF(1<2,'yes','no')",yes
    "GCD(1071,462)",21

`SUM(B4:B5)` is the sum of the two cells above it - `SQRT(2)` plus
`SIN(PI()/2)` - so the sheet's own references are what produced 2.414213562373095
rather than a second literal. Every one of those numbers is Gnumeric's, through
`libgoffice` and `libspreadsheet`, with no Python and no Perl loaded.

`gnumeric.log` and `gnumeric-proof.log` - the window run and the converter run -
are both **0 B**.

## What this round does not prove

- The 62 + 58 locale packages are built but not installed on this seat
  (`dpkg -l | grep -c gnumeric-locale` answers 0), so the menus run in English.
- The import back-ends (`gda`, `psiconv`, `paradox`) and the scripting loaders
  are configured out, so nothing here exercises them.
- The Yelp manual is gone from the package, so help is not on the panel - the
  19 M figure above is what it would have cost, measured before it was dropped.
