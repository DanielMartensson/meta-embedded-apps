# GOffice 0.10.63 - numbers for this recipe

Detail file for `recipes-gnome/goffice/goffice_0.10.63.bb`, built `r0.0`.
The sheet round that exercises this library is written up in
`recipes-gnome/gnumeric/PROOF.md`; the numbers below are the library's own.

## Why it is here at all

Gnumeric 1.12.63 asks for `libgoffice-0.10 >= 0.10.63` by name, and does not
contain it: GOffice is the part of the stack that draws cells, toolbars and
format dialogs. GNOME publishes the module under the `goffice` name while the
library it installs is `libgoffice-0.10`, so the deb is
`libgoffice-0.10-10_0.10.63-r0.0_arm64.deb` from the release tarball
`goffice-0.10.63.tar.xz` (sha256 `ccadf51f8610…`, `GPL-2.0-or-later`).

## Two build problems this recipe had to solve

**The optional formula renderer.** `EXTRA_OECONF = "--without-lasem
--disable-introspection"`. `lasem`, the GNOME formula renderer, is optional and
asked for by name; with it off, the configure summary reads equation support
"disabled by request". `libspectre` and `libgs` - embedded EPS and the print
path through Ghostscript - have no option of their own (`AC_CHECK_LIB`/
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
on this seat reads them. Turning generation off is the cheaper build, and the
same choice this layer already makes for abiword. Measured afterwards:
`/usr/lib/gio/modules` holds only glib's own `libgioenvironmentproxy.so` and
`libgiognutls.so` - no goffice typelib - and the whole `/usr/lib/gio` tree
occupies 200 911 bytes.

**ITS rules for the plug-in descriptors.** Each plug-in's Makefile builds
`plugin.xml.in` with `GETTEXTDATADIR=$(top_srcdir) msgfmt --xml --template`,
and the ITS rules naming the translatable strings are goffice's own
`its/goffice-plugin.its` plus its `.loc` selector. This gettext (1.0.x) ships
every executable as a wrapper that re-exports `GETTEXTDATADIR` as the native
gettext's own ITS directory (`share/gettext-1.0/`), so the per-command value
never reaches `msgfmt` and the build stops with *cannot locate ITS rules for
…/plugin.xml.in*. `do_configure:prepend` copies goffice's two files into that
directory in this recipe's private native sysroot - the smallest fix, since
`.loc` matches by path pattern, so only those plug-in XML files change
behaviour. The same pair goffice installs into `${datadir}/gettext/its` is
left in `-dev`, which is not on the seat: gnumeric reads the finished
`plugin.xml`, not the rules.

## The package as it came out

| Package | Bytes |
| --- | --- |
| `libgoffice-0.10-10_0.10.63-r0.0_arm64.deb` | 1 068 624 |
| `libgoffice-0.10-dbg` | 2 164 100 |
| `libgoffice-0.10-dev` | 64 588 |
| `libgoffice-0.10-src` | 959 724 |
| `libgoffice-0.10-locale-*` | 58 packages |

On the seat, `dpkg -L libgoffice-0.10-10` lists **56** paths and the library
is what the sheet loads:

    /usr/lib/libgoffice-0.10.so.10.0.63   2 048 144

`dpkg -l | grep -c libgoffice-0.10-locale_` answers **0**: the 58 locale
packages are built, none installed, so the toolbar descriptors read in English.
`dpkg -L libgoffice-0.10-dev` answers nothing - the dev package is not on the
seat, which is also where the ITS pair above stays.

The runtime packages installed for it, from `dpkg -l`: `gtk+3` 3.24.52, `glib2`,
`pango-cairo*`, `librsvg`, `libgsf` 1.14.53 (this layer's own recipe) among
them - the drawing stack the sheet needs, all built in this tree.
