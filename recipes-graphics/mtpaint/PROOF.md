# mtPaint: the record

Detail file for the mtPaint recipe under `recipes-graphics/mtpaint/`.
Everything below was asked of the seat and of the build host, not read off
upstream's promises.

## The pin, and the version string

Upstream publishes no tags - the GitHub API for `wjaguar/mtPaint/tags` answers
empty - so a commit on master's head is the only pin available. The tree's own
README heading and newest NEWS entry name the release the recipe's `PV`
carries. `configure` still sets an older `MT_V`, and that is what the program
prints:

    $ mtpaint --version
    mtPaint <older version>

`PV` and `--version` therefore differ on purpose; both are kept rather than
one of them being tidied away.

## What the build is, measured from the tree

- The source is a set of C files under `src/`.
- `./configure` is mtPaint's own shell script: it probes with `$CC` and
  `pkg-config` and writes `_conf.txt`, which the Makefile includes on its
  first line. It has no `--srcdir`/`--builddir`, so the build is in the source
  tree and `B = "${S}"`.
- `gtk3` is the toolkit asked for: the seat has GTK whose Wayland output
  driver already carries GIMP's window here, and mtPaint's configure refuses
  older GTK releases.
- `PACKAGECONFIG ??= "intl jpeg tiff webp thread"`. LittleCMS stays off (it is
  a colour transform, not a window, and this seat has not been asked for
  colour-managed output), and there is no `jp2` option to turn on: the source
  wants `libopenjpeg`/`libjasper`, and neither is in this tree.
- X11 is never asked for: mtPaint adds `-lX11` only when `pkg-config
  gtk+-x11-3.0` answers, which it does not for the sysroot built for the seat,
  so the X11 clipboard path in `src/mygtk.c` stays behind `GDK_WINDOWING_X11`
  and the deb needs no X11 library.
- `intl` carries `gettext-native` as a build dependency only, which is what
  the `[build-deps]` QA check asked for once it had been named as a runtime
  one.

## The package as it came out

On the build host, under `tmp/deploy/deb/cortexa35`, the build produces
`mtpaint`, `mtpaint-dbg`, `mtpaint-dev`, `mtpaint-doc` and the
`mtpaint-locale-*` packages.

On the seat, `dpkg -L mtpaint` lists the installed paths, three of which are
files:

    /usr/bin/mtpaint
    /usr/share/applications/mtpaint.desktop
    /usr/share/pixmaps/mtpaint.png

The desktop file ends with `Icon=mtpaint`, and `/usr/share/pixmaps/mtpaint.png`
is what that name resolves to - one reason the pixmap is packaged. The locale
packages were built but not installed here, so the interface runs in English
on this seat.

## The scripted edit round, on the panel

The edit is driven the way upstream scripts mtPaint: `src/main.c` reads
`getenv("MTPAINT_INIT")`, and `run_script`/`command_slot` in
`src/mainwindow.c` execute it; the unsharp pair below is upstream's own
default `SCRIPT1_CODE`. mtPaint was started as the desktop user with the
seat's Wayland environment, opened `testsrc.png`, and saved through:

    MTPAINT_INIT="-effect/unsharp r=1 am=0.4 -effect/unsharp r=30 am=0.1 -file/save name=edit.png"

Both files have the same dimensions; `edit.png` has more colours than
`testsrc.png`. Some pixels changed along a band across the whole width - the
horizon of the test picture - with no pixel changing by much in any channel.
The sharpening spread the palette while changing little in any one channel. Two `weston-screenshooter` frames of
the window were kept as `wayland-screenshot-<date-time>.png` files.

`mtpaint.log` and `mtpaint-edit.log` - the two runs' stderr - are both empty:
the window, the script and the save produced nothing to read.

## What this round does not prove

- LittleCMS colour management: it is configured off, so no colour transform
  beyond the script's own effects is exercised.
- Translations: the locale packages are not on the seat.
- JPEG, TIFF and WebP loading are compiled in but this round only ever read
  and wrote PNG; the file-format claim rests on the configure output, not on a
  run.
