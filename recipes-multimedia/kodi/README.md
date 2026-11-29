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

### The two settings and the five variables this seat adds

Both are defined in `system/settings/linux.xml`, invisible in the GUI and
default off, so an untuned install is the stock ffmpeg path. They are set from
the settings editor or straight in `userdata/guisettings.xml`:

| setting | what it buys |
| --- | --- |
| `videoplayer.usegstreamerdecode` | the VPU at `/dev/video5` decodes, through the layer's GStreamer codec: same frame rate, 24% less of the board's CPU |
| `videoplayer.usegstreamerwindow` | on top of that, the picture is shown in a window of its own under Kodi's, which is the way off Kodi's own 32 pictures a second, if it measures better |

The codec reads five environment variables, all of them tuned from the seat's
own log line - the one that says how many pictures the pad was given, where
the panel sits against the wall and where the sound sits:

| variable | what it sets |
| --- | --- |
| `KODI_GST_PUSH_AHEAD` | how far packets may be handed over *before* the film's own schedule, ms; default 300 |
| `KODI_GST_TARGET_LEAD` | where the panel should sit against the wall, ms; default 0, which is where the sound measured out |
| `KODI_GST_FOLLOW_SOUND` | aim the panel at the sound's measured position instead of the wall; off, since the two are inside one frame of each other without it |
| `KODI_GST_EMBED` | `0` shows the picture through the sink's own window, the shape that works here; the embedded path stays black, `PrimeVideoSurface()` is not implemented |
| `KODI_GST_SINK_SYNC` | let the sink pace the decoder; starves it to 0.1-1.4 fps on this board, off |

A stream the new codec cannot open is refused and says so in the log:
`0017` leaves the ffmpeg video codec out of the build and `0018` takes the
ffmpeg fallback out of the codec factory, so there is no second decoder here
to fall back to. What is not refused is a container whose parameter sets Kodi's
own bitstream converter cannot read - an MPEG-TS, an avi - which goes to
`h264parse` untouched. A VP8 or VP9 stream is refused: this codec opens h264
only.

## Files

```
kodi_git.bb                                   the recipe: the pin, the twenty-one patches, the port, the cmake switches, FILES, RDEPENDS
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
README.md                                     this file: load and use
PROOF.md                                      the pin, the patch mechanisms, the debs, the seat install, the IPTV measurement, the frame-rate measurement, failure modes
```
