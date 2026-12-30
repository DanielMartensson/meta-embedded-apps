# GOffice: the record

Detail file for the GOffice recipe under `recipes-gnome/goffice/`. The sheet
round that exercises this library is written up in
`recipes-gnome/gnumeric/PROOF.md`; the facts below are the library's own.

## Why it is here at all

Gnumeric asks for `libgoffice-0.10` by name, and does not contain it: GOffice
is the part of the stack that draws cells, toolbars and format dialogs. GNOME
publishes the module under the `goffice` name while the library it installs is
`libgoffice-0.10`, so the runtime deb is named for that library, built from
the GOffice release tarball under `GPL-2.0-or-later`.

## Build problems this recipe had to solve

**The optional formula renderer.** `EXTRA_OECONF = "--without-lasem
--disable-introspection"`. `lasem`, the GNOME formula renderer, is optional
and asked for by name; with it off, the configure summary reads equation
support "disabled by request". `libspectre` and `libgs` - embedded EPS and the
print path through Ghostscript - have no option of their own (`AC_CHECK_LIB`/
`PKG_CHECK_MODULES`) and are absent from these layers, so they stay out
without being asked.

**Introspection.** goffice ships its own copy of `introspection.m4`, and that
copy records the scanner as `${bindir}/g-ir-scanner-wrapper` taken from the
*target* `gobject-introspection` `.pc`, which the make step has no rule for:

    No rule to make target '/usr/bin/g-ir-scanner-wrapper', needed by
    'GOffice-0.10.gir'

OE's answer is `gobject-introspection.bbclass`, which swaps in a fixed macro
and drags the target g-i package plus `qemu-native` in to generate `.gir` and
`.typelib` files - data only PyGObject-style readers use, and nothing installed
on this seat reads them. Turning generation off is simpler, and the same
choice this layer already makes for AbiWord. Measured afterwards:
`/usr/lib/gio/modules` holds only glib's own `libgioenvironmentproxy.so` and
`libgiognutls.so` - no goffice typelib - and `/usr/lib/gio` carries only
glib's own modules.

**ITS rules for the plug-in descriptors.** Each plug-in's Makefile builds
`plugin.xml.in` with `GETTEXTDATADIR=$(top_srcdir) msgfmt --xml --template`,
and the ITS rules naming the translatable strings are goffice's own
`its/goffice-plugin.its` plus its `.loc` selector. This gettext ships every
executable as a wrapper that re-exports `GETTEXTDATADIR` as the native
gettext's own ITS directory, so the per-command value never reaches `msgfmt`
and the build stops with `cannot locate ITS rules for …/plugin.xml.in`.
`do_configure:prepend` copies goffice's two files into that directory in this
recipe's private native sysroot - the simplest fix, since `.loc` matches by
path pattern, so only those plug-in XML files change behaviour. The same pair
goffice installs into `${datadir}/gettext/its` is left in `-dev`, which is not
on the seat: Gnumeric reads the finished `plugin.xml`, not the rules.

## The package as it came out

The build produces the runtime package `libgoffice-0.10-10`, plus
`libgoffice-0.10-dbg`, `libgoffice-0.10-dev`, `libgoffice-0.10-src` and
`libgoffice-0.10-locale-*`. On the seat, `dpkg -L libgoffice-0.10-10` lists
the installed paths, and the library under `/usr/lib/` is what the sheet
loads. The locale packages are built but none is installed, so the toolbar
descriptors read in English. `libgoffice-0.10-dev` is not on the seat, which
is also where the ITS pair above stays.

The runtime packages installed for it, from `dpkg -l`, include `gtk+3`,
`glib2`, `pango-cairo*`, `librsvg` and `libgsf` (this layer's own recipe)
among them - the drawing stack the sheet needs, all built in this tree.
