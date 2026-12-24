# GIMP 3.2.4 - numbers for this recipe

Detail file for `recipes-gimp/gimp/gimp_%.bbappend`, its script-fu cross-build
patch and the splash asset. Everything below was asked of the seat
(`stm32mp25`, 1920x1080 - weston 13.0.1 when these numbers were taken,
15.0.0 now) or of the build host. The build-side
reasoning - the x11 gate, the XMU dependency, why only `vector-icons` is kept,
what the meson guard does to a cross build - is written beside the line that
answers it in the bbappend and is not repeated here.

## What the seat has

    ii  gimp            3.2.4-r0.2   arm64     the deb is 12 841 680 B
    ii  mypaint-brushes 2.0.2-r0.1   all
    ii  libmypaint0     1.6.1-r0.0   arm64
    ii  librsvg-2-gtk   2.61.3-r0.0  arm64

    /usr/bin/gimp-script-fu-interpreter-3.0     67 696 B   the shebang binary
    /usr/lib/gimp/3.0/plug-ins/script-fu/              loaded at start-up
    /usr/lib/gimp/3.0/plug-ins/script-fu-server/       loaded at start-up
    /usr/share/gimp/3.0/images/gimp-splash.png    1 780 746 B   IHDR 1591x1080

The interpreter above is what the patch buys: without it the core process
exits 1 at start-up (`execve` of that path answers ENOENT under `strace`),
`gimp_wire_read(): unexpected EOF` follows and no window is ever drawn.
Root filesystem after the install: 2.9 G used, 1.1 G free, 73 %.

## The build round

`bitbake mypaint-brushes gimp` - 6 684 tasks, `BITBAKE_RC = 0`. The interpreter
and the splash file are both in the deb that comes out of it:

    dpkg -c gimp_3.2.4-r0.2_arm64.deb | grep -E "interpreter|splash"
      ./usr/bin/gimp-script-fu-interpreter-3.0
      ./usr/share/gimp/3.0/images/gimp-splash.png

## The splash asset, and where it came from

Upstream meson renders this PNG by running the GIMP it has just built over
`gimp-splash.xcf.xz`, so for a cross build the target is disabled and the
installed tree has no splash. The file this layer installs was made by running
upstream's own command, with upstream's own three input files, on the seat,
using the GIMP built here:

    gimp -nidfs gimp-splash.xcf.xz --batch-interpreter=python-fu-eval -b - < export-splash.py

    gimp-splash.png   1 780 746 B   IHDR 1591 x 1080, ends in IEND
    md5 5d14d2e66882c3ab46c7bf1c08b285c0
    gimp-3.2.4.tar.xz sha256 7312bc53e9c6d2d0056ca7b93f1c6b98707946dd934f714c21b8746ecb601588

Before: every UI start logged

    Failed to open file "/usr/share/gimp/3.0/images/gimp-splash.png": No such file or directory

After: that line is gone, and the splash dialog is on the panel - the
screenshot taken 10 s after start is 1 637 101 B where the same panel with no
GIMP running is 1 426 813 B.

## The painting round, at the command line

Fed through the batch interpreter, which is named `plug-in-script-fu-eval`:
the shorter `script-fu-eval` answers "is not a valid batch interpreter" and
silently drops batch mode.

    gimp -i -c --batch-interpreter=plug-in-script-fu-eval --quit -b - < paint.scm

`paint.scm` opens with `(script-fu-use-v3)`, which is the dialect the scripts
this package ships are written in. What it does: `gimp-image-new 1280 x 720`,
two layers, a feathered ellipse selection filled with the flesh colour, a
linear gradient fill inside a second selection, six seed ellipses filled on
the layer above, `gimp-image-flatten`, `gimp-file-save`.

The log for that run is only the steps asked for: 12 lines, no `Warning`, no
`Error`, and the `INFO: a stray image seems to have been left around by a
plug-in` line is gone once the script disposes of its image.

