# FeatherPad: the record

Detail file for the FeatherPad recipe under `recipes-qt/featherpad/`.

## The pin and the build switches

Upstream is pinned on `main`. `inherit qt6-cmake gtk-icon-cache mime-xdg` comes
*after* the two `DEPENDS` assignments, because both classes add to `DEPENDS`
themselves and a plain `=` after an inherit would erase what they added.

`EXTRA_OECMAKE = "-DWITHOUT_X11=ON"` drops upstream's `x11.cpp` - the workspace
awareness that asks a compositor which window sits on which desktop. There is
no X11 client library on this seat and no X11 in its distro features, and
FeatherPad keeps its own session state without that file.

Dependencies read off the crates' own probes, as in this layer's other Qt and
Rust recipes: `qtbase qtsvg hunspell`, plus `gtk+3 gdk-pixbuf` for the clipboard
and image paths, and `hunspell` is a runtime dependency too.

## The package as it came out

The package installs `/usr/bin/featherpad`, the `/usr/bin/fpad` symlink,
`/usr/share/applications/featherpad.desktop`,
`/usr/share/metainfo/featherpad.metainfo.xml`,
`/usr/share/icons/hicolor/scalable/apps/featherpad.svg` and its help tree under
`/usr/share/featherpad/help`. Debug, development and source packages are built
alongside but stay off the seat. `featherpad --version` prints its version line
with an empty log.

## The locale requirement, which this seat had to satisfy first

Started without `LANG`, FeatherPad's first words are Qt's:

```
Detected locale "C" with character encoding "ANSI_X3.4-1968", which is not UTF-8.
Qt depends on a UTF-8 locale, but has failed to switch to one.
If this causes problems, reconfigure your locale. See the locale(1) manual
    for more information.
```

That is measured, not quoted from upstream: the same command with the seat's
environment gives none of it. Two things then had to be true before the window
would open without those lines:

- `/etc/locale.conf` on this board holds `LANG=en_US.UTF-8` - written by hand
  during this session, and the same line is now produced by the image itself
  through `rootfs_seat_locale()` in
  `meta-watermelon-wine/recipes-st/images/st-image-weston.bbappend`. That
  bbappend parses cleanly with `bitbake -p` but has not been flashed onto this
  board since.
- The locale data that name needs is already on the image:
  `glibc-binary-localedata-en-us` is installed, and `/usr/lib/locale/en_US` is
  there.

The seat's GUI session script also sets `LANG`, `XDG_RUNTIME_DIR`,
`WAYLAND_DISPLAY` and `GDK_BACKEND=wayland` before the program is started.
Without `XDG_RUNTIME_DIR` set, the same window dies at the compositor instead:

```
error: XDG_RUNTIME_DIR is invalid or not set in the environment.
Failed to create wl_display (No such file or directory)
EGL: Warning: No default display support on wayland
```

## The editing round, on the panel

The window was started as the desktop user over `notes.md` with a `+line`
argument (`featherpad +<line> notes.md`, which opens the file at that line), to
check that the argument reaches the editor rather than only that a window
appears. A screenshot of the frame and the run's log were kept; the log was
empty.

## Spell check: not exercised, and what is missing

`hunspell` is installed and is a real runtime dependency, but the seat has no
dictionary at all:

```
ls /usr/share/hunspell /usr/share/myspell
ls: cannot access '/usr/share/hunspell': No such file or directory
ls: cannot access '/usr/share/myspell': No such file or directory
```

and `find /usr/share -name "*.dic"` returns nothing. `meta-oe` carries
`hunspell-dictionaries.bb`, which is not built here. So the spell-check path -
the red squiggle under a misspelled word, and the suggestions FeatherPad offers
- is **not** proven on this seat: the library is present, the words it would
look them up in are not. Installing one dictionary package would make that round
possible, and it has not been done.

## What this round does not prove

- The dictionary round above.
- FeatherPad's PDF and HTML export of a notebook, its session management of
  several open files, and its workspace-awareness path - that last one is
  deliberately removed by `WITHOUT_X11`, so nothing here tests it.
