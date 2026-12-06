# AbiWord - numbers for this recipe

Detail file for `recipes-gnome/abiword/abiword_3.0.8.bb`. Everything below was
asked of the seat (`stm32mp25`, weston 13.0.1, 1920x1080) or of the build host.
The build-side faults - autoreconf's answer to AbiWord's 2010-era `configure.ac`,
why `--disable-statusbar` is a break rather than a saving, and the packaging
round's three QA answers - are written out beside the line that fixes them in the
recipe, and are not repeated here.

## What the seat has

    ii  abiword   3.0.8-r0.3   arm64
    abiword --version -> 3.0.8

    /usr/bin/abiword              67 656 B   the launcher
    /usr/lib/libabiword-3.0.so 8 151 032 B   the one library, dlopened at run time
    /usr/share/applications/abiword.desktop  1 441 B
    /usr/share/abiword-3.0                     11 MB  readme.abw, readme.txt, strings,
                                                 mime-info, the 26 locale system.profile-*

The deb needs libgsf, libxslt and wv on top of what the image already carries,
and no recipe of this layer beside the one being installed is needed to build it.

## The document round, measured at the command line

    /tmp/proof-in.txt   59 B   two lines of text
    abiword --to=abw proof-in.txt  -> /tmp/proof-in.abw 2 573 B, XML 1.0 AWML
    abiword --to=txt proof-in.abw  -> /tmp/proof-back.txt
    diff proof-in.txt proof-back.txt   empty: the text came back identical

`--output` is not an AbiWord option. It answers "Unknown option" and opens its
editor window instead, which is what stalled the first version of the seat test;
the converted file is named by changing the extension, so the test file names
suit that.

## The GUI round, measured on the panel

Screenshots work on this seat, which is worth writing down because the packaging
round recorded the opposite ("no screenshots are possible, the drc socket is
gone"): `/usr/bin/weston-screenshooter`, run as weston with
`HOME=/home/weston XDG_RUNTIME_DIR=/home/weston WAYLAND_DISPLAY=wayland-1`,
writes `wayland-screenshot-<date-time>.png` into its working directory. Both
rounds below were read with PIL against the compositor's own rect, not by eye.

Round 1, `/tmp/proof-in.abw` open. `weston-debug scene-graph` puts the editor
front-most, over the ytgst window and over Kodi:

    View 0 (role xdg_toplevel, PID 97647, surface ID 7, top-level window 'proof-in.abw' of abiword)
        position: (485, 19) -> (1337, 708)      852x689
        [opaque: (511, 42) -> (1311, 679)]      799x636

| what | number |
| --- | --- |
| the page | 405 809 near-white px of the 507 564 in the opaque rect |
| the page's top rule | y 245: one dark row 699 px long, x 569 -> 1268 |
| the document's two lines | y 335..341 and y 350..356, pitch 15 px |
| line 1 | x 655..809, 154 px wide, 289 ink px, 17 glyph runs |
| line 2 | x 654..824, 170 px wide, 270 ink px, 19 glyph runs |
| ink inside the page | 1 384 px, and it is only those two lines |

Round 2, a document written so the widths are known before the fact: three lines
- `one`, then 31 characters of five words, then 30 digits - converted to
`/tmp/proof-two.abw` (2 610 B). weston placed that window elsewhere, at
(499, 23) -> (1351, 712) with the page rule at y 249, x 583 -> 1282:

| line | number |
| --- | --- |
| `one` | y 339..345, 21 px wide, 56 ink px, 3 glyph runs |
| `alpha beta gamma delta epsilon` | y 351..360, 176 px wide, 332 ink px, 17 runs |
| `123456789012345678901234567890` | y 367..376, 203 px wide, 421 ink px, 27 runs, no gap wider than 4 px |

The window is in a different place in the two rounds, the ink moved with it, the
chrome kept its shape (the same 699 px rule, the same 473 px and 766 px bars above
it), and the page's text is the only thing that differs - 2 lines there, 3 here,
with the short line 21 px and the digit line 203 px unbroken by word gaps, which
is what the two documents say. So the package paints the document, not a picture
of a document.

## The seat's own warnings, measured and kept

    Gdk-Message: Unable to load top_left_arrow from the cursor theme
    (abiword:96819): Gtk-CRITICAL **: gtk_render_background: assertion 'GTK_IS_STYLE_CONTEXT (context)' failed
    (abiword:96819): Gtk-CRITICAL **: gtk_render_frame:     same assertion

The first is a seat fact: this image carries no cursor theme. The pair is
AbiWord 3.0.8's own, its toolbar and status-bar drawing handing a style context
GTK does not accept. Measured harmless here: with those lines in the log, the
toolbar, the ruler, the page rule, both text lines and the status line all reach
the panel, which is what the numbers above are taken from.

## How a GUI launch survives on this seat

Detached launches do not: `start-stop-daemon --background --make-pidfile` leaves
a pidfile whose pid has no `/proc` entry 6 s later, and `setsid ... &` is gone the
same way once the ssh session closes. `start-stop-daemon` is not even on the
weston user's path (`/usr/sbin/start-stop-daemon`, while weston's `PATH` is
`/bin:/usr/bin`). What works for a measurement round is to keep the parent alive
inside the same ssh session:

    su -s /bin/sh weston -c "cd /tmp; HOME=/home/weston XDG_RUNTIME_DIR=/home/weston \
        WAYLAND_DISPLAY=wayland-1 timeout 120 /usr/bin/abiword /tmp/proof-in.abw" &

