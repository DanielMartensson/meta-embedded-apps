# FeatherPad 1.6.5 - numbers for this recipe

Detail file for `recipes-qt/featherpad/featherpad_1.6.5.bb`.

## The pin and the build switches

Pinned to `a16f4438333a62378b4f268d2f743facecc56ccf`, FeatherPad 1.6.5, built
`r0.2`. `inherit qt6-cmake gtk-icon-cache mime-xdg` comes *after* the two
`DEPENDS` assignments, because both classes add to `DEPENDS` themselves and a
plain `=` after an inherit would erase what they added.

`EXTRA_OECMAKE = "-DWITHOUT_X11=ON"` drops upstream's `x11.cpp` - the workspace
awareness that asks a compositor which window sits on which desktop. There is
no X11 client library on this seat and no X11 in its distro features, and
FeatherPad keeps its own session state without that file.

Dependencies read off the crates' own probes, as in this layer's other Qt and
Rust recipes: `qtbase qtsvg hunspell`, plus `gtk+3 gdk-pixbuf` for the clipboard
and image paths, and `hunspell` is a runtime dependency too.

## The package as it came out

| Package | Bytes |
| --- | --- |
| `featherpad_1.6.5-r0.2_arm64.deb` | 505 664 |
| `featherpad-dbg` | 8 336 104 |
| `featherpad-dev` | 1 108 |
| `featherpad-src` | 246 388 |

`dpkg -L featherpad` on the seat lists **17** paths. The program itself:

    /usr/bin/featherpad              1 841 344
    /usr/bin/fpad                          (a 10-byte symlink to it)
    /usr/share/applications/featherpad.desktop   1 980
    /usr/share/metainfo/featherpad.metainfo.xml  2 189
    /usr/share/icons/hicolor/scalable/apps/featherpad.svg 5 238
    /usr/share/featherpad/help               (its own help tree)

The seat prints its version as one line, with an empty log:

    $ featherpad --version
    FeatherPad 1.6.5

## The locale requirement, which this seat had to satisfy first

Started without `LANG`, FeatherPad's first words are Qt's:

    Detected locale "C" with character encoding "ANSI_X3.4-1968", which is not UTF-8.
    Qt depends on a UTF-8 locale, but has failed to switch to one.
    If this causes problems, reconfigure your locale. See the locale(1) manual
        for more information.

That is measured, not quoted from upstream: the same command with the seat's
environment gives none of it. Two things then had to be true before the
window would open without those four lines, and both are measured here:

- `/etc/locale.conf` on this board holds `LANG=en_US.UTF-8` - written by hand
  during this session (its timestamp is this afternoon's), and the same line
  is now produced by the image itself through `rootfs_seat_locale()` in
  `meta-watermelon-wine/recipes-st/images/st-image-weston.bbappend`. That
  bbappend parses (`bitbake -p` answers 0 errors, 5 938 targets) but has not
  been flashed onto this board since: the newest rootfs in
  `tmp/deploy/images` is dated 2026-12-13.
- the locale data that name needs is already on the image: `glibc-binary-localedata-en-us`
  2.43+git-r0.0 is installed, and `/usr/lib/locale/en_US` is there.

The seat's GUI session script also sets `LANG`, `XDG_RUNTIME_DIR`,
`WAYLAND_DISPLAY` and `GDK_BACKEND=wayland` before the program is started.
Without `XDG_RUNTIME_DIR` set, the same window dies at the compositor instead:

    error: XDG_RUNTIME_DIR is invalid or not set in the environment.
    Failed to create wl_display (No such file or directory)
    EGL: Warning: No default display support on wayland

## The editing round, on the panel

The window was started as the desktop user over `notes.md` (538 B, md5
`4130ea619c4838c9fc6b07d823f66492`) with `featherpad +12 notes.md` - the
`+12` opens the file at line 12, which is how the round checked that the
argument reaches the editor rather than only that a window appears. The frame
was kept as `wayland-screenshot-2026-12-24_09-44-49.png` (1 364 927 B) and
`featherpad.log`, that run's stderr, is **0 B**.

## Spell check: not exercised, and what is missing

`hunspell` 1.7.3-r0.0 is installed and is a real runtime dependency, but the
seat has no dictionary at all - measured:

    ls /usr/share/hunspell /usr/share/myspell
    ls: cannot access '/usr/share/hunspell': No such file or directory
    ls: cannot access '/usr/share/myspell': No such file or directory

and `find /usr/share -name "*.dic"` returns nothing. `meta-oe` carries
`hunspell-dictionaries.bb`, which is not built here. So the spell-check
path - the red squiggle under a misspelled word, and the suggestions FeatherPad
offers - is **not** proven on this seat: the library is present, the words it
would look them up in are not. Installing one dictionary package would make
that round possible, and it has not been done.

## What this round does not prove

- The dictionary round above.
- FeatherPad's PDF and HTML export of a notebook, its session management of
  several open files, and its workspace-awareness path - that last one is
  deliberately removed by `WITHOUT_X11`, so nothing here tests it.
