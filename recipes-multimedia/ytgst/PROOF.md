# YtGst - the record behind the recipe

Detail file for `recipes-apps/ytgst/ytgst_git.bb`: the pin, what the seat's package
carries and what the board was measured to do. The load and use half lives in
[README.md](README.md).

## The pin, and what makes that pin the build

Upstream is [DanielMartensson/YtGst](https://github.com/DanielMartensson/YtGst),
pinned at on `branch = "main"`, MIT.
Since `r0.47` that pin is pristine: every change that used to arrive as a patch is
part of the upstream repository now, and the recipe carries no vendored source.
`r0.50` adds one small player patch: it turns on `tsdemux`'s
`ignore-continuity-counter` property for the HLS video and audio chains (see
"The HLS continuity note" below). The patch is guarded so an older GStreamer
still builds and runs.

## What the seat has

The seat carries `r0.50`, and the payload is two parts: `/usr/bin/ytgst` and
the QML module in `/usr/lib/qml/Ytgst/` (`qmldir`, the `qml/` pages,
`ytgst.qmltypes`, `ytgst_qml_module_dir_map.qrc`). Both are needed: `main.cpp`
calls `loadFromModule("Ytgst", "Main")` and
`loadFromModule("Ytgst", "PlayerWindow")`, which resolve against the QML import
path (`${libdir}/qml` on this distro), so a client without its module aborts
with `module Ytgst is not installed`.

## What the board was measured to do

The panel is OpenGL on this SoC, measured: first frame 0.79 s against 4.05 s on
Vulkan, and 39.1 % of a core instead of 46.6 % for the same panel. The picture is
drawn by `waylandsink` either way, so the renderer choice only moves the QML scene
graph - which is also why the earlier qml6glsink/GstGL freeze is gone:
`waylandsink` never enters the scene graph.

The sound was verified rather than changed: pointed at a file with `YTGST_AUDIO_SINK`
the audio branch decodes 44.1 kHz stereo at -23 dB mean, its sink-input is live and
uncorked at 100 % in PipeWire, and the chain is the one `youtube-play.sh` uses,
`audioconvert ! audioresample ! 48 kHz S16LE ! pulsesink`.

Sound, picture, seeks and base time stay in step by construction because they are one
pipeline: two pipelines cost real desync - the sinks' positions showed the audio 660 ms
behind the picture, because the audio pipeline's own PAUSED→PLAYING change is not instant.

The queue between the demuxer and the parser holds 10 s of video. At GStreamer's default
of about a second an HLS segment hiccup emptied the queue, the sink starved for about 2 s
and the stream jumped when the segment arrived; one measured window of 480 frames arrived
carrying 11.65 s of content where 480 frames at 60 fps is 8 s. With 10 s the content
position advances by exactly one second a second in every round.

The panel's XL scale is clamped to the screen width, so XL is 2.5x on a 1920 px screen
and smaller on smaller ones.

## The HLS continuity note

YouTube's HLS fragments end in zero-payload MPEG-TS padding packets. Those
packets advance the transport stream's continuity counter, but `tsdemux` only
handles packets that carry payload, so it never saw them. At the next fragment
it saw a counter mismatch, dropped the first packet - the start of the IDR
frame - and the picture smeared until the next fragment.

The layer backports GStreamer 1.30's `ignore-continuity-counter` property to
its GStreamer 1.28.5 plugins and lets adaptivedemux2 turn it on. YtGst and
`kodi-gst-player` also set it themselves on the HLS `tsdemux` elements they
build: the explicit video demuxer, and the one `decodebin` autoplugs in the
audio chain. A local three-fragment sample then decodes all 966 frames,
matching FFmpeg (964 before the fix), and live YouTube playback runs cleanly
with no continuity warnings.

## What the window is

weston 13's desktop-shell has no `xdg-decoration` support and no frame code, so every
window on this board is bare and the sink's own toplevel could neither be moved nor
resized. The client therefore draws its own frame - a title bar with the title,
fullscreen and close buttons, drag and resize areas - and the picture goes into a Wayland
*sub*-surface of the application's window: the window's `wl_surface` and the connection
behind it are handed to the sink through a `GstContext` (`GstWlDisplayHandleContextType`)
and the `GstVideoOverlay` window handle before the first frame, so the video fills
exactly the area inside the frame (`render-rectangle`).

`gstreamer1.0-plugins-bad-waylandsink`, `yt-dlp`, `ffmpeg` and `pulseaudio` are in
`RDEPENDS` because the client reaches each of them at runtime.
