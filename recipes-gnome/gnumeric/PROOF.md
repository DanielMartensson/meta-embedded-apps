# Gnumeric and GOffice: the record

Detail file for the Gnumeric recipe under `recipes-gnome/gnumeric/`. The
library it links is written up in `recipes-gnome/goffice/PROOF.md`; the two
are measured together here because one cannot be started without the other:
Gnumeric's sheet library and its toolbar both link the GOffice library.

## What the two builds are told, and why

Both recipes pass `--disable-introspection`, and the reason is the same one,
measured twice: each ships its own copy of `introspection.m4`, and that copy
asks make for a `g-ir-scanner-wrapper` path the makefile has no rule for.
GOffice stops with:

    No rule to make target '/usr/bin/g-ir-scanner-wrapper', needed by
    'GOffice-0.10.gir'

OE's own answer (`gobject-introspection.bbclass`) fixes the macro but drags
the target `gobject-introspection` package into the rootfs, which is what
these two recipes avoid. GOffice needs one further thing no other recipe here
asks for - goffice's own ITS rule pair copied into this gettext's ITS
directory, measured as the `cannot locate ITS rules for ...` stop - and
`recipes-gnome/goffice/PROOF.md` carries that story.

Gnumeric's configure line is:

    --without-perl --without-python --without-gda --without-psiconv
    --without-paradox --disable-introspection
    --with-goffice-plugins-dir=${libdir}/goffice

`--without-perl`/`--without-python` take out the two scripting *loaders* (the
Perl interpreter, and the Python one) and not the sheet. pygobject is not the
reason for that: it exists in this tree - openembedded-core's pygobject recipe,
installed on the seat - but Gnumeric's configure probes for it by running this
build's own `python3`, measured in the log as `checking for python module
gi... Traceback (most recent call last):`, so a target-side package is
invisible to that probe, and the loader it would build imports `gi` at load
time. `gda`, `psiconv` and `paradox` are import back-ends for a database,
PSICONV and WordPerfect files; `guile` is not an option of this version at all
(`do_qa_configure` reports it as unrecognised). Upstream's own distcheck flags
are the same list, which is how upstream builds a head-of-tree without those
engines. Configure's own summary says the same in its own words:

    Python plugin support:            Disabled by request
    Introspection python support:     No, introspection disabled

and the plug-ins are installed anyway under `/usr/lib/gnumeric/` (in the
versioned plugin directory): the `fn-*` function libraries and the other file
readers - `excel`, `lotus`, `sylk`, `xbase`, `openoffice`, `oleo`, `qpro` and
friends - while nothing for the two scripting loaders is there at all: a
search for Python or Perl modules under the Gnumeric library directory finds
nothing.

The Yelp manual is deleted in `do_install:append`, and that is a measured
decision rather than a guess: it adds the manual for `C` plus `de`, `es` and
`sv` to a rootfs with little room, and the program that reads that tree, the
Yelp viewer, is not installed here.

## The packages as they came out

The build produces `gnumeric`, `gnumeric-dbg`, `gnumeric-dev`, `gnumeric-doc`,
`gnumeric-src`, `gnumeric-locale-*`, and the GOffice packages
`libgoffice-0.10-10`, `libgoffice-0.10-dbg`, `libgoffice-0.10-dev`,
`libgoffice-0.10-src` and `libgoffice-0.10-locale-*`. On the seat, both
packages are configured and `dpkg -C` is silent. `dpkg -L gnumeric` and
`dpkg -L libgoffice-0.10-10` list the installed paths. The two libraries the
sheet needs live under `/usr/lib/`: the spreadsheet library (named with its
version because Gnumeric builds it without a version-info soname pair, and
that is the name the plug-ins under `${libdir}/gnumeric` resolve at load time)
and the GOffice library. `/usr/bin/gnumeric` is a symlink onto the versioned
binary, beside `ssconvert` and `ssgrep`. `/usr/share/gnumeric/` holds the
installed data, the desktop entry `org.gnumeric.gnumeric.desktop`, and
hicolor icons installed by `gtk-icon-cache`.

`dpkg -L gnumeric` lists nothing under the GObject typelib directory
`/usr/lib/gio`, which holds only glib's own modules, because turning
introspection off left nothing to generate there. It also lists nothing for
help: the manual really is gone, and `gnumeric-dev` is not on the seat.
`gnumeric --version` answers with the version and the two directories it will
read, the `datadir` under `/usr/share/gnumeric/` and the `libdir` under
`/usr/lib/gnumeric/`.

## The sheet round, on the panel

Two files were opened in the window: `amath.gnumeric` (the sheet carrying the
seat's own arithmetic set) and `proof.gnumeric` (a sheet of formula cells).
The window frame was kept as `wayland-screenshot-<date-time>.png`.

The formulas were then read back by the converter, which needs no compositor:

    ssconvert --export-type=Gnumeric_stf:stf_csv proof.gnumeric /home/weston/proof/proof.csv

`proof.csv` opens with a Gnumeric-on-Weston header, then an `expression` /
`computed value` pair per cell. The formulas `SQRT(2)`, `SIN(PI()/2)`,
`SUM(B4:B5)`, `1/3`, `POWER(2,10)`, `COMBIN(49,6)`, `UPPER('weston')`,
`IF(1<2,'yes','no')` and `GCD(1071,462)` all came back with computed results.
`SUM(B4:B5)` is the sum of the two cells above it - `SQRT(2)` plus
`SIN(PI()/2)` - so the sheet's own references produced the result rather than
a second literal. Every one of those values is Gnumeric's, through
`libgoffice` and `libspreadsheet`, with no Python and no Perl loaded.

`gnumeric.log` and `gnumeric-proof.log` - the window run and the converter run
- are both empty.

## What this round does not prove

- The locale packages are built but not installed on this seat, so the menus
  run in English.
- The import back-ends (`gda`, `psiconv`, `paradox`) and the scripting loaders
  are configured out, so nothing here exercises them.
- The Yelp manual is gone from the package, so help is not on the panel - it
  was dropped to save room on the seat.