Read back through GIMP's own `gimp-drawable-get-pixel`, in the session, and
then again after loading the file it wrote:

| point | in the layers | in the exported file |
| --- | --- | --- |
| (20, 20), the rind | 232 238 214 | 232 238 214 |
| (640, 360), the gradient | 220 173 163 | 220 173 163 |
| (400, 280), the flesh | 204 88 94 | 206 95 100 |
| (330, 420), a seed | 196 42 58 255 | 196 42 58 |
| (1 240, 360), off the fruit | - | 232 238 214 |

    /home/weston/gimp-watermelon.png   129 374 B   1280 x 720

read with PIL: the cream of the rind is 486 348 px, 52.8 % of the canvas; the
flesh red is 297 337 px, 32.3 %, its box (147, 97) -> (1132, 622) - the
feathered ellipse where it was selected.

## The GUI round, measured on the panel

Run as the desktop user (uid 1000), with `WAYLAND_DISPLAY`, `GDK_BACKEND=wayland`
and `DBUS_SESSION_BUS_ADDRESS` taken from weston's own environment (pid 90030),
and the same painting fed in while the interface is up. Screenshots come from
`weston-screenshooter`, which writes `wayland-screenshot-<date-time>.png`.

| time | what the panel shows | bytes |
| --- | --- | --- |
| 13:42:23 | GIMP started, nothing on screen yet | 1 426 813 (baseline) |
| 13:42:33 | the splash dialog | 1 637 101 |
| 13:42:47 | the image window, painting in it | 938 202 |
| 13:42:59 onwards | settled | 917 035, 14 samples over the next 150 s |

Over those 150 s the process used 2 767 CPU ticks (27.7 s) and sat in state
S between them; `kill -INT` ends it with `gimp: terminated: Interrupt`, after
which script-fu's wrapper prints `fatal error: GIMP crashed` - its wording for
the core it was sharing with a signalled parent.

Read with PIL against the exact colours of the painting (+/- 3, every second
pixel of the 1920x1080 panel):

| shot | cream 232 238 214 | red 196 42 58 | box |
| --- | --- | --- | --- |
| no GIMP | 0 | 1 | - |
| settled | 15 143 | 47 993 | cream (902, 484) -> (1918, 1078), red (1056, 628) -> (1918, 1078) |

Baseline against the settled shot: 280 844 of 518 400 sampled px differ, 54 %
of the panel, in the area (648, 114) -> (1918, 1078) - GIMP's window, with the
canvas' own colours inside it.

## What is still in the log

Five pairs of

    (gimp:<pid>): Gdk-WARNING: Server is missing xdg_foreign support
    gimp_widget_set_handle_on_mapped: gdk_wayland_window_export_handle() failed.

one for each display shell GIMP maps. GTK 3's Wayland client asks the compositor
for the XDG Foreign extension; this compositor has none of it - `weston --help`
offers no X11 forwarding, and `strings /usr/bin/weston` finds neither
`XDG_FOREIGN` nor `XDG_POINTER` - and enabling it would drag the X11 client
libraries onto a seat that is deliberately X11-free. What is lost is only GIMP's
optimisation of hiding other processes' windows while its brush cursor is over
them. The one other line GIMP prints is `set device 'Wayland Pointer' to mode:
disabled`, an info line about its own pointer device.

Re-asked of the same board now running weston 15.0.0 (`weston 15.0.0-r0.1`,
`libweston-15-0 15.0.0-r0.0`): that round's `gimp-gui.log` is 759 B, 11 lines,
and the pair appears twice in it - one for each display shell the run mapped -
while `/usr/bin/weston` (67 672 B) still answers **0** for both `xdg_foreign`
and `XDG_FOREIGN`, and `weston-15.0.0.tar.xz`'s own sources answer **0** for
`xdg_foreign`. So the extension is not something this layer's configuration
turns off: the compositor this image runs has never had it. GTK's library
underneath is `libgtk-3.so.0.2420.32` (7 811 304 B), the 3.24.52 the seat
reports.