then sleep, dump the scene, shoot the panel, `pkill -x abiword`. `timeout` is
there on the seat, so the round ends by itself if the pkill is forgotten. A
foreground `timeout 15 abiword proof-in.abw` returns 124 after the full 15 s,
which is what proved the process is fine and only the detaching is not.

## The format matrix, measured at the command line

One directory (`/tmp/abwfmt`), one document each, every `rc` printed as the run's
own exit code, files as `du` reported them:

| run | rc | out |
| --- | --- | --- |
| `--to=abw base.txt` | 0 | `base.abw` 2 539 B |
| `--to=txt style.html` | 0 | `style.txt` 84 B |
| `--to=odt base.abw` | **255** | nothing, and no message |
| `--to=rtf base.abw` | 0 | `base.rtf` 2 574 B |
| `--to=html base.abw` | 0 | `base.html` 1 470 B |
| `--to=pdf base.abw` | 0 | `base.pdf` 7 022 B, whose first bytes are `%PDF-1.7` |
| `--to=zabw base.abw` | 0 | `base.zabw` 2 631 B, and it starts `<?xml` - this build writes `.zabw` uncompressed |
| `--to=txt base.rtf` | 0 | the two lines that went in, byte for byte |

The round `base.txt -> abw -> rtf -> txt` comes back clean, so the RTF pair is
a real import/export and not a re-emit of the cached document.

The ODT hole has a named cause rather than a mystery: this recipe builds
`--disable-plugins`, and on the seat there is no
`/usr/lib/abiword-3.0/plugins` at all (`ls` answers `No such file`), while the
upstream tarball this recipe unpacks carries ODF in `plugins/opendocument/`
(among `applix`, `docbook`, `epub`, `latex`, `mif`, `mswrite`, ...). So ODT
export is not broken: it is not built, and AbiWord says nothing when asked.

The HTML import is not flattened into text either. The 159 B source carried
`<h1>`, a paragraph with `<b>` and `<i>`, and a `<ul>` of two items; the 3 392
B `style.abw` that import produced carries, counted in the file itself:

    <c props="font-weight:bold">      1
    <c props="font-style:italic">     1
    <c type="list_label">             4
    style="Heading 1"                 1 paragraph, 6 paragraphs style="Normal"

and the text export of that same import reads `Heading One`, a blank line, the
paragraph with the two words left bare, then the two items tab-indented - structure
kept, styling kept in the file, and the styling flattened for the text export only.

