# GIMP: the record

Detail file for the GIMP bbappend under `recipes-gimp/gimp/`, its script-fu
cross-build patch and the splash asset. Everything below was asked of the seat
(`stm32mp25`, weston) or of the build host. The build-side reasoning - the x11
gate, the XMU dependency, why only `vector-icons` is kept, what the meson guard
does to a cross build - is written beside the line that answers it in the
bbappend and is not repeated here.

## What the seat has

The seat carries GIMP, `mypaint-brushes`, `libmypaint` and `librsvg`. GIMP
ships the script-fu interpreter at
`/usr/bin/gimp-script-fu-interpreter-3.0`, with the script-fu and
script-fu-server plug-ins under `/usr/lib/gimp/3.0/plug-ins/`, and the splash
image at `/usr/share/gimp/3.0/images/gimp-splash.png`.

The interpreter is what the patch buys: without it the core process exits at
start-up (`execve` of that path answers ENOENT under `strace`),
`gimp_wire_read(): unexpected EOF` follows and no window is ever drawn.

## The build round

`bitbake mypaint-brushes gimp` finishes cleanly, and both the interpreter and
the splash file are in the deb that comes out:

    dpkg -c <gimp-deb> | grep -E "interpreter|splash"
      ./usr/bin/gimp-script-fu-interpreter-3.0
      ./usr/share/gimp/3.0/images/gimp-splash.png

## The splash asset, and where it came from

Upstream meson renders this PNG by running the GIMP it has just built over
`gimp-splash.xcf.xz`, so for a cross build the target is disabled and the
installed tree has no splash. The file this layer installs was made by running
upstream's own command, with upstream's own three input files, on the seat,
using the GIMP built here:

    gimp -nidfs gimp-splash.xcf.xz --batch-interpreter=python-fu-eval -b - < export-splash.py

Before that, every UI start logged:

    Failed to open file "/usr/share/gimp/3.0/images/gimp-splash.png": No such file or directory

Afterwards that line is gone, and the splash dialog appears on the panel.

## The painting round, at the command line

The batch interpreter is named `plug-in-script-fu-eval`: the shorter
`script-fu-eval` answers "is not a valid batch interpreter" and silently drops
batch mode.

    gimp -i -c --batch-interpreter=plug-in-script-fu-eval --quit -b - < paint.scm

`paint.scm` opens with `(script-fu-use-v3)`, which is the dialect the scripts
this package ships are written in. It creates an image with two layers, a
feathered ellipse selection filled with the flesh colour, a linear gradient
fill inside a second selection, several seed ellipses filled on the layer
above, then flattens the image and saves it with `gimp-image-flatten` and
`gimp-file-save`. The log for that run holds only the steps asked for: no
`Warning`, no `Error`, and the `INFO: a stray image seems to have been left
around by a plug-in` line is gone once the script disposes of its image.

Read back through GIMP's own `gimp-drawable-get-pixel`, in the session and
again after loading the file it wrote: the rind, gradient and seed colours
match between the layers and the exported file, the flesh colour differs
slightly after export, and the area off the fruit is the cream background in
the exported file. The result is `/home/weston/gimp-watermelon.png`. Read with
PIL, the cream rind is the largest area, the red flesh next, shaped by the
feathered ellipse that selected it.

## The GUI round, measured on the panel

Run as the desktop user with `WAYLAND_DISPLAY`, `GDK_BACKEND=wayland` and
`DBUS_SESSION_BUS_ADDRESS` taken from weston's own environment, and the same
painting fed in while the interface is up. Screenshots come from
`weston-screenshooter`, which writes `wayland-screenshot-<date-time>.png`.

The panel shows GIMP starting with nothing on screen, then the splash dialog,
then the image window with the painting, then a settled window whose
screenshots stay stable. Over the settled stretch the process is mostly idle;
`kill -INT` ends it with `gimp: terminated: Interrupt`, after which script-fu's
wrapper prints `fatal error: GIMP crashed` - its wording for the core it was
sharing with a signalled parent.

Read with PIL against the exact colours of the painting, the baseline panel
shows none of the painting and the settled shot shows both cream and red inside
GIMP's window, with the canvas' own colours there. The settled panel differs
from the baseline across GIMP's window area.

## What is still in the log

Repeated pairs of

    (gimp:<pid>): Gdk-WARNING: Server is missing xdg_foreign support
    gimp_widget_set_handle_on_mapped: gdk_wayland_window_export_handle() failed.

appear, one for each display shell GIMP maps. GTK's Wayland client asks the
compositor for the XDG Foreign extension; this compositor has none of it -
`weston --help` offers no X11 forwarding, and `strings /usr/bin/weston` finds
neither `XDG_FOREIGN` nor `XDG_POINTER` - and enabling it would drag the X11
client libraries onto a seat that is deliberately X11-free. What is lost is
only GIMP's optimisation of hiding other processes' windows while its brush
cursor is over them. The one other line GIMP prints is `set device 'Wayland
Pointer' to mode: disabled`, an info line about its own pointer device.

Re-asked of the same board now running a newer weston, the pair still appears
once per display shell the run mapped, while `/usr/bin/weston` and its upstream
sources still answer no for `xdg_foreign` and `XDG_FOREIGN`. So the extension
is not something this layer's configuration turns off: the compositor this
image runs has never had it. GTK underneath is the seat's own GTK build.
