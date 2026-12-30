# AbiWord: the record

Detail file for the AbiWord recipe under `recipes-gnome/abiword/`. Everything
below was asked of the seat (`stm32mp25`, weston) or of the build host. The
build-side faults - autoreconf's answer to AbiWord's old `configure.ac`, why
`--disable-statusbar` is a break rather than a saving, and the packaging
round's QA answers - are written out beside the line that fixes them in the
recipe, and are not repeated here.

## What the seat has

The seat has the `abiword` package installed: `/usr/bin/abiword` launcher,
`/usr/lib/libabiword-3.0.so` (the one shared library, dlopened at run time),
`/usr/share/applications/abiword.desktop`, and `/usr/share/abiword-3.0` with
`readme.abw`, `readme.txt`, strings, mime-info and locale `system.profile-*`
files. The deb needs `libgsf`, `libxslt` and `wv` on top of what the image
already carries, and no other recipe of this layer is needed to build it.

## The document round, at the command line

    abiword --to=abw proof-in.txt
    abiword --to=txt proof-in.abw

The first converted a two-line text file to AWML XML; the second converted it
back. `diff` between the original and the result is empty: the text came back
identical.

`--output` is not an AbiWord option. It answers "Unknown option" and opens its
editor window instead, which is what stalled the first version of the seat
test; the converted file is named by changing the extension, so the test file
names suit that.

## The GUI round, measured on the panel

