# Kodi - the media centre that plays an IPTV playlist, and how to run it on the seat

Detail file for `recipes-multimedia/kodi/kodi_git.bb`. The recipe keeps the pin, the
patches and the build switches; the numbers, the measured IPTV legs and the failure
modes live in [PROOF.md](PROOF.md).

## Load it

```bash
bitbake kodi
```

Kodi is one deb of this layer. Everything it needs underneath already belongs
somewhere else, and that is deliberate: the ffmpeg halves it links are **this
board's ffmpeg**, whose two switches Kodi needs - the postprocessing library and
the https transport an IPTV list needs - live in
`layers/meta-watermelon-wine`, next to where the seat's ffmpeg is defined, and
not inside an app recipe. The three build-host tools Kodi runs **during** its
build come from beside it here: the layer's own `kodi-texturepacker` and
`kodi-jsonschemabuilder`, and flatbuffers' schema compiler through the
collection's own `flatbuffers-native` under its `-native` spelling. None of
those three lands on the seat - they run on the build host and their output is
compiled into Kodi. A cross-built Kodi cannot run seat-architecture copies of
them at build time, which is why the recipe names them and hands their staged
paths to Kodi's cmake.

What goes on the seat is the base deb plus the ffmpeg halves it asks for, and
those halves are the rebuilt ones, so their version sorts above what the seat
already carries:

```bash
dpkg -i 'kodi_21.3*-r0.04_arm64.deb'
dpkg -i 'ffmpeg_*-r0.2_arm64.deb' 'libav*_6.1.3-r0.2_arm64.deb' 'libpostproc*_6.1.3-r0.2_arm64.deb' 'libsw*_6.1.3-r0.2_arm64.deb'
dpkg --configure kodi
```

Two packaging findings the seat-side install has to know before `dpkg -i` can
finish, both read in [PROOF.md](PROOF.md): the deb's `Depends` names `libcdio`
while the seat carries that half under its soname name `libcdio19`, and the
seat's `waylandpp` half wants `libpugixml1`. Those two go in first, dpkg's own
soname-prefix rule matches the version-less name to the soname-named package,
and `dpkg --configure kodi` then closes the install at rc 0.

## Use it

Kodi draws a window of its own inside the seat's compositor. This build answers
exactly one window system, `wayland`, and it carries exactly one GL, GLES 2 over
the seat's EGL, which is what the recipe's port switch buys:

```sh
KODI_DATA=/tmp/kodi-u HOME=/home/root XDG_RUNTIME_DIR=/run/user/1000 \
  WAYLAND_DISPLAY=wayland-0 /usr/lib/kodi/kodi.bin \
  --windowing=wayland --debug --logging=console
```

The audio backend has to be named on this seat: `--audio-backend=pipewire`.
The default picks `alsa`, and the seat's `alsa` sink is broken by the games
layer's pipewire pin (`amixer` reports `Failed to get an audio device`), so
the default backend plays nothing at all. The panel and the TV are 48 kHz
(`weston.log`: `HDMI-A-1 1920x1080@60.0`), which is what the working pipewire
sink answers.

The invocation that is actually running on the seat, in the wayland session
weston started (that is `wayland-1`, and its runtime dir is weston's own home
here), is the measurement channel every number in `PROOF.md` comes from:

```sh
su weston -c 'cd /home/weston; export HOME=/home/weston \
  WAYLAND_DISPLAY=wayland-1 XDG_RUNTIME_DIR=/home/weston \
  PIPEWIRE_RUNTIME_DIR=/run/user/1000 \
  PULSE_SERVER=unix:/run/user/1000/pulse/native; \
  exec /usr/bin/kodi --audio-backend=pipewire --debug --logging=console'
```

`KODI_DATA` is how Kodi 21 is pointed at a writable home: the binary no longer
has a `-u` or a `-t`, and `-p` means `--portable`, not a path. Everything the
player writes then goes to `$KODI_DATA/userdata` (`special://masterprofile/`),
its log to `$KODI_DATA/temp`. A `kill -TERM` on the player exits cleanly and
writes its settings out, which is the polite way to end a measured run.

The binary's own log is the measurement channel - `--debug --logging=console`
writes the container it opened, the whole variant table of an HLS master, the
variant it chose, every segment ffmpeg fetched, the EGL and GL it got, the audio
device it selected and the ffmpeg version it linked. Everything below is read
off that log rather than guessed.

### The IPTV playlist

Kodi's own playlist provider reads `special://profile/playlists/video/`, so an
IPTV list is one file in the player's home, `#EXTM3U` plus one `#EXTINF` and one
URL per item, and `tvg-name` / `group-title` in the `#EXTINF` are what name the
channels. The provider picks it up at startup; opening it walks the items in
order, one after the other, and an item the demuxer cannot reach is skipped with
`Playlist Player: skipping unplayable item: <n>` and the walk continues - a
dead channel in a real list does not end the night.