## Formatting on the panel, measured

Same seat, same method (`weston-screenshooter`, counts read with PIL, never by
eye), one window per document.

Document `style.abw`, window `'style.abw' of abiword` (PID 106828) at (686, 304)
-> (1538, 993), opaque (712, 327) -> (1512, 964). In this round the page sits
right of a 279 px dark panel inside the window, so the visible page area starts at
x 991 and its right edge falls outside the opaque rect - a 521 px-wide page where
the earlier two rounds showed 699 px. Inside it:

| band | rows | ink | runs | reading |
| --- | --- | --- | --- | --- |
| y 582..597 (+ descenders to 601) | 16 | 737 px | 20 | `Heading One` in the larger face: words at x 1131..1208 (78 px, 6.56 px/col) and x 1217..1253 (37 px, 6.27) |
| y 608..617 | 10 | 711 px | 69 | the body paragraph at the smaller size |
| y 627..633 | 7 | 94 px | 10 | list item: a 3 px marker at x 1150..1152, then `alpha` at x 1175..1203 |
| y 641..649 | 7 | 179 px | 19 | list item: the same marker, then `beta` x 1175..1196 and `gamma` x 1202..1241 |

Three things that used to be assumed now have numbers:

- **size**: 16 rows of glyph height for the heading against 10 for the body.
- **bold**: in the paragraph line the word at x 1254..1278 carries 117 ink px
  over 25 columns, 4.68 px/col, where the neighbours run 2.46..2.67 - 1.8x the
  ink of text of the same size. Its own width also grows: `nnnnnn` bold measured
  46 px against 41 px upright, at 3.93 against 2.49 px/col.
- **lists**: the bullet marker is drawn, 3 px wide at x 1150, with the item text
  starting 25 px later at x 1175, in both items.

**Italic is a negative**, and it is not a missing font. The document
`slant.abw` (2 661 B) asks for `nnnnnn` plain, `<i>nnnnnn</i>` and `<b>nnnnnn</b>`
in three paragraphs; its window sat at (9, 151) -> (861, 840) and the three lines
came out at y 467..473, 482..488 and 498..504, each 7 rows tall, each starting at
x 178:

    plain    w=41  ink=102  2.49 px/col   columns: 7111600 7111600 ...
    italic   w=40  ink=104  2.60 px/col   columns: 7202700 7202700 ...
    bold     w=46  ink=181  3.93 px/col   columns: 7711760 2771276 ...

At heading size - `slant-big.abw`, two `<h1>OOOOOO</h1>` lines, 14 rows tall,
window at (128, 120) -> (980, 809) - the slant question becomes measurable and
answers no: the upright line keeps its left edge at x 212 in all 14 rows and its
row centres drift 0.0 px; the italic line keeps the same left edge x 212 in all
14 rows and drifts 1.0 px over them, with widths 171..177 against 172..176. A
slant of any usual degree over 14 rows would move that edge 2-3 px. So the
italic run does select a different face - the column profiles differ
character by character - but it carries no visible slant. The seat's fonts are
not the reason: 12 font files are installed, among them `LiberationSans-Italic.ttf`
and `LiberationMono-Italic.ttf`, and `fc-match "sans-serif:style=Italic"` answers
`/usr/share/fonts/ttf/LiberationSans-Italic.ttf style=Italic`.

## Not measured here

- nothing was typed: no hand was on the seat's keyboard over the editor, so writing
  a document through the GUI, the menus and the printing path stay unmeasured; the
  two rounds open documents this layer made by conversion.
- `--geometry` is accepted and, measured, changes nothing about the window: the
  ask was `--geometry 800x600+60+40`, and `weston-debug scene-graph` still put the
  window at 852x689 - the size of both rounds without the switch - at (440, 257)
  -> (1292, 946), where weston's own placement puts it. So patch 0002 keeps the
  word processor compiling and starting without X11, and the size it parses is
  not what reaches the compositor; the panel's size cannot be set that way.
