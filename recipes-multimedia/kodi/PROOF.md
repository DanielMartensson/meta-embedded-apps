# kodi - numbers for this recipe

Everything below was asked of the seat (`stm32mp25`, 1920x1080 physical, 1282x754
logical, scale 1.5) or of the build host. Where a number is Kodi's own log line, the
line is quoted so a later round can grep for it. The measurements of the earlier
GStreamer-codec project are not repeated here; that tree and its notes live at
`~/scratch/archive-kodi-gstreamer-r088/kodi`.

## The seat runs this recipe, and under the name `kodi`

    ii  kodi   21.3+git0+a3a448d26b-r0.85   arm64   Kodi - media centre and IPTV player; its films are decoded by the VPU in the panel app
    dpkg -S /usr/lib/kodi/kodi.bin -> kodi: /usr/lib/kodi/kodi.bin
    kodi --version -> Kodi Media Center 21.3 (21.3.0) Git:20251031-a3a448d26b8-dirty

The recipe rode `f0.6` under the name `kodi-ffmpeg`. Renaming it to `kodi` and
keeping `f0.7` was refused by bitbake at packaging time:

    QA Issue: Package version for package kodi went backwards which would break package feeds
    (from 0:21.3+git0+a3a448d26b-r0.84 to 0:21.3+git0+a3a448d26b-f0.7) [version-going-backwards]

`r0.84` is what that NAME last carried, and `f0.7` sorts below it, so the counter
continues the `r0.8x` line: r0.85 is the window-bar patch, r0.86 the packaging
answer below. **The seat carries r0.85**; the r0.86 deb is built and differs only
in the dependency naming described at the foot of this file.

## The window bar: what draws it, and the measurement that removed it

Kodi draws its own decorations - a title bar with maximize, minimize and close, plus
border bands - and one function decides it, `CWindowDecorator::StateHasWindowDecorations`:

    return m_subcompositor && !state.test(IShellSurface::STATE_FULLSCREEN);

Patch `0023` of this chain had overruled that (`return static_cast<bool>(m_subcompositor);`)
because a fullscreen film on this compositor had looked deaf to the keyboard, and that
bar carried the only pointer-pressable close button Kodi had. With that patch and
`kodi --standalone -fs`, Kodi's own log said the contradictory pair:

    CreateNewWindow: Starting full screen size 1920x1080
    ApplyNextState: Applying next state: serial 1218 configured size 1920x1080 scale 1 state activated,fullscreen
    CWindowDecorator::SetState: Setting full surface size 1920x1080 scale 1 (main surface size 1920x1080), decorations active: true

and `weston-debug scene-graph` showed the four bands that make the bar and the border
(`(-23,-7)→(-8,1073)`, `(-23,1073)→(1927,1088)`, `(1912,-7)→(1927,1073)`, and the
top band `(-8,-7)→(1912,41)`): 5 sub-surfaces, the Kodi window at `(-8,-7)→(1912,1073)`.

After `0033` (`0033-let-a-fullscreen-kodi-have-no-title-bar-and-its-border.patch`),
same start line `kodi --standalone -fs`:

    decorations active: false   (three times in a row)
    CreateNewWindow: Starting full screen size 1920x1080
    subsurfaces=1  toplevel=1  (was 5 with the bar)
    top-level window 'Kodi' of Kodi  position: (0, 0) -> (1920, 1080)  [fully opaque]

No bar, no border: the whole output is Kodi's own content. A Kodi started without
`-fs` still gets them, as upstream intends. The user looked at the screen between
rounds and called it done: *"The banner bar for kodi is removed."*

Why the reason for `0023` was dropped: the user pressed **ESC** on the seat's own
Dell keyboard while a 10.5 minute film played and the film closed - the panel app's
window holds the keyboard focus - and the panel app draws its own **X** over the
picture anyway. Closing Kodi itself is `systemctl --user stop kodi-gst`.

## Who decodes a film - asked of the kernel, not of the package names

While a film plays through this Kodi, from `/proc`:

    vpu-player pid 61425: /usr/bin/vpu-player video_fds=/dev/video5
    kodi.bin  pid 61381: video_fds=[] vpu_fds=[]

and the decoder name is compiled into the app and not into Kodi at all:

    grep -ac v4l2slh264dec /usr/bin/vpu-player -> 1
    grep -ac v4l2slh264dec /usr/lib/kodi/kodi.bin -> 0

Kodi's own words show the file leaving its process:

    ExecuteAppLinux: "/usr/bin/vpu-player" "/gamedata/media/bbbcut.mp4"

and the compositor lists the frames the app hangs: `top-level window 'Film controls'
of vpu-player` front-most, then `top-level window 'Film' of vpu-player` carrying a
`dmabuf buffer / format: 0x3231564e NV12`, then `top-level window 'Kodi' of Kodi`
behind it. Kodi's FFmpeg stays what Kodi links for its own internals (demuxers, its
library, image previews); it is not in the path of a film this wiring plays, which
is why the recipe is no longer named after it.

## The one packaging warning, and its answer

The r0.85 round closed green but said:

    NOTE: Multiple providers are available for runtime libgstwayland-1.0-0
          (gstreamer1.0-plugins-bad, gstreamer1.0-plugins-base, gstreamer1.0-plugins-good)
    WARNING: kodi-21.3+git-r0 do_package_qa: QA Issue: kodi rdepends on libgstwayland-1.0-0,
             but it isn't a build dependency? [build-deps]

The runtime list named that library name twice over: on its own, and two lines
above it as the one package of those three this seat runs the sink from
(`gstreamer1.0-plugins-bad-waylandsink`). r0.86 keeps only the package name, which
is what `../vpu-player` names too; that round is `Attempted 6309 tasks of which
6291 didn't need to be rerun and all succeeded` with neither line in the log.

## How to run it on the seat

`README.md` beside this file carries the start line (`/usr/bin/kodi --standalone -fs`)
and the install order. The seat's staged scripts for the scripted half are
`/gamedata/tmp/kodi-decode-proof.sh` (open a film through Kodi's own JSON-RPC, then
sample `/proc` and the compositor) and `/gamedata/tmp/kodi-fs-start.sh` (start
fullscreen, read the decoration state).

## The FFmpeg this layer used to carry of its own

This layer once held an FFmpeg of its own - the `ffmpeg-request` recipe and its
`ffvpu` probe - for the attempt to give FFmpeg a V4L2 Request API path on this
board. It left the branch: nothing in `meta-embedded-apps` builds FFmpeg for Kodi,
and Kodi DEPENDS on the collection's own ffmpeg for its internals, which is a
package of the layers beside this one. The reason it is not part of the film path
is the measurement at the top of this file: while a film plays, the panel app's
`/proc/<pid>/fd` list holds `/dev/video5` and `kodi.bin`'s holds none, and the
decoder name appears in `/usr/bin/kodi-gst-player` and not in `kodi.bin` at all.
The tree is kept on the build host at `~/scratch/archive-ffmpeg-request-layer`,
and the GStreamer-codec Kodi that round rode lives beside it at
`~/scratch/archive-kodi-gstreamer-r088/kodi`.