An HLS master is measured the way a real IPTV client is asked to play it: Kodi
hands the URL to ffmpeg's own hls demuxer, that demuxer reads the master's
variant table and fetches the segments, and Kodi's own log names all of it.
**The transport is ffmpeg's, not Kodi's curl half** - which is why the seat's
ffmpeg needed the https switch above rather than anything inside this recipe,
and why the pre-switch run answers `https protocol not found, recompile FFmpeg
with openssl, gnutls or securetransport enabled` and refuses every item in the
list.

### The control channel

Kodi 21 ships its HTTP control server **off**: the settings definition file the
deb installs names `<default>false</default>` for `services.webserver`, so
nothing binds on 8080 and `curl http://127.0.0.1:8080/jsonrpc` answers
connection refused. What binds with no switch at all is Kodi's raw-TCP JSON-RPC
at `127.0.0.1:9090`, and the seat's busybox `nc` drives it:

```sh
printf '{"jsonrpc":"2.0","method":"Player.Open","params":{"item":{"file":"special://profile/playlists/video/iptv.m3u"}},"id":1}\n' \
  | nc 127.0.0.1 9090
```

`Player.Open`, `Player.GetActivePlayers` and `Playlist.OnClear` answer there;
`GetVersion`, `GetSystemInfo`, `File.*` and `Player.GetProgress` answer
`Method not found` - this build serves part of the namespace over the TCP port.
That channel is enough for a measurement: it starts a play, and the log carries
what the play did.

If the HTTP server is wanted anyway, the way to turn it on is not the settings
file Kodi writes. Kodi's `--settings=<file>` argument is loaded through the
*advancedsettings* loader - an unwrapped file answers `Error loading <file>, no
<advancedsettings> node` - so the drop-in has to be an `<advancedsettings>`
document carrying the `<services>` grouping, and neither a `<settings
version="2">` file nor the dotted `<setting id="services.webserver">` form
takes effect. The file is a runtime drop-in written into the installed tree;
this recipe does not ship one, since nothing on the seat's media path needs the
HTTP server.

## What the switches buy, in one line each

The port is `-DCORE_PLATFORM_NAME=wayland` with `-DAPP_RENDER_SYSTEM=gles`:
Kodi's own Wayland client, compiled against protocol classes `waylandpp`'s
scanner generates during the build, drawing GLES 2 through the seat's EGL -
the same shape this board's other players use. `ENABLE_APP_AUTONAME=OFF` keeps
the binary's name at `kodi.bin` rather than renaming it after the port, so the
seat types one name. The internal copies Kodi would otherwise compile from its
own vendored sources are off for exactly the libraries this collection has a
recipe for and on for exactly the two it does not - the fft source is in the
pinned tree, so keeping it costs no download, and the fuzzy-compare helper is
the one library the collection has nothing for, which is why Kodi bootstraps it
at build time with its own autotools and why the four `files/` patches and the
`autoconf`/`automake`/`m4`/`libtool-cross` names in `DEPENDS` exist at all.
Bluray is not switched off, it is not switchable: this collection carries no
libbluray recipe anywhere and Kodi's cmake only builds those dirs when it finds
the library, so an IPTV playlist has no disc path.

### The two settings and the twelve variables this seat adds

Both are defined in `system/settings/linux.xml`, invisible in the GUI and
default off, so an untuned install is the stock ffmpeg path. They are set from
the settings editor or straight in `userdata/guisettings.xml`:

| setting | what it buys |
| --- | --- |
| `videoplayer.usegstreamerdecode` | the VPU at `/dev/video5` decodes, through the layer's GStreamer codec: same frame rate, 24% less of the board's CPU |
| `videoplayer.usegstreamerwindow` | on top of that, the picture is shown in a window of its own, a sub-surface of Kodi's below its content: the shape the seat runs, and Kodi lays down for as long as the film plays |

What the seat's build does with a film, in the order the seat's log says it:
`CreateNewWindow` opens the film's window - a plain panel-sized window whose surface
is a sub-surface of Kodi's own, below Kodi's content - `OpenFilmBand` opens the band,
and `SetFilmOnPanel` lays Kodi down: `no swap, no attach, no commit`.

The film is **a window of its own**, drawn by the sink there, and Kodi itself
**lays down** for as long as the film runs - no draw, no swap, no commit, its buffer
left alone - which is the "temporary close when a video plays, just to save CPU
memory" the seat asks for: measured with a film running, `kodi.bin` is 8-10% of a
core and weston 3-10%. Over the film sits the **band**, one strip of Kodi's own 72
rows along the bottom edge of the panel (rows 1008..1079 of the 1080 rows): a
**draggable progress bar** and three squares for pause, play and stop, all answering
the pointer, with Kodi's own arrow drawn by the band itself. One press of ESC closes
the film and Kodi comes back in the state it was in when it laid down. `YtGst` is the
shape this came from: its bar and buttons are one QML strip over the picture, and
here they are one strip of Kodi's own rows, because Kodi's own seek dialog is the
only thing on the seat that knows where the film is.

