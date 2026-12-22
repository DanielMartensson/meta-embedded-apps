# YtGst - the record behind the recipe

Detail file for `recipes-multimedia/ytgst/ytgst_git.bb`: the pin, what the seat's
package carries and what the board was measured to do. The load and use half lives in
[README.md](README.md).

## The pin, and what makes that pin the build

Upstream is [DanielMartensson/YtGst](https://github.com/DanielMartensson/YtGst), MIT.
Since `r0.47` the recipe has carried no vendored source and no patch file.
`r0.51` moves the pin to the
[Watermelon-Wine fork](https://github.com/Watermelon-Wine/YtGst), whose `main` carries
four commits on top of upstream:

- `c9e22c1` keeps long `--watch` playback bounded and continuous: a standalone
  `--watch` URL that carries `list=<id>` follows that list at EOS (the list is fetched
  lazily at EOS, never at `play()`, so a video that never ends pays no yt-dlp round
  trip for it); the HLS audio queue is bounded by buffers and bytes as well as by
  time; and `tsdemux`'s `ignore-continuity-counter` is set on the HLS chains.
- `7111fe7` stops an EOS from the audio playbin from being taken for the end of the
  picture - it tore the video down and, with a `list=` on the watch URL, armed the
  next entry - and caps the flat-playlist enumeration at 200 entries, so an endless
  mix cannot hold `yt-dlp` at a full core for minutes.
- `edcc045` adds `YTGST_SEEK=<seconds>`, consumed by the first video loaded, so a mark
  in a long stream can be inspected without replaying everything before it.
- `dfbce8b` prints, under `YTGST_DEBUG_FPS=1`, the height and format the playback
  actually locked onto (`YtGst: playing 1080p format 270+234 via m3u8_native`), so a
  long round's resolution is the client's own statement rather than an inference
  from the request.

The layer's GStreamer backport is separate and stays: the
`gstreamer1.0-plugins-bad` bbappend backports `ignore-continuity-counter` to the
1.28.5 plugins. The client commits set the property on the elements they build,
guarded so an older GStreamer still builds.

## What the seat has

The 60-minute round below ran `ytgst_0.1+git4+edcc0457a9-r0.51`; the shipping build
`ytgst_0.1+git5+dfbce8b435-r0.51` adds only the height line. The payload is two parts:
`/usr/bin/ytgst` and the QML module in `/usr/lib/qml/Ytgst/` (`qmldir`, the `qml/`
pages, `ytgst.qmltypes`, `ytgst_qml_module_dir_map.qrc`). Both are needed: `main.cpp`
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
its GStreamer 1.28.5 plugins and lets adaptivedemux2 turn it on. YtGst (since the
pinned commit) and `kodi-gst-player` also set it themselves on the HLS `tsdemux`
elements they build: the explicit video demuxer, and the one `decodebin` autoplugs
in the audio chain. A local three-fragment sample then decodes all 966 frames,
matching FFmpeg (964 before the fix), and live YouTube playback runs cleanly
with no continuity warnings.

## The audio queue ceiling

The player's video queue is deliberately bounded at 10 seconds, but the explicit
audio queue was bounded only by `max-size-time=5s`, with buffers and bytes both
zero. YouTube's raw HLS audio fragments carry no usable timestamps, so the time
limit never fills and `hlsdemux` fetches far ahead of the audio decoder. Measured
in the guarded round `ytgst10`, RSS 117.5 MB at t=6 to 461.1 MB at t=43, at
53.6/54.6 C with 927 MB still available: the queue, not heat, not memory pressure.
The queue now carries `max-size-buffers=512`, `max-size-bytes=262144` and
`max-size-time=5s` - the values proven on the standalone audio-only reproduction
and in the fixed Kodi player.

## The end of a video, and the end of a list

Two faults sat at the end of the stream and were fixed in the same pin. An EOS from
the audio playbin was treated as the end of the picture: it tore the video down and,
because a `--watch` URL carries `list=<id>`, armed the next list entry; the error path
already told the audio branch apart and the EOS path now does too.

And the list fetch at EOS asked for the whole mix, which has no stated end: `yt-dlp`
enumerated it at a full core for minutes while holding every entry. The fetch now asks
for entries 1-200, more than an hour of playback needs. The stream and subtitle URL
fetches keep `--no-playlist`, without which the same enumeration happened at the start
of every load: 115 JSON objects, 17 MB streamed before it was killed.

## 1080p is the fetch, not a wish

`YTGST_HEIGHT=1080` reaches yt-dlp as the format string the client builds for that
height, with `--no-playlist`, run on the seat:

```text
resolution: 1920x1080 | format: 270 (Default, high)
picked: 270  h=1080  protocol=m3u8_native  vcodec=avc1.640028  ext=mp4
picked: 234  audio
duration: 7207
available heights: 27 45 90 144 180 240 360 480 720 1080
```

So the client hands GStreamer a 1080 H.264 HLS variant, and `duration: 7207` says
why a 60-minute round of this mix never reaches EOS. On the shipping build the client
states it itself at the start of the round - `YtGst: playing 1080p format 270+234 via
m3u8_native` - and the display path agrees: 22 DMA buffers of 80.7 MB, the largest
8 294 400 bytes, one 1920x1080 RGBA frame, attached to the display controller.

## The 60-minute round

`ytgst60c` played the mix URL at `YTGST_HEIGHT=1080` under the guarded sampler for
3600 samples, no `ABORT`, `telemetry_exit=0`. A sample costs 1.29 s of wall, so the
3600 samples span 4655 s (77.6 min) and the sink's content position advanced to
`1:17:09.625` - one second a second to the end.

| what | measured |
| --- | --- |
| picture | 111 000 sink buffers, last pts `1:17:09.625`, 24.0 fps; 5.005 s of content per 5 s |
| CPU, board | 0.41-0.78 cores in playback (mean 0.54), 1.37 peak at load |
| CPU, 4 Hz witness | 9 158 readings, none at or above 2.00 cores |
| CPU, single process | 107.8 % peak (`yt-dlp` at the initial fetch, one sample); no sample at or above 150 % |
| RAM, kernel | `MemAvailable` 1372 MB before playback, 1189 MB at the end; 183 MB drop, flat from t=601 |
| RAM, processes | total RSS 363 MB -> 542 MB; YtGst 114.6 MB before playback -> 179.1 MB once the pipeline is up, 178.9 MB at t=3600; 8-27 threads |
| RAM, display path | 22 DMA buffers, 80.7 MB steady; +55.8 MB over the 24.8 MB idle board; the largest buffer is 8 294 400 bytes, one 1920x1080 RGBA frame, attached to the display controller |
| temperatures | zones 50.1-54.9 C and 51.0-55.7 C; the guard's ceiling is 61 C |
| kernel / DRM | no kernel message during the round and no DRM complaint in its journal |

The guards: abort at zone >= 61 C, board CPU >= 2.00 cores per wall second, one
process >= 200 %, `MemAvailable` <= 350 MB, a 400 MB drop from the best seen, DMA rise
>= 300 MB or >= 700 MB total, 10 processes in D state, or a sampler loop delayed
>= 1.80 s. Beside the 1 s sampler the round records the journal, a live `dmesg -W`, the
4 Hz CPU witness and the display path's DMA buffers, and syncs the logs every 120 s.

Two rounds ended before 60 minutes and neither is a pass:

- `ytgst60` reached t=1272 with healthy telemetry (zones 52.8/53.6 C, player RSS
  183.9 MB, 15-23 % of a core, sink `0:26:41.850244444`) and was stopped by hand.
- `ytgst60b` reached t=1268 and the seat went hard-down. The CPU climb and the
  `yt-dlp` processes that held it in `ytgst60b` - one at a full core for 5+ minutes,
  RSS 50 -> 95.7 MB - were diagnostic yt-dlp runs started over SSH while the round
  was running, not the round itself; the clean round before it and the round above
  show no such climb.

The seat's hard-downs are a separate matter: a Dark and Darker round that was still
30 deep in the vendor queue died 1 min 46 s in with a kernel oops in `finish_fault`
(`pgd=0`) followed by `DRM_IOCTL_GEM_CLOSE` failures in `weston-start`; the YtGst
round above carries no oops and none of those messages.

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
