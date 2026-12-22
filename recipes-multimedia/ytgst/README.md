# YtGst - the YouTube client, and how to drive it on the seat

Detail file for `recipes-multimedia/ytgst/ytgst_git.bb`. The recipe keeps the pin
history and the build switches; the numbers and the measured rounds live in
[PROOF.md](PROOF.md).

## Load it

```bash
bitbake ytgst
```

## Use it on the seat

Start it from a terminal inside the seat's weston session, keeping the runtime dir the
socket lives in:

```sh
XDG_RUNTIME_DIR=/home/weston WAYLAND_DISPLAY=wayland-1 ytgst
```

The client queries YouTube with `yt-dlp`, streams the video through GStreamer and
draws a control panel plus a picture window of its own. What it can do, and what it
was measured to do:

- search and play a video, choose the resolution, set the playback speed, show
  subtitles
- download the resolution the panel shows as one plain mp4 (H.264 + AAC)
- panel sizes small, medium, large, extra large - the XL scale is clamped to the
  screen width
- 10 s of video are held in the queue between the demuxer and the parser, which is
  what keeps the content position at one second a second through an HLS segment
  hiccup
- plays a video, and a `--watch` URL that carries `list=<id>` keeps going into
  that playlist when the video ends: the list is asked for only at the end, so a
  video nobody lets finish costs nothing for it
- the audio the picture waits for is fetched at the decoder's real-time pace: the
  audio queue is bounded by buffers and bytes as well as by time
- an end of stream from the audio branch neither tears the picture down nor starts
  the next list entry

The switches the installed binary answers to, read out of it with `strings`:

| Variable | What it does |
| --- | --- |
| `YTGST_RENDERER=vulkan` / `=opengl` | overrides the renderer for one run; the build's default is OpenGL |
| `YTGST_VIDEO_DECODER` | the GStreamer decode element used for the picture |
| `YTGST_VIDEO_SINK` | points the picture at a different sink than `waylandsink`, for a measurement run |
| `YTGST_AUDIO_SINK` | points the audio branch at a file, which is how the sound was verified rather than guessed |
| `YTGST_NO_AUDIO=1` | plays the picture alone, to prove the audio branch is not what keeps the pipeline alive |
| `YTGST_DEBUG_FPS` | prints the frame rate and the height the playback locked onto, for a measurement run |
| `YTGST_HEIGHT` | sets the height the client asks for, for a measurement run |
| `YTGST_SEEK` | starts the first video part way in, in seconds, for inspecting a mark in a long stream |
| `YTGST_PLAYLIST_ID` | names the list a `--watch` URL continues into when the URL does not carry one, for a scripted run |

The window draws its own frame, and the picture goes into a Wayland sub-surface of it,
so the video fills exactly the area inside the frame. Why the compositor makes that
necessary - and what the panel, the sound, the queue and a 60-minute 1080p round were
measured to do - is in [PROOF.md](PROOF.md).