r0.85 and r0.86 measure the sound's place off the room, not off Kodi's books. The picture
is now *held at the film's first frame* until the audio engine has moved 300 ms
(`the picture waits for the film's sound: the ear has not moved 0.3 s yet`, then
`the sound started, 514 packets held for it are fed now`), because that row is fiction at
a film's open - there it read `reached 0.000 s, the audio engine holds 0.023 s`, and
`reached -0.135 s` 3.1 s later - and honest only once its place has run, which is the same
signal 0052's feed gate uses. What the picture then pays for is what the seat's own
recording says: r0.85's sum was wrong by 1.9 s the other way, counting the room's audio
latency twice and placing the film's beginning at the newest packet demuxed instead of at
the first frame this pipeline shows, which put the picture 2.4 s BEHIND the sound where
r0.84 had it 1.2 s AHEAD of it. r0.86 counts it once, and negative: recorded off the seat's
own sink (`arecord -D pipewire` on the seat takes the mix that reaches the speakers, and
three 2 kHz clicks played into that same sink with `aplay` place the recording's axis to
~30 ms), this room's speakers deliver the film 300 ms AHEAD of what the audio engine
reports. Measured with the film's own marks - `beeps.mp4` is the ruler film's video with
one 1 kHz beep at 5, 20, 35, 50, 65, 80, 95 and 110 s at BBB's own 44.1 kHz stereo AAC,
zero A/V offset by construction, and `beeps48.mp4` the same beeps at 48 kHz mono MP3 -
the apart goes from r0.84's -1.24 s and r0.85's +1.84 s to -0.32 s over ten passes, and
after a forward +30 s jump from -0.66 s to -0.36 s. r0.87 pays that last 0.3 s as the
head start, and says so: `this seat's speakers run -300 ms off what its audio engine
reports, measured off the seat's own sink`. Measured on r0.87: apart -0.11 s over ten
passes at a film's opening (steady rows +0.20 s), +0.09 s after a +30 s forward jump,
and -1.65 s after a -20 s backward one - a backward seek restarts the sound cold (its
marks came 3.69 s behind the film, against 0.66 s after a forward jump) and the picture's
1400 ms hold covers only a warm restart, so r0.88 pays 1700 ms more at a backward seek's
placement, bounded to what the sound needs and not to the jump's distance.

How a jump is asked decides what a jump row means. Kodi 21.3's `PlayerOperations::Seek`
reads `value` as an OBJECT - `{"value":{"seconds":30}}`, `{"percentage":50.0}`,
`{"step":"bigforward"}` - and counts seconds RELATIVE, not as a place; a bare number
comes back "Invalid type" and no jump happens at all, so a rig that sends one measures a
film that never jumped.

The codec reads twelve environment variables. All of them are A/B switches for one
measurement or other, and the seat's own log line names the number each one moves:

| variable | what it sets |
| --- | --- |
| `KODI_GST_SINK_SYNC` | default on: the sink paces the panel, every picture held until its own stamp is due, measured 59.0-60.6 fps; `=0` brings the feeding side's pacing back, the shape that held packets in clumps and starved the panel |
| `KODI_GST_FILM_STAMPS` | default off: stamp the pictures with the media's own seconds as the sink counts them. `=1` asks for the film's own running time, which measured `2 frames in the last second` on the pad and a panel that screenshots black - see PROOF.md |
| `KODI_GST_SOUND_OFFSET` | default on: the picture waits for the film's sound before the first frame goes out |
| `KODI_GST_SOUND_OFFSET_MS` | default measured: how long that wait is, ms, decided once per film from five samples (measured 144-151 ms, spread under 8 ms); a number here fixes it instead |
| `KODI_GST_SOUND_ANCHOR` | default on: that one decision may move the film's schedule; within a 30 ms dead band nothing is moved, and one decision never moves it more than 1 s, since a correction every second is a hold every second and that slowed a 15 s film to 0.6x |
| `KODI_GST_PACE_ON_SOUND` | default on: the film's picture is held at its first frame until the film's own sound has started; a seek's rebuild re-arms it and a backward seek does not wait |
| `KODI_GST_SOUND_LATENCY_MS` | default -300: how far this room's speakers run off what its audio engine reports, measured by recording the seat's own sink |
| `KODI_GST_SOUND_START_MS` | default 300: the head start paid where a film's picture is placed, ms, on top of that wait |
| `KODI_GST_SEEK_HOLD_MS` | default 1400: the hold paid where a seek's picture is placed, ms |
| `KODI_GST_CLOCK_REPORT` | default on: the pair row, once a second, `the picture stands N ms ahead of the sound ... the panel is at T s from ... the ear is at T s` |
| `KODI_GST_TARGET_LEAD` | where the panel should sit against the film's sound, ms; default 0 |
| `KODI_GST_PUSH_AHEAD` | how far packets may be handed over *before* the film's own schedule, ms; default 300 |
| `KODI_GST_FOLLOW_SOUND` | aim the panel at the sound's measured position instead of the film's schedule; off |
| `KODI_GST_EMBED` | `1` draws the film into Kodi's own surface instead of its own window; measured black (mean luma 9 of 255) while Kodi is laid down, because nothing commits that surface. `=main` is dead for the same reason |
| `KODI_BAND` | `=0` never opens the band, so the same build measures the film with and without it - the band was never the CPU cost |