Screenshots work on this seat, which is worth writing down because the
packaging round recorded the opposite ("no screenshots are possible, the drc
socket is gone"): `/usr/bin/weston-screenshooter`, run as weston with
`HOME=/home/weston XDG_RUNTIME_DIR=/home/weston WAYLAND_DISPLAY=wayland-1`,
writes `wayland-screenshot-<date-time>.png` into its working directory. Both
rounds below were read with PIL against the compositor's own rect, not by eye.

In the first round, `/tmp/proof-in.abw` is open and `weston-debug scene-graph`
puts the editor front-most, over the ytgst window and over Kodi. The page
fills most of the opaque window area, with the top rule above the document's
two text lines, and ink inside the page only on those lines.

In the second round, a document was written so the widths are known before
the fact: three lines - `one`, then `alpha beta gamma delta epsilon`, then
`a long sample string` - converted to `/tmp/proof-two.abw`. Weston placed that
window elsewhere. The window is in a different place in the two rounds, the
ink moved with it, the chrome kept its shape (the same page rule and the same
highlight bars above it), and the page's text is the only thing that differs:
two lines in the first round, three here, with the short line narrow and the
longer line unbroken by word gaps, which is what the two documents say. So the
package paints the document, not a picture of a document.

## The seat's own warnings, kept

    Gdk-Message: Unable to load top_left_arrow from the cursor theme
    (abiword): Gtk-CRITICAL **: gtk_render_background: assertion 'GTK_IS_STYLE_CONTEXT (context)' failed
    (abiword): Gtk-CRITICAL **: gtk_render_frame: same assertion

The first is a seat fact: this image carries no cursor theme. The pair is
AbiWord's own, its toolbar and status-bar drawing handing a style context GTK
does not accept. Measured harmless here: with those lines in the log, the
toolbar, the ruler, the page rule, both text lines and the status line all
reach the panel.

## How a GUI launch survives on this seat

Detached launches do not: `start-stop-daemon --background --make-pidfile`
leaves a pidfile whose pid has no `/proc` entry shortly after, and
`setsid ... &` is gone the same way once the ssh session closes.
`start-stop-daemon` is not even on the weston user's path
(`/usr/sbin/start-stop-daemon`, while weston's `PATH` is `/bin:/usr/bin`).
What works for a measurement round is to keep the parent alive inside the
same ssh session:

    su -s /bin/sh weston -c "cd /tmp; HOME=/home/weston XDG_RUNTIME_DIR=/home/weston \
        WAYLAND_DISPLAY=wayland-1 timeout <seconds> /usr/bin/abiword /tmp/proof-in.abw" &

then sleep, dump the scene, shoot the panel, `pkill -x abiword`. `timeout` is
there on the seat, so the round ends by itself if the pkill is forgotten. A
foreground run of `abiword proof-in.abw` under `timeout` runs until the
timeout stops it, which is what proved the process is fine and only the
detaching is not.

## The format matrix, at the command line

One directory (`/tmp/abwfmt`), one document each, every result checked by its
exit status and the files it left:

- `--to=abw base.txt` succeeds and writes `base.abw`.
- `--to=txt style.html` succeeds and writes `style.txt`.
- `--to=odt base.abw` exits nonzero, writes nothing, and prints no message.
- `--to=rtf base.abw` succeeds and writes `base.rtf`.
- `--to=html base.abw` succeeds and writes `base.html`.
- `--to=pdf base.abw` succeeds and writes `base.pdf`, whose first bytes are
  `%PDF-`.
- `--to=zabw base.abw` succeeds and writes `base.zabw`, starting `<?xml` -
  this build writes `.zabw` uncompressed.
- `--to=txt base.rtf` succeeds and returns the two lines that went in
  unchanged.

The round `base.txt -> abw -> rtf -> txt` comes back clean, so the RTF pair is
a real import/export and not a re-emit of the cached document.

The ODT hole has a named cause rather than a mystery: this recipe builds
`--disable-plugins`, and on the seat there is no
`/usr/lib/abiword-3.0/plugins` at all (`ls` answers `No such file`), while the
upstream tarball this recipe unpacks carries ODF in `plugins/opendocument/`
(among `applix`, `docbook`, `epub`, `latex`, `mif`, `mswrite`, ...). So ODT
export is not broken: it is not built, and AbiWord says nothing when asked.

The HTML import is not flattened into text either. The source carried an
`<h1>`, a paragraph with `<b>` and `<i>`, and a `<ul>` of two items; the
`style.abw` that import produced carries bold and italic `props`, list labels,
a `Heading 1` paragraph and `Normal` paragraphs in the file itself. The text
export of that same import reads `Heading One`, a blank line, the paragraph
with the two words left bare, then the two items tab-indented - structure
kept, styling kept in the file, and the styling flattened for the text export
only.

## Formatting on the panel

Same seat, same method (`weston-screenshooter`, read with PIL, never by
eye), one window per document.

Document `style.abw`, in the window `'style.abw' of abiword`, sits right of a
dark panel inside the window, so the visible page area is narrower than in the
earlier rounds. On it, the heading `Heading One` appears in the larger face,
the body paragraph in the smaller size, and the two list items each show a
drawn marker with the item text indented.

Three things that used to be assumed are now measured:

- **size**: the heading glyphs are taller than the body text.
- **bold**: in the paragraph line the bold word carries far more ink than its
  neighbours of the same size, and its own width grows: bold `nnnnnn` is wider
  than upright.
- **lists**: the bullet marker is drawn, with the item text starting further
  in, in both items.

**Italic is a negative**, and it is not a missing font. The document
`slant.abw` asks for `nnnnnn` plain, `<i>nnnnnn</i>` and `<b>nnnnnn</b>` in
three paragraphs; all three lines come out the same height and start at the
same x, with bold wider and inkier and italic only slightly different from
plain. At heading size - `slant-big.abw`, two `<h1>OOOOOO</h1>` lines - the
slant question becomes measurable and answers no: the upright line keeps its
left edge in all rows and its row centres do not drift; the italic line keeps
the same left edge and drifts only slightly over the rows, with nearly the
same widths. A slant of any usual degree over that many rows would move that
edge noticeably. So the italic run does select a different face - the column
profiles differ character by character - but it carries no visible slant. The
seat's fonts are not the reason: `LiberationSans-Italic.ttf` and
`LiberationMono-Italic.ttf` are installed, and
`fc-match "sans-serif:style=Italic"` answers
`/usr/share/fonts/ttf/LiberationSans-Italic.ttf style=Italic`.

## Not measured here

- Nothing was typed: no hand was on the seat's keyboard over the editor, so
  writing a document through the GUI, the menus and the printing path stay
  unmeasured; the two rounds open documents this layer made by conversion.
- `--geometry` is accepted and, measured, changes nothing about the window:
  the requested geometry still left `weston-debug scene-graph` putting the
  window at the same size as both rounds without the switch, at weston's own
  placement. So the patch keeps the word processor compiling and starting
  without X11, and the size it parses is not what reaches the compositor; the
  panel's size cannot be set that way.
- The spell checker is not built: `EXTRA_OECONF` says why - no enchant recipe
  in this collection.

## Running it on the seat

The package was already installed on the board (`dpkg -V` silent), so this
round only ran it - and it settles the two questions the build left open: what
the word processor does with a document, and what `--disable-plugins` really
costs.

**It starts and draws.** Started as its own unit, the way Kodi is started
here:

    systemd-run --collect --unit=abiword-seat --uid=weston \
      --setenv=HOME=/home/weston --setenv=XDG_RUNTIME_DIR=/home/weston \
      --setenv=WAYLAND_DISPLAY=wayland-1 --setenv=XDG_CACHE_HOME=/tmp/abw-cache \
      /usr/bin/abiword /tmp/seat-proof.abw

the process sits idle with one fd on `memfd:wayland` - GTK's Wayland backend,
no X11. Stopped by systemd it exited cleanly. The compositor
picture shows the document's page as the widest unbroken white run (the Letter
page at AbiWord's zoom), holding its ink laid out in text bands from the top
of the page, three paragraphs.

**A document goes in and comes back out.** The `docs/` directory in the
AbiWord release tarball carries AbiWord's own document format description;
from it a document of this layer's words was cut, and the installed program
converted it headlessly, no Wayland needed:

    abiword --to=txt -o /tmp/seat-proof.txt /tmp/seat-proof.abw

The output has the three sentences in order, nothing dropped. So `--to=txt`
works with `--disable-plugins`: that flag takes the plug-ins out of the build,
and the txt path is in the core (`src/wp/impexp`), as the recipe's comment
claims. `--verbose=2` prints nothing at all, because `UT_DEBUGMSG` is compiled
out of both the binary and `libabiword-3.0.so` (no occurrences of "Converting
file" in either), so the failure below had to be bisected by document instead
of by log.

**The reader is strict, measured both ways.** The same converter refused a
hand-written document of the fuller form - `<abiword>` with
`histogram-stacks`, a `<paragraph>` carrying every attribute AbiWord's own
writer emits, and a DOCTYPE declaration:

    AbiWord: could not open the file [/tmp/proof.abw]

All ways of naming the target (`--to=txt`, `--to=txt -o`, `--to-name=`,
`-t txt --import-extension=abw`) and a native `--to=abw` answer the same
line, and dropping the DOCTYPE or using the stock file's own opening does not
change it. The stock file's own form - `<section>` holding `<p><c props="...">`
- is read, and read again after the words were swapped. So documents for the
seat are written in that form, and a document is not something to hand-write
by hand.

**What it says while it runs.** `Unable to load top_left_arrow from the
cursor theme` (no cursor theme in the image), then, repeated,
`gtk_render_background: assertion 'GTK_IS_STYLE_CONTEXT (context)' failed`
with the matching `gtk_render_frame` and one
`g_object_unref: assertion 'G_IS_OBJECT (object)' failed`. The window still
paints and the document is read, so these are noise from GTK's CSS context,
not a lost frame - but they are also the reason not to pass
`--g-fatal-warnings`.

## What this last round did not measure

- Nothing was typed: the seat has no keyboard driver - `xdotool`,
  `wm_dotool` and `qdbus` are not in the image (only `dbus-send` and `gdb`) -
  so writing into the document, the menus, and the save-on-change path stay
  unmeasured. Measured instead: at rest the program does not touch its
  document; `/tmp/proof.abw` keeps its content and the `core-timestamp`
  written into it by hand across a SIGTERM close, which is AbiWord's answer
  for a document nobody edited.
