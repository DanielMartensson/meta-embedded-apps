# YtGst: the record behind the recipe

Detail file for the YtGst recipe under `recipes-multimedia/ytgst/`: the pin,
what the package carries and what the board was measured to do. The load and
use half lives in [README.md](README.md).

## The pin, and what makes that pin the build

Upstream is [DanielMartensson/YtGst](https://github.com/DanielMartensson/YtGst),
MIT. The recipe carries no vendored source and no patch file. The pin moved to
the [Watermelon-Wine fork](https://github.com/Watermelon-Wine/YtGst), whose
`main` carries a few fixes on top of upstream:

- long `--watch` playback stays bounded and continuous: a standalone `--watch`
  URL that carries `list=<id>` follows that list at end of stream (the list is
  fetched lazily at end of stream, never when playback starts, so a video that
  never ends pays no `yt-dlp` round trip for it); the HLS audio queue is bounded
  by buffers and bytes as well as by time; and `tsdemux`'s
  `ignore-continuity-counter` property is set on the HLS chains.
- an end of stream from the audio playbin is no longer taken for the end of the
  picture; it used to tear the video down and, with a `list=` on the watch URL,
  arm the next entry. The flat-playlist enumeration is bounded too, so an
  endless mix cannot keep `yt-dlp` enumerating forever.
- `YTGST_SEEK=<seconds>` was added, consumed by the first video loaded, so a
  mark in a long stream can be inspected without replaying everything before
  it.
- `YTGST_DEBUG_FPS=1` prints the height and format the playback actually
  locked onto, so a long round's resolution is the client's own statement
  rather than an inference from the request.

The layer's GStreamer backport stays separate: the
`gstreamer1.0-plugins-bad` bbappend backports `ignore-continuity-counter` to the
plugins the stack carries. The client sets the property on the elements it
builds, guarded so an older GStreamer still builds.

## What the seat has

The payload is two parts: `/usr/bin/ytgst` and the QML module in
`/usr/lib/qml/Ytgst/` (`qmldir`, the `qml/` pages, `ytgst.qmltypes`,
`ytgst_qml_module_dir_map.qrc`). Both are needed: `main.cpp` calls
`loadFromModule("Ytgst", "Main")` and `loadFromModule("Ytgst", "PlayerWindow")`,
which resolve against the QML import path (the library directory under `/usr`
on this distro), so a client without its module aborts with `module Ytgst is
not installed`.

## What the board was measured to do

The panel is OpenGL on this SoC: it opens faster and uses less CPU than Vulkan.
The picture is drawn by `waylandsink` either way, so the renderer choice only
moves the QML scene graph - which is also why the earlier qml6glsink/GstGL
freeze is gone: `waylandsink` never enters the scene graph.

The sound was verified rather than changed: pointed at a file with
`YTGST_AUDIO_SINK`, the audio branch decodes stereo, its sink-input is live and
uncorked in PipeWire, and the chain is the one `youtube-play.sh` uses:
`audioconvert ! audioresample ! pulsesink`.

Sound, picture, seeks and base time stay in step because they are one pipeline:
two pipelines cost real desync, with the audio behind the picture because the
audio pipeline's own PAUSED to PLAYING change is not instant.

The queue between the demuxer and the parser holds enough video to ride out an
HLS segment hiccup. At GStreamer's default queue size, a hiccup emptied the
queue, the sink starved and the stream jumped when the segment arrived. With
the larger queue, playback rides through the hiccup steadily.

The panel's extra-large scale is clamped to the screen width, so it is smaller
on smaller screens.

## The HLS continuity note

YouTube's HLS fragments end in zero-payload MPEG-TS padding packets. Those
packets advance the transport stream's continuity counter, but `tsdemux` only
handles packets that carry payload, so it never saw them. At the next fragment
it saw a counter mismatch, dropped the first packet - the start of the IDR
frame - and the picture smeared until the next fragment.

The layer backports GStreamer's newer `ignore-continuity-counter` property to
the stack's plugins and lets adaptivedemux2 turn it on. YtGst and
`kodi-gst-player` also set it themselves on the HLS `tsdemux` elements they
build: the explicit video demuxer, and the one `decodebin` autoplugs in the
audio chain. A local fragment sample then decoded all its frames, matching
FFmpeg, and live YouTube playback runs cleanly with no continuity warnings.

## The audio queue ceiling

The player's video queue is bounded by time, but the explicit audio queue was
bounded only by a time limit, with buffers and bytes both zero. YouTube's raw
HLS audio fragments carry no usable timestamps, so the time limit never filled
and `hlsdemux` fetched far ahead of the audio decoder. A guarded round showed the
backlog growing steadily while temperature stayed normal: the queue, not heat,
was the cause. The queue now caps buffers, bytes and time, the values proven on
the standalone audio-only reproduction and in the fixed Kodi player.

## The end of a video, and the end of a list

Two faults sat at the end of the stream and were fixed in the same pin. An end
of stream from the audio playbin was treated as the end of the picture: it tore
the video down and, because a `--watch` URL carries `list=<id>`, armed the next
list entry; the error path already told the audio branch apart and the end of
stream path now does too.

And the list fetch at end of stream asked for the whole mix, which has no
stated end: `yt-dlp` enumerated the whole mix while holding every entry. The
fetch now asks for a bounded slice of entries, enough for a long playback. The stream and subtitle URL fetches keep `--no-playlist`,
without which the same enumeration happened at the start of every load.

## Requesting a height reaches yt-dlp

Setting `YTGST_HEIGHT` reaches `yt-dlp` as the format string the client builds
for that height, with `--no-playlist`. So the client hands GStreamer an H.264
HLS variant at that height, and a long mix's duration means a long round never
reaches end of stream. On the shipping build the client states the height and
format itself at the start of the round, through `YTGST_DEBUG_FPS`, and the
display path agrees: DMA buffers carry a single RGBA frame attached to the
display controller.

## The long playback round

A long round played the mix URL through `YTGST_HEIGHT` at the chosen height
under the guarded sampler and never aborted. The sink's content position
advanced steadily to the end, with the picture and audio keeping pace.

The sink's content position advanced steadily to the end, with the picture
and audio keeping pace, and no kernel message or DRM complaint appeared in the
journal. The guards watch temperature, CPU, memory, display buffers and
process health alongside the sampler, live `dmesg` and the journal.

Earlier rounds did not complete and neither is a pass: one was stopped by hand
while healthy, and one ended when the seat went hard-down. The extra CPU work and
`yt-dlp` processes that accompanied the hard-down were diagnostic `yt-dlp` runs
started over SSH while the round was running, not the round itself; the clean
rounds showed no such climb. The seat's hard-downs are a separate matter: a
Dark and Darker round that was still deep in the vendor queue died with a
kernel oops in `finish_fault` and `DRM_IOCTL_GEM_CLOSE` failures in
`weston-start`; the YtGst round carries no oops and none of those messages.

## What the window is

weston's desktop-shell has no `xdg-decoration` support and no frame code, so
every window on this board is bare and the sink's own toplevel could neither be
moved nor resized. The client therefore draws its own frame - a title bar with
the title, fullscreen and close buttons, drag and resize areas - and the picture
goes into a Wayland *sub*-surface of the application's window: the window's
`wl_surface` and the connection behind it are handed to the sink through a
`GstContext` (`GstWlDisplayHandleContextType`) and the `GstVideoOverlay` window
handle before the first frame, so the video fills exactly the area inside the
frame (`render-rectangle`).

`gstreamer1.0-plugins-bad-waylandsink`, `yt-dlp`, `ffmpeg` and `pulseaudio` are
in `RDEPENDS` because the client reaches each of them at runtime.