Two more the window system reads: `KODI_VIDEO_WINDOW_TEST` opens the film's window at
all, and `KODI_VIDEO_WINDOW_ABOVE` puts its surface above Kodi's instead of below,
which is where the film's own window went when Kodi's opaque surface covered it.

A stream the new codec cannot open is refused and says so in the log:
`0017` leaves the ffmpeg video codec out of the build and `0018` takes the
ffmpeg fallback out of the codec factory, so there is no second decoder here
to fall back to. What is not refused is a container whose parameter sets Kodi's
own bitstream converter cannot read - an MPEG-TS, an avi - which goes to
`h264parse` untouched. A VP8 or VP9 stream is refused: this codec opens h264
only.

## Files

```
kodi_git.bb                                   the recipe: the pin, the fifty-eight patches, the port, the cmake switches, FILES, RDEPENDS
files/0001-point-the-internal-autotools-at-the-target-triple.patch
files/0002-let-the-hand-built-player-addon-links-see-the-board-s-c-library.patch
files/0003-let-the-flatbuffers-finder-take-a-named-host-flatc.patch
files/0004-let-the-internal-fstrcmp-link-the-archive-kodi-names.patch
files/0005-create-the-gstreamer-video-codec-header.patch
files/0006-create-the-gstreamer-video-codec-source.patch
files/0007-give-the-settings-a-key-for-the-gstreamer-decode-switch.patch
files/0008-define-the-gstreamer-decode-switch-for-linux.patch
files/0009-register-the-gstreamer-codec-where-the-wayland-window-builds.patch
files/0010-build-and-link-the-gstreamer-codec-into-the-video-codecs.patch
files/0011-give-the-settings-a-key-for-the-gstreamer-video-window.patch
files/0012-define-the-gstreamer-video-window-setting-for-linux.patch
files/0013-open-a-video-window-underneath-kodi-s-own-in-the-wayland-window-system.patch
files/0014-show-the-codec-s-frame-in-the-video-window.patch
files/0015-leave-the-frame-out-of-the-gles-draw-while-the-video-window-is-in-use.patch
files/0016-cut-the-video-window-s-rectangle-out-of-kodi-s-own-frame.patch
files/0017-leave-the-ffmpeg-video-codec-out-of-the-build.patch
files/0018-take-the-ffmpeg-video-fallback-out-of-the-codec-factory.patch
files/0019-leave-the-drm-prime-codec-out-of-the-wayland-registration.patch
files/0020-keep-one-progress-bar-above-the-video-in-the-seek-dialog.patch
files/0021-measure-where-the-sound-is-in-the-pipewire-audio-sink.patch
files/0022-..0035-*.patch                 the film's own window, Kodi laying down for the film, its buffer back on the panel when the film lets go
files/0036-..0049-*.patch                 the film's band: its window, its 72 rows, the draggable bar, the three squares under the pointer, Kodi's own arrow
files/0050-..0061-*.patch                 the seat's two clocks: the sink pacing the panel, the picture waiting for the film's sound, the sound's own place in the film published by the audio sink, the pair of them reported
files/0062-..0066-*.patch                 the film's own head start paid once, a seek placed by measurement, a drag that is not a drift
files/0067-a-drag-is-not-a-drift-and-a-seek-places-the-schedule-now.patch   r0.75..r0.84, one round measured at a time: the panel answers the hold paid at a film's open (800 ms, what Kodi's audio engine holds) and at a landing (1400 ms, the buffer the restarted sound refills); the schedule's own walk, the feed's phase and a guessed cost of restarting the sound are all measured wrong and stand down
README.md                                     this file: load and use
PROOF.md                                      the pin, the patch mechanisms, the debs, the seat install, the IPTV measurement, the frame-rate measurement, failure modes
```
