# Kodi - the media centre the seat shows, and how it is put there

Kodi is built and installed under the package name `kodi`. It is the media centre
behind the film on the seat, but it does not decode the film itself: its
`playercorefactory.xml` rule hands films to the panel app,
`/usr/bin/kodi-gst-player`, built by `kodi-gst-player.bb` beside this file, and
that app drives the VPU. Kodi's own FFmpeg is only for Kodi's internals, image
previews and fallback; no film played through this wiring reaches Kodi's own
decoder. (The earlier `kodi-ffmpeg` package name and the old GStreamer-codec
Kodi tree are described below.)

## Load it and install it on the seat

```
bitbake kodi
```

The seat may still hold the old `kodi-ffmpeg` package. Remove it first, install
the new `kodi` package, and keep the userdata under `/home/weston/.kodi`
untouched:

```
dpkg -r kodi-ffmpeg
dpkg -i kodi_*.deb
kodi --version
```

The old GStreamer-codec Kodi that decoded films itself is no longer built by this
layer; it stays in git history and in the build host's scratch archive.
The old FFmpeg-request recipe is also gone, kept at
`~/scratch/archive-ffmpeg-request-layer`.

The recipe builds Kodi with Python enabled so Python add-ons can start. That
needs SWIG and Groovy, and Kodi's code generator needs a JVM; the layer does not
ship a JVM, so the build host's `local.conf` names one twice, as `JAVA_HOME` and
as `-DJava_JAVA_EXECUTABLE`, and the recipe unpacks the Groovy archives into
`${WORKDIR}/kodi-codegen-deps` itself. Details are in `PROOF.md`.

## Start it fullscreen, which is what takes the window bar away

```
systemd-run --user --unit=kodi-gst --collect \
    --setenv=HOME=/home/weston --setenv=XDG_RUNTIME_DIR=/home/weston \
    --setenv=WAYLAND_DISPLAY=wayland-1 \
    /usr/bin/kodi --standalone -fs
```

`-fs` is Kodi's own flag. Kodi normally draws its own decorations - a title bar
with maximize, minimize and close, plus border bands - and refuses them when the
window is fullscreen. An old patch overruled that, which is why the bar was there
before; the current patch puts the fullscreen answer back. A windowed Kodi started without `-fs` still gets the bar,
as upstream intends.

Closing things now that the bar is gone: **ESC** on the seat's keyboard closes the
film, the panel app draws its own **X** for the same thing, and Kodi itself is
stopped with `systemctl --user stop kodi-gst`.

Run one Kodi, through its systemd unit or the harness. A second
`/usr/lib/kodi/kodi.bin` started by hand with no unit leaves two fullscreen Kodi
windows stacked on the seat, and the session then looks audio-only with no
picture. The film harness clears any running `kodi.bin` before it starts Kodi, so
every run begins with one clean instance. Kodi stops cleanly on SIGTERM, the
signal `systemctl --user stop` sends.

## Drive it from a script: the JSON-RPC socket

Kodi answers JSON-RPC on its TCP socket; `services.webserver` is off in this
image, so there is no HTTP helper to reach for. Send one JSON object per
connection and close the write side; that close is what makes it answer:

```
q() { ( printf "%s" "$1"; sleep 1 ) | nc <kodi-host> <rpc-port>; }
q '{"jsonrpc":"2.0","method":"Player.Open","params":{"item":{"file":"https://…/master.m3u8"}},"id":"kodi"}'
# {"id":"kodi","jsonrpc":"2.0","result":"OK"}
```

A client that terminates the object with a newline (or two) and keeps the
socket open gets no answer on this build. `Player.Stop` takes a `playerid` and
answers `OK` the same way.

Ask `Player.GetProperties` only for the names this build's enum knows - `time`,
`totaltime`, `speed`, `live` - because one unknown name invalidates the whole
call: `percent` answers with an error about an unmatched array element and the
rest of the list is never read.

While the panel app plays, Kodi's own player reports zero `time` and `totaltime`
for the item: Kodi handed the decode off and is not the player any more. Measure
the app instead - `ps`, its argv, `/proc/<pid>/fd` for `/dev/videoN` - and the
log line `ExecuteAppLinux: "/usr/bin/kodi-gst-player" "<address>"` that
announces the hand-off. A hand-off that ends is logged
`ExecuteAppLinux: Failure` with the app's exit status.

## While the panel app owns the picture

Kodi's application notices that its player is an external process and puts its
GUI away for the duration of that hand-off:

- the skin name and the active window - and the focused control inside that
  window - are remembered;
- rendering is switched off, background jobs are paused, and the skin's windows,
  textures and fonts are unloaded;
- after the panel app process has gone away, the same remembered skin and window
  are loaded and activated, the focused control is restored, jobs are resumed and
  Kodi's rendering is switched back on.

This is the seat-specific GUI-sleep patch.
With rendering off and the skin unloaded, a Kodi that has handed its picture away
is nearly idle.

When a film ends, the panel app closes itself
(`qml: kodi-gst-player: closing the player`) and Kodi wakes with its menu restored
(`CApplication: the external player is done - the GUI is awake again`).

## The IPTV client, and what the control panel knows

`kodi-addons-iptvsimple.bb` builds Kodi's IPTV Simple client. It is built from
source here because Kodi's binary add-on mirrors carry no Linux build this seat
can install. The recipe patches out the inputstream imports the upstream
add-on asks for and this collection does not carry, which lets the client load
against Kodi's own built-in HLS handling. The package also depends on
`libpugixml1`, which the add-on loads at run time.

