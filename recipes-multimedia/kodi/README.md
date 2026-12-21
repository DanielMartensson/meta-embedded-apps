# kodi - what this recipe is, and how the seat runs it

Built and installed on the seat as `kodi` (the package name `kodi-addons-youtube`
Depends on). This is the Kodi that is on screen: the media centre behind the film,
the one whose `playercorefactory.xml` rule execs the panel app
(`/usr/bin/kodi-gst-player`, built by `kodi-gst-player.bb` beside this file), and what decodes
the film on the VPU. Kodi's own FFmpeg stays a build and fallback detail; no film
played through this wiring reaches it - measured on the seat, while a film played,
the app's `/proc/<pid>/fd` list held `/dev/video0` and `kodi.bin`'s held none.
(`video5` was the number in the earlier round: the number is the boot's, not the
file's, so quote the one the boot gives.)

## Start it fullscreen, which is what takes the window bar away

    systemd-run --user --unit=kodi-gst --collect \
        --setenv=HOME=/home/weston --setenv=XDG_RUNTIME_DIR=/home/weston \
        --setenv=WAYLAND_DISPLAY=wayland-1 \
        /usr/bin/kodi --standalone -fs

`-fs` is Kodi's own flag (`-fs  Runs Kodi in full screen` in `kodi --help`). Kodi
draws its own decorations - a title bar carrying maximize, minimize and close, plus
border bands - and refuses them in the fullscreen class. Patch 0023 of this chain
used to overrule that, which is why the bar was there at all; patch 0033
(`0033-let-a-fullscreen-kodi-have-no-title-bar-and-its-border.patch`) puts the
fullscreen answer back. A windowed Kodi - without `-fs` - still gets the bar, as
upstream intends.

Closing things, since the bar is gone: **ESC** on the seat's keyboard closes the
film (measured by hand on the seat's own Dell keyboard), the panel app draws its
own **X** for the same thing, and Kodi itself is stopped with
`systemctl --user stop kodi-gst`.

## Drive it from a script: the JSON-RPC on TCP 9090

Kodi here answers JSON-RPC on plain TCP 9090 - `services.webserver` is off in
this image, so there is no HTTP helper to reach for. Send one JSON object per
connection and close the write side; that close is what makes it answer:

    q() { ( printf "%s" "$1"; sleep 1 ) | nc 127.0.0.1 9090; }
    q '{"jsonrpc":"2.0","method":"Player.Open","params":{"item":{"file":"https://…/master.m3u8"}},"id":1}'
    # {"id":1,"jsonrpc":"2.0","result":"OK"}

A client that terminates the object with `\n` (or `\r\n`, or two of them) and
keeps the socket open gets no answer at all on this build. `Player.Stop` takes
`{"playerid":1}` and answers `OK` the same way.

Ask `Player.GetProperties` only for the names this build's enum knows - `time`,
`totaltime`, `speed`, `live` - because one unknown name invalidates the whole
call: `percent` answers `-32602 … array element at index 3 does not match`,
with the rest of the list never read.

While the panel app plays, Kodi's own player reports `time` 0 and `totaltime` 0
for the item: Kodi handed the decode off and is not the player any more. Measure
the app instead - `ps`, its argv, `/proc/<pid>/fd` for `/dev/videoN` - and the
log line `ExecuteAppLinux: "/usr/bin/kodi-gst-player" "<address>"` that announces
the hand-off. A hand-off that ends is logged `ExecuteAppLinux: Failure: 15`.

## Install on the seat

The seat can hold a `kodi-ffmpeg` package from the old name. Remove it first, then
install this one, keeping the userdata (`/home/weston/.kodi`) untouched:

    dpkg -r kodi-ffmpeg
    dpkg -i kodi_21.3-r0.86_arm64.deb
    kodi --version

The archived GStreamer-codec Kodi (58 patches, the one that made Kodi decode
films itself) is not built by this layer any more: it lives at
`~/scratch/archive-kodi-gstreamer-r088/kodi` and in git history.

Numbers for the bar and for who decodes what live in `PROOF.md` beside this file.
## The IPTV client, and what the control panel knows

`kodi-addons-iptvsimple.bb` builds Kodi's IPTV Simple client. It is built from
source here because Kodi's binary add-on mirrors carry no Linux build this seat
can install. The recipe patches out the three inputstream imports the upstream
add-on asks for and this collection does not carry, which lets the client load
against Kodi's own built-in HLS handling.

The repository carries the mechanism, not a channel list. The seat's generated
playlist lives under `/gamedata/iptv` on its card, and the small userdata file
that names that playlist is written by `meta-watermelon-wine`'s rootfs post-
process. A later seat can get the same wiring without inheriting somebody
else's channel addresses.

The panel app, `kodi-gst-player`, now names three faces of what Kodi can hand
it: `isMovie`, `isYouTube`, and `isIptv`. The buttons that belong to the
search-player face - speed and CC - stay available for YouTube. For IPTV, speed
stays in the strip but is drawn as a disabled control, and CC becomes a real
control only when the channel actually offers subtitle tracks. A disabled
control is not hidden: it keeps its place in the row, fades to 0.4 opacity,
and its mouse area is switched off.

## Samsung TV Plus, the free live-TV list the seat can watch with no account

`slyguy.samsung.tv.plus` 0.2.5, `script.module.slyguy` 0.87.9 and `slyguy.dependencies`
0.0.30 travel in one allarch package, `kodi-addons-samsungtvplus.bb`, beside this file.
Nothing in them compiles: each zip is copied into
`/usr/lib/kodi/addons/<id>` in the shape the add-on already has, which is why the
recipe owns its `PKGR` counter and clears the copied files' owner.

Nothing has to be paid for, signed in or unlocked to watch it. The add-on's own
`addon.xml` asks for no account and no credential of any kind, its channels are
plain HLS rather than the Widevine streams the rest of that repository leans on,
and the resolved address is handed to the seat's `playercorefactory.xml` rule, so
these channels decode on the VPU like the films and the IPTV channels do. The
channel list is read when the panel asks for it, from `i.mjh.nz`; a station is
resolved through `https://jmp2.uk/stvp-<id>`, and the add-on's own local proxy
answers on `127.0.0.1:8095` on the way.

One patch, `0001-keep-these-add-ons-at-the-versions-this-recipe-fetched.patch`,
takes out exactly two things, both so the seat keeps the versions this recipe
fetched: the `<import>repository.slyguy</import>` both modules declare, which
would have Kodi resolve them against a third-party repository the image does not
carry, and the `check_repo()` import and call in the common code's service loop,
which downloads that repository's `addon.xml` and replaces the files on the seat
when its timer comes round. `repository.slyguy` itself is deliberately not shipped.

Licensing is stated, not guessed: upstream carries an empty `<license/>` element
and no licence file in any of the three zips, so the recipe declares
`LicenseRef-SlyGuy-No-License` and ships that statement with the package, the
same way the devilutionx engine beside this layer carries its own non-standard
terms. `slyguy.dependencies` bundles third-party Python modules that also ship
no licence of their own, which is part of what that note covers; a seat that
needs a stated licence should not carry these three add-ons.

## While the panel app owns the picture, Kodi puts its own menu away

Kodi's application notices that its player is an external process and puts its GUI
away for the duration of that hand-off:

- the skin name and the active window - and the focused control inside that window -
  are remembered;
- rendering is switched off, background jobs are paused, and the skin's windows,
  textures and fonts are unloaded;
- the application loop lengthens its idle pause to 500 ms while the panel app
  owns the screen;
- after the panel app process has gone away, the same remembered skin and window
  are loaded and activated, the focused control is restored, jobs are resumed and
  Kodi's rendering is switched back on.

This is the seat-specific Kodi patch `0041-kodi-puts-its-gui-away-while-the-external-player-owns-the-picture.patch`.

## One Kodi, and a film that plays to its end

Run one Kodi, through its systemd unit or the harness. A second
`/usr/lib/kodi/kodi.bin` started by hand with no unit leaves two fullscreen
Kodi windows stacked on the seat, and the session then looks audio-only with no
picture. The film harness clears any running `kodi.bin` before it starts Kodi,
so every film run begins with one clean instance. Kodi also stops cleanly when
it is sent SIGTERM, the signal `systemctl --user stop` sends.

The 1080p Big Buck Bunny film on the seat's card plays through the panel app
while Kodi sleeps behind it: the panel window carries the picture and its
controls, and `kodi.bin` holds no video device. When the film ends, the panel
app closes itself (`qml: kodi-gst-player: closing the player`) and Kodi wakes
with its menu restored (`CApplication: the external player is done - the GUI is
awake again`).

## YouTube without a sign-in: `plugin.video.ytdlp`

`kodi-addons-youtube-ytdlp.bb` builds the add-on package, and the add-on itself
is `plugin.video.ytdlp`. It is a small Kodi video plugin, not another YouTube API
client, not a second player, and not a resolver for the film it hands over.
A search is `yt-dlp --flat-playlist`, so the list comes from yt-dlp's titles,
ids and thumbnails and the add-on does not ask for the playback formats a search
does not need. Each film it offers is identified by the plain watch page.

Kodi classifies that address as an internet stream, and the seat's `playercorefactory.xml`
rule gives it to `/usr/bin/kodi-gst-player` - the same hand-off measured for a
direct HLS address, an IPTV channel and a Samsung TV Plus channel. The panel app
names the film from the watch page, resolves it with yt-dlp, and plays the H.264
HLS rung on the VPU. Nothing in this path asks for an account, an API key, a
sign-in, a cookie, InputStream.Adaptive or a third-party add-on repository.

Install the add-on beside the others:

    dpkg -i kodi-addons-youtube-ytdlp_1.0-r0.0_all.deb

An audio-only HLS stream's sound branch keeps its fetch inside a bounded queue:
buffer, byte and time limits stand together. `hlsdemux`'s raw audio fragments do
not offer a time-sized queue timestamps it can count, so the old time-only ceiling
left that fetch unbounded; the byte and buffer ceilings give it a real back-
pressure and keep the demuxer paced with the sound it is asked to play.