- the spell checker, which is not built: `EXTRA_OECONF` says why - no enchant
  recipe in this collection.

## Running it on the seat, measured 2026-12-06

The package was already installed on the board (`abiword 3.0.8-r0.3`,
`dpkg -V` silent), so this round only ran it - and it settles the two questions
the build left open: what the word processor does with a document, and what
`--disable-plugins` really costs.

**It starts and draws.** Started as its own unit, the way Kodi is started here:

    systemd-run --collect --unit=abiword-seat --uid=weston \
      --setenv=HOME=/home/weston --setenv=XDG_RUNTIME_DIR=/home/weston \
      --setenv=WAYLAND_DISPLAY=wayland-1 --setenv=XDG_CACHE_HOME=/tmp/abw-cache \
      /usr/bin/abiword /tmp/seat-proof.abw

pid 175272, state S, one fd on `memfd:wayland` - GTK's Wayland backend, no X11.
Stopped by systemd it had consumed 2.23 s CPU. The compositor picture is
1920x1080, the document's page is the widest unbroken white run, exactly
**800 px** wide (the Letter page at 72 dpi at AbiWord's zoom), and it holds
**19.9 % ink** laid out in text bands from the top of the page: rows 8-16,
39-53, 82-93, 120-130 ... three paragraphs.

**A document goes in and comes back out.** `AbiWord-release-3.0.8/docs/`
carries AbiWord's own document format description; from it was cut a document
of this layer's words - 1 514 B - and the installed program converted it
headlessly, no Wayland needed:

    abiword --to=txt -o /tmp/seat-proof.txt /tmp/seat-proof.abw

327 B out, the three sentences in order, nothing dropped. So `--to=txt`
works with `--disable-plugins`: that flag takes the 38 plug-ins out of the
build, the txt path is in the core (`src/wp/impexp`), as the recipe's comment
claims. `--verbose=2` prints nothing at all, because `UT_DEBUGMSG` is
compiled out of both the binary and `libabiword-3.0.so` (0 occurrences of
"Converting file" in either), so the failure below had to be bisected by
document instead of by log.

**The reader is strict, measured both ways.** The same converter refused
a hand-written document of the fuller form - `<abiword>` with
`histogram-stacks`, a `<paragraph>` carrying every attribute AbiWord's own
writer emits, and `<!DOCTYPE abiword PUBLIC "-//ABIESO::W3C::AbiWord 4.8...">`:

    AbiWord: could not open the file [/tmp/proof.abw]

Four ways of naming the target (`--to=txt`, `--to=txt -o`, `--to-name=`,
`-t txt --import-extension=abw`) and a native `--to=abw` answer the same line,
and dropping the DOCTYPE or using the stock file's own opening does not change
it. The stock file's own form - `<section>` holding `<p><c props="...">` -
is read, and read again after the words were swapped. So documents for the
seat are written in that form, and a document is not something to hand-write
by hand.

**What it says while it runs.** `Unable to load top_left_arrow from the
cursor theme` (no cursor theme in the image), then, repeated,
`gtk_render_background: assertion 'GTK_IS_STYLE_CONTEXT (context)' failed`
with the matching `gtk_render_frame` and one `g_object_unref: assertion
'G_IS_OBJECT (object)' failed`. The window still paints and the document is
read, so these are noise from GTK's CSS context, not a lost frame - but they
are also the reason not to pass `--g-fatal-warnings`.

## Not measured here

- nothing was typed: the seat has no keyboard driver - `xdotool`,
  `wm_dotool` and `qdbus` are not in the image (only `dbus-send` and `gdb`) -
  so writing into the document, the menus, and the save-on-change path stay
  unmeasured. Measured instead: at rest the program does not touch its
  document, `/tmp/proof.abw` keeps both its size (1 988 B) and the
  `core-timestamp="20261206180000"` written into it by hand across a
  SIGTERM close, which is AbiWord's answer for a document nobody edited.