The repository carries the mechanism, not a channel list. The seat's generated
playlist lives under `/gamedata/iptv` on its card, and the userdata file
that names that playlist is written by `meta-watermelon-wine`'s rootfs
post-process. A later seat can get the same wiring without inheriting somebody
else's channel addresses.

The panel app, `kodi-gst-player`, names three faces of what Kodi can hand it:
`isMovie`, `isYouTube`, and `isIptv`. The buttons that belong to the search-player
face - speed and CC - stay available for YouTube. For IPTV, speed stays in the
strip but is drawn as a disabled control, and CC becomes a real control only when
the channel actually offers subtitle tracks. A disabled control is not hidden: it
keeps its place in the row, fades, and its mouse area is switched off.

## Samsung TV Plus, the free live-TV list the seat can watch with no account

`slyguy.samsung.tv.plus`, `script.module.slyguy` and `slyguy.dependencies` travel
in one allarch package, `kodi-addons-samsungtvplus.bb`, beside this file. Nothing
in them compiles: each zip is copied into `/usr/lib/kodi/addons/<id>` in the shape
the add-on already has, which is why the recipe owns its `PKGR` counter and
clears the copied files' owner.

Nothing has to be paid for, signed in or unlocked to watch it. The add-on's own
`addon.xml` asks for no account and no credential of any kind, its channels are
plain HLS rather than the Widevine streams the rest of that repository leans on,
and the resolved address is handed to the seat's `playercorefactory.xml` rule, so
these channels decode on the VPU like the films and the IPTV channels do. The
channel list is read when the panel asks for it, from `i.mjh.nz`; a station is
resolved through `https://jmp2.uk/stvp-<id>`, and the add-on's own local proxy
answers on loopback on the way.

One patch takes out exactly two things, both so the seat keeps the versions
this recipe fetched: the `<import>repository.slyguy</import>` both modules declare, which
would have Kodi resolve them against a third-party repository the image does not
carry, and the `check_repo()` import and call in the common code's service loop,
which downloads that repository's `addon.xml` and replaces the files on the seat
when its timer comes round. `repository.slyguy` itself is deliberately not
shipped. The missing `inputstream.adaptive` complaint in the log is harmless for
these channels because they are plain HLS.

Licensing is stated, not guessed: upstream carries an empty `<license/>` element
and no licence file in any of the three zips, so the recipe declares
`LicenseRef-SlyGuy-No-License` and ships that statement with the package, the
same way the devilutionx engine beside this layer carries its own non-standard
terms. `slyguy.dependencies` bundles third-party Python modules that also ship
no licence of their own, which is part of what that note covers; a seat that
needs a stated licence should not carry these three add-ons.

## YouTube without a sign-in: `plugin.video.ytdlp`

`kodi-addons-youtube-ytdlp.bb` builds the add-on package, and the add-on itself
is `plugin.video.ytdlp`. It is a Kodi video plugin, not another YouTube API
client, not a second player, and not a resolver for the film it hands over. A
search is `yt-dlp --flat-playlist`, so the list comes from yt-dlp's titles, ids
and thumbnails and the add-on does not ask for the playback formats a search
does not need. Each film it offers is identified by the plain watch page.

Kodi classifies that address as an internet stream, and the seat's
`playercorefactory.xml` rule gives it to `/usr/bin/kodi-gst-player` - the same
hand-off used for a direct HLS address, an IPTV channel and a Samsung TV Plus
channel. The panel app names the film from the watch page, resolves it with
yt-dlp, and plays the H.264 HLS rung on the VPU. Nothing in this path asks for an
account, an API key, a sign-in, a cookie, InputStream.Adaptive or a third-party
add-on repository.

Install the add-on beside the others:

```
dpkg -i kodi-addons-youtube-ytdlp_*.deb
```

The same panel app also carries the older `plugin.video.youtube` hand-off: it
reads the film id from the manifest address, resolves it with yt-dlp, and asks
for the seat's own height unless `YTGST_HEIGHT` says otherwise. Its add-on
switches `kodion.mpd.videos=false` and `kodion.video.quality.isa=false` keep the
film on this path instead of Kodi's own player.

An audio-only HLS stream's sound branch keeps its fetch inside a bounded queue:
buffer, byte and time limits stand together. `hlsdemux`'s raw audio fragments do
not offer a time-sized queue timestamps it can count, so the old time-only
ceiling left that fetch unbounded; the byte and buffer ceilings give it a real
back-pressure and keep the demuxer paced with the sound it is asked to play.

## Stops, hand-offs and limits

- A refused stream now ends the panel app itself: it logs the GStreamer error
  and closes the session (`GStreamer error: Forbidden`,
  `the stream failed in a Kodi session - closing`,
  `qml: kodi-gst-player: closing the player`). Before that fix the app stayed
  running with no picture.
- `Player.Stop` is not a hand-back: on a direct `https://.../master.m3u8` it
  answers `OK` while the panel app keeps running and Kodi stays asleep behind it,
  and on a `plugin://` item Kodi takes down the whole application. That is why
  the app ends its own Kodi session when a stream fails.
- Not every stream row hands off to the panel app; some are played by
  `kodi.bin` itself, so `ps` says which process has the film.
- A local `.m3u8` behaves like a file, not a stream: the rule hands a resolved
  segment to the app by extension.
- Kodi's own player software-decodes and cannot hold high-frame-rate full-HD
  playback; its audio stays in time while the picture drops frames. The panel
  app is the smooth VPU route.

The build notes and what was checked behind all of this are in `PROOF.md` beside
this file.
