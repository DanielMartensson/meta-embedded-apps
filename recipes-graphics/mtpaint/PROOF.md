# mtPaint 3.51 - numbers for this recipe

Detail file for `recipes-graphics/mtpaint/mtpaint_3.51.bb`. Everything below was
asked of the seat and of the build host, not read off upstream's promises.

## The pin, and the two version numbers

The source is pinned to master's head, `8304376e8861a8a603371b0f188db30f9cafdc17`.
Upstream publishes no tags - the GitHub API for `wjaguar/mtPaint/tags` answers `[]` -
so a commit is the only pin available, and the tree's own README heading and newest
NEWS entry name the release 3.51, which is what `PV` carries. `configure` still
sets `MT_V="3.50.14"`, and that is what the program prints:

    $ mtpaint --version
    mtPaint 3.50.14

`PV` and `--version` therefore differ on purpose; both numbers are written here
rather than one of them being tidied away.

## What the build is, measured from the tree

- `ls src/*.c | wc -l` is **28**, which is the figure DESCRIPTION quotes.
- `./configure` is mtPaint's own shell script: it probes with `$CC` and
  `pkg-config` and writes `_conf.txt`, which the Makefile includes on its first
  line. It has no `--srcdir`/`--builddir`, so the build is in the source tree
  and `B = "${S}"`.
- `gtk3` is the toolkit asked for: the seat has GTK 3.24.52, whose Wayland
  output driver already carries GIMP's window here, and mtPaint's configure
  refuses anything older than 3.12.
- `PACKAGECONFIG ??= "intl jpeg tiff webp thread"`. LittleCMS stays off (it is
  a 1:1 colour transform, not a window, and this seat has not been asked for
  colour-managed output), and there is no `jp2` option to turn on: the source
  wants `libopenjpeg`/`libjasper`, and neither is in this tree.
- X11 is never asked for: mtPaint adds `-lX11` only when `pkg-config gtk+-x11-3.0`
  answers, which it does not for the sysroot built for the seat, so the X11
  clipboard path in `src/mygtk.c` stays behind `GDK_WINDOWING_X11` and the deb
  needs no X11 library.
- `intl` carries `gettext-native` as a build dependency only, which is what
  the `[build-deps]` QA check asked for once it had been named as a runtime one.

## The package as it came out

On the build host, `tmp/deploy/deb/cortexa35`:

| Package | Bytes |
| --- | --- |
| `mtpaint_3.51-r0.2_arm64.deb` | 348 048 |
| `mtpaint-dbg` | 31 828 |
| `mtpaint-dev` | 1 104 |
| `mtpaint-doc` | 2 756 |
| `mtpaint-locale-*` | 20 packages, 25 620 (ru) down to 5 440 (pt) |

On the seat, `dpkg -L mtpaint` lists **9** paths, three of which are files:

    /usr/bin/mtpaint                              1 007 288
    /usr/share/applications/mtpaint.desktop           628
    /usr/share/pixmaps/mtpaint.png                    1 192

The desktop file ends with `Icon=mtpaint`, and `/usr/share/pixmaps/mtpaint.png`
is what that name resolves to - one reason the pixmap is packaged. `dpkg -l
| grep -c mtpaint-locale` answers **0**: the locale packages were built but
not installed here, so the interface runs in English on this seat.

## The scripted edit round, on the panel

The edit is driven the way upstream scripts mtPaint: `src/main.c` reads
`getenv("MTPAINT_INIT")`, and `run_script`/`command_slot` in
`src/mainwindow.c` execute it; the unsharp pair below is upstream's own
default `SCRIPT1_CODE`. mtPaint was started as the desktop user with the seat's
Wayland environment, opened `testsrc.png`, and saved through

    MTPAINT_INIT="-effect/unsharp r=1 am=0.4 -effect/unsharp r=30 am=0.1 -file/save name=edit.png"

Before and after, from the files themselves:

| File | Bytes | MD5 | Colour count |
| --- | --- | --- | --- |
| `testsrc.png` | 3 660 | `072da45a4d3b27eda5c65ef931a9a094` | 642 |
| `edit.png` | 8 673 | `9158958b2a8abaddfae3413e824e3258` | 1 369 |

Both are 640x480. The difference between them, counted pixel by pixel:

    changed 22 082 of 307 200 px   (7.19 %)
    largest single-channel delta 77
    bounding box (1, 360, 640, 421)

so what moved is a 61-row band across the whole width - the horizon of the
test picture - and the sharpening spread the palette from 642 to 1 369 colours
while changing no pixel by more than 77 in any channel. Two `weston-screenshooter`
frames of the window were kept: `wayland-screenshot-2026-12-24_09-36-28.png`
(1 175 852 B) and `wayland-screenshot-2026-12-24_09-37-27.png` (1 289 833 B).

`mtpaint.log` and `mtpaint-edit.log` - the two runs' stderr - are both **0 B**:
the window, the script and the save produced nothing to read.

## What this round does not prove

- LittleCMS colour management: it is configured off, so no colour transform
  beyond the script's own effects is exercised.
- Translations: the locale packages are not on the seat.
- JPEG, TIFF and WebP loading are compiled in but this round only ever read and
  wrote PNG; the file-format claim rests on the configure output, not on a run.
