# Kodi: the record

## What it is, and why it is here

Kodi is the media centre on the seat, installed under the package name `kodi`.
It draws the interface, but the film on screen is decoded in the panel app,
`/usr/bin/kodi-gst-player`: the seat's `playercorefactory.xml` hands films and
streams to that app, which uses the VPU. Kodi's own FFmpeg stays a build and
fallback detail.

The recipe once rode under the name `kodi-ffmpeg`. Renaming it to `kodi` while
keeping the old version scheme was refused by bitbake at packaging time because
the package version went backwards for that package name, so the package counter
continues the earlier line. The old GStreamer-codec Kodi that decoded films
itself is no longer built by this layer; it lives in git history and in
the build host's scratch archive. The old `ffmpeg-request` recipe and its probe
are also gone, kept at `~/scratch/archive-ffmpeg-request-layer`.

## The window bar: what draws it, and how it was removed

Kodi normally draws its own decorations - a title bar with maximize, minimize and
close, plus border bands. One function decides it,
`CWindowDecorator::StateHasWindowDecorations`, by returning true only when the
compositor provides a subcompositor and the surface is not fullscreen. An earlier
patch overruled that so a fullscreen film would have a title bar, because a
fullscreen film had once looked deaf to the keyboard and that bar carried the
only pointer-pressable close button.

The fullscreen patch puts the fullscreen answer back. With `kodi --standalone -fs`, Kodi's log now reports
decorations inactive, the scene graph shows only the toplevel window with no
border subsurfaces, and the compositor reports the window covering the whole
output. A Kodi started without `-fs` still gets the bar, as upstream intends.

The reason for the old patch turned out to be unnecessary: pressing **ESC** on
the seat's own keyboard while a film played closed it, because the panel app's
window holds keyboard focus, and the panel app draws its own **X** over the
picture anyway. Closing Kodi itself is `systemctl --user stop kodi-gst`.

## Who decodes a film

While a film plays through this Kodi, `/proc` shows the panel app's video file
descriptor pointing at `/dev/videoN` and `kodi.bin` holding none. The decoder
name `v4l2slh264dec` is compiled into the panel app and not into `kodi.bin`.
Kodi's own log announces the hand-off:

    ExecuteAppLinux: "/usr/bin/kodi-gst-player" "/gamedata/media/..."

The compositor shows the panel app's controls window in front, its film window
carrying the decoded buffer, and Kodi's window behind both. Kodi's FFmpeg remains
linked for Kodi's own internals, image previews and fallback; it is not in the
path of a film this wiring plays, which is why the recipe is no longer named
after it.

## Why no Kodi Python plugin could start, and what enabling Python cost

At first Kodi was built with `-DENABLE_PYTHON=OFF`. The YouTube plugin and
Kodi's own bundled `service.xbmc.versioncheck` both started and immediately
failed to start, with no cause in Kodi's log. `readelf -d` on `kodi.bin` showed
no `libpython` dependency, so no Python add-on could start. The seat and build
had the runtime pieces already: Python was in the dependencies and the target
sysroot had its headers and library.

The switch is not just a flag. Kodi's cmake enters
`xbmc/interfaces/swig/CMakeLists.txt`, which generates the `xbmc`, `xbmcaddon`,
`xbmcgui`, `xbmcplugin` and `xbmcvfs` bindings by running swig and then a Groovy
script on a JVM, and requires Java and SWIG. The configure probe fails with
`Could NOT find Java (missing: Java_JAVA_EXECUTABLE Runtime)`. The same probe
also showed `find_package(Python3 COMPONENTS Development)` answering from the
native sysroot instead of the target's, so the Kodi Python path has to be named
from the target sysroot explicitly.

The collection has SWIG in `meta`; the Groovy, commons-lang3 and commons-text
archives are available from `mirrors.kodi.tv/build-deps/sources/` and pinned by
Kodi's cmake. There is no JVM recipe among the collection's recipes and none on
the build host. Placing the archives in the download directory is not enough:
Kodi's FetchContent pass does not populate the directories its classpath uses
during configure, and do_compile fails with
`Could not find or load main class groovy.ui.GroovyMain`. The recipe therefore
unpacks the three archives itself under `${WORKDIR}/kodi-codegen-deps` and names
those directories to cmake. It also names the Python header, library and soname
from `${RECIPE_SYSROOT}` so the shipped binary links the target's own Python.

The build host's `local.conf` supplies the JVM twice - as `JAVA_HOME` and as
`-DJava_JAVA_EXECUTABLE` - because `JAVA_HOME` alone does not reach the cmake
task. The layer cannot ship a JVM. This build has `INHERIT += "rm_work"`, so
after a round only `temp/` and task logs remain in the work directory; the recipe
unpacking is what makes the Groovy directories reproducible.

Enabling Python makes Python add-ons able to start. It does not by itself make a
plugin play a film; the network and the player hand-off are separate, covered
below.

## Kodi's own player, and why the panel app plays films

With the network unreachable, the YouTube plugin reported its own failure on
Kodi's JSON-RPC event stream:

    {"jsonrpc":"2.0","method":"Other.playback_failed","params":{"data":{"video_id":"..."},"sender":"plugin.video.youtube"}}

Once the network returned, Kodi's own player could be measured on a local
loopback file, with no name resolution involved. Kodi's FFmpeg opened it and
software-decoded it, with no `v4l2slh264dec` in the path. The picture ran at a
much lower rate than the film while the sound stayed in time: choppy, not out of
step. Kodi's own player cannot hold high-frame-rate full-HD playback on this
board. The panel app remains the route that measured smooth full-rate playback
on the VPU.

## YouTube: the plugin hand-off and the ytdlp add-on

Asked to play `plugin://plugin.video.youtube/play/?video_id=...`, Kodi resolves
the item itself and execs the panel app. The address the plugin returns is a
`manifest.googlevideo.com` HLS manifest signed for `inputstream.adaptive`'s iOS
reader, with the expected headers written into the address path. On the seat the
master playlist answered, but every variant answered `Bad Request` - even
when the request replayed the headers named in the address - so a plain
`souphttpsrc` cannot fetch it. GStreamer reported
`Could not fetch media playlist: Bad Request`.

The address still names its film in its `/Referer/` part: the watch page the
manifest was minted for. `kodi-gst-player` reads that video id when the address
carries one (a plain stream address still goes straight to `souphttpsrc`, see
`playFile()` in its `player.cpp`) and resolves the film with yt-dlp, so the
picture comes back through the VPU pipeline. The first working run resolved a
low default rung because the player's requested height was low and a Kodi
hand-off gives no menu to change it. After the fix, `formatForHeight()` prefers a
variant with a high frame rate, and `playFile()` raises the request to the
panel's own height unless `YTGST_HEIGHT` says otherwise. The film then played at
full size and smooth rate through the VPU. The add-on switches
`kodion.mpd.videos=false` and `kodion.video.quality.isa=false` keep Kodi's own
player from taking the film instead.

The lightweight add-on `plugin.video.ytdlp`, built by
`kodi-addons-youtube-ytdlp.bb`, follows the same hand-off. A search is
`yt-dlp --flat-playlist`; the add-on hands Kodi the plain watch page, Kodi passes
it to `kodi-gst-player`, and the panel app resolves the H.264 HLS rung with
yt-dlp. No sign-in, API key, cookie, InputStream.Adaptive or third-party add-on
repository is involved.

### The audio-only HLS leak and the queue ceiling

An early audio-only HLS play grew the panel app's memory until the board ran
short and the playback froze. The fault was in the sound branch, not the VPU
video path: `YTGST_NO_AUDIO=1` kept memory flat while `YTGST_DEBUG_FPS=1` kept
the video rate steady, and a fake audio sink still grew. Standalone GStreamer
bisected it to the audio HLS path. The queue had only a time limit, but
`hlsdemux`'s raw ADTS fragments do not give GStreamer time-sized queue samples it
can count, so the time-only ceiling was effectively unbounded; byte and buffer
ceilings had been zero. The demuxer ran ahead of playback and memory accumulated.

The fix in the panel app adds buffer and byte ceilings alongside the time limit.
After the fix, memory stayed flat through the point where playback had failed
before and beyond it, video held its frame rate, audio was paced, and player CPU
was much lower. The debug switches above remain useful for isolating the audio
and video branches.

## IPTV, CMAF and the playlist on the card

`kodi-addons-iptvsimple` builds Kodi's IPTV Simple client against this layer's
Kodi headers and installs the add-on payload under Kodi's add-on directories. It
depends on `libpugixml1`, which the add-on loads at run time. Upstream's
inputstream imports are patched out because this collection does not carry
them, letting the client use Kodi's built-in HLS handling. Kodi's add-on log
showed the PVR client loading its instance and channel groups; a live channel
opened through JSON-RPC made Kodi add the panel app for the live video rule, and
`ps` showed a separate `kodi-gst-player` process beside `kodi.bin`. The panel app
has the mode properties `isMovie`, `isYouTube` and `isIptv`: speed is greyed and
deaf for IPTV, CC stays available for YouTube, and for IPTV CC is greyed and
deaf only when there are no subtitle tracks.

The repository carries the mechanism, not a channel list. The seat's generated
playlist lives under `/gamedata/iptv` on its card, and the userdata file that
names it is written by `meta-watermelon-wine`'s rootfs post-process. A later seat
gets the same wiring without inheriting somebody else's channel addresses.

The seat's Swedish list has SVT 1's HLS master as its first entry, with a
high-frame-rate H.264 video rendition and a separate AAC sound rendition,
packaged as CMAF: an init segment followed by MP4 fragments. This GStreamer has
no fragmented-MP4 demuxer (`fmp4demux` and `mp4demux` are absent, the newer HLS and DASH
demuxers require a streams-aware context, and classic `dashdemux` hands
fragments over as `video/quicktime`, which `h264parse` refuses). `qtdemux` does
read the fragments. The fork therefore reads the media playlist itself: a
`CmafFeeder` fetches the playlist, the init segment once and the fragments in
order, and pushes them into an `appsrc` in TIME format. The fragment's own tfdt
is rebased to the first fragment before it is pushed, otherwise `qtdemux` treats
the live stream's absolute media time as the film length and the sink gets no
frame. The two chains are:

    video: appsrc ! qtdemux ! queue ! h264parse ! v4l2slh264dec ! waylandsink
    sound: appsrc ! qtdemux ! decodebin ! audioconvert ! audioresample
           ! capsfilter ! volume ! pulsesink

A `CmafStartGate` holds the first media segment of each rendition until both are
ready, because the smaller audio segments otherwise start ahead of the picture.
The two branches share the pipeline base time and showed no drift between their
clocks and the wall clock. The video sink's rate in that run was below the
stream's nominal rate, while the same player held the full rate on the YouTube
rung, so it was the rate delivered to the sink in that run, not the VPU's
ceiling. No negotiation or refusal errors appeared, the video device and
PulseAudio client were held by the panel app, and the compositor's screenshot
showed a real picture with the channel logo. Other SVT channels answer as
MPEG-TS and take the ordinary `hlsdemux`/`tsdemux` path.

A later round on the wrynose seat read a generated `Free-TV/IPTV` playlist
staged on the card at `/gamedata/media/iptv/free-tv.m3u8` (the card keeps the
file; nothing is committed). Several Swedish and French entries were opened one
at a time through Kodi's JSON-RPC. `Player.Open` answered `"OK"`; channels that
reached their playlist showed the HLS input and fetched segments, and
`Player.GetProperties` reported normal speed for the ones that decoded. One
French channel failed on DNS before decoding:
`Failed to resolve hostname livefr.cgtn.com: Name or service not known`. No
`/dev/videoN` was held for these HLS feeds by Kodi's own player; the VPU
hand-off is the rule for a film on disk. The playhead time against wall clock was
not captured in that round (the sampler's quoting missed it); the script
`/gamedata/installs/iptv-probe.py` on the card prints that pair.

A later image's `playercorefactory.xml` now prepends two rules: films on disk by
extension, and `internetstream="true"` for a live stream, both naming the panel
app. Kodi's log then carries `ExecuteAppLinux: "/usr/bin/kodi-gst-player"
"<address>"` when it hands a stream over. Not every row handed off; the ones that
did not were played by `kodi.bin` itself, so both players are reachable for a
stream and `ps` says which one has it. A hand-off that ends is logged
`ExecuteAppLinux: Failure` with the app's exit status, not as a clean line. A
local `.m3u8` behaves like a file, not a stream: the extension rule handed the
resolved segment to the app.

Two RPC facts cost a round a wrong turn: Kodi's server answers a request when
the client closes its write side, not on a newline; and
`Player.GetProperties` rejects the whole call when one property is not in this
build's enum (`percent` fails with an error about an unmatched array element),
so the sampler must ask only for `time`, `totaltime`, `speed` or `live`. When the panel app plays, Kodi reports zero `time` and `totaltime`
because it is no longer the player; measure the app's own progress instead.

## Samsung TV Plus and the versions patch

`kodi-addons-samsungtvplus` is one allarch package carrying
`slyguy.samsung.tv.plus`, `script.module.slyguy` and `slyguy.dependencies`. The
zips are copied into `/usr/lib/kodi/addons/<id>` in their existing shape; the
recipe owns its `PKGR` counter and clears the copied files' owner. The add-on versions patch removes the
`repository.slyguy` import declaration and the `check_repo()` import and call in
the common service loop, which would otherwise download that repository and
replace the files on the seat. `repository.slyguy` itself is not shipped; after
the old hand-copied directory was deleted on the seat, nothing in the add-on
files refers to it.

Browsing through `plugin://slyguy.samsung.tv.plus/` over JSON-RPC showed the top
level, its live-TV groups and the channels in a group. Playing a channel execs
the panel app with the station's proxied Google DAI `master.m3u8`, and the GUI
suspend/resume pair runs around it. The common service logs its start and proxy
on loopback; its `inputstream.adaptive` complaint is harmless because these
channels are plain HLS with no Widevine. Upstream carries an empty `<license/>`
and no licence file in any zip, so the recipe declares
`LicenseRef-SlyGuy-No-License`. The missing `inputstream.adaptive` add-on is not
required for these channels.

## The GUI sleep and the stream hand-back

Kodi moved to the GUI-sleep patch.
When `CApplicationPlayer::IsExternalPlaying()` is true, Kodi remembers the skin,
active window and focused control, switches rendering off, pauses background
jobs, unloads the skin and trims what the allocator can return. When the
external process has gone, it reloads the remembered skin, activates the window
and focus, resumes jobs and turns rendering back on. The seat's logs show the
pair:

    CApplication: suspending the GUI for an external player - skin skin.estuary
    Unloaded skin
    ExecuteAppLinux: Failure
    load skin from: /usr/share/kodi/addons/skin.estuary/
    CApplication: the external player is done - the GUI is awake again

The failure line reports the app's exit status when the panel app is closed
deliberately; Kodi treats the ended process as the signal to wake. While the
panel app owns the picture, Kodi is nearly idle.

A refused stream used to leave the panel app running with no picture and no end.
The fix makes the panel app close itself when the stream fails:

    kodi-gst-player: GStreamer error: Forbidden
    kodi-gst-player: the stream failed in a Kodi session - closing
    qml: kodi-gst-player: closing the player

The app now closes the session promptly instead of hanging. `Player.Stop` is not
the same path: on a direct `https://.../master.m3u8` it answers `OK` while the
panel app keeps running and Kodi stays asleep behind it, and on a `plugin://`
item Kodi takes down the whole application instead. That asymmetry is why the
app ends its own Kodi session.

With rendering off, jobs paused and the skin unloaded, Kodi sits nearly idle
while the panel app plays; the VPU does the H.264 decode and the panel app
carries the demux, fetch and network work. A plugin item's `Player.Open` can
block while the add-on resolves the station through `jmp2.uk` and Google DAI,
and the panel app is not started until that answer arrives. The seat has no
fan, so measurement rounds stop Kodi and wait for the board to cool before the
next round.

## One Kodi, and a film that plays to its end

The film harness clears any earlier `kodi.bin` first, then starts one Kodi and
opens the film through JSON-RPC. A second `/usr/lib/kodi/kodi.bin` started by
hand with no unit and no arguments leaves two fullscreen Kodi windows stacked on
the seat and makes a session look audio-only. Clearing it leaves one Kodi, and
the harness checks that Kodi is gone before starting.

The Big Buck Bunny film on the card (under `/gamedata/videos`) played through the
panel app while Kodi slept behind it: the panel window carried the picture and
controls, `kodi.bin` held no video device, and the app's log showed the
picture embedded in its own window. At the end the app logged
`the film ended, closing` and `qml: kodi-gst-player: closing the player`, and
Kodi logged `CApplication: the external player is done - the GUI is awake again`.
Kodi also exits cleanly on SIGTERM: it logs `Unloaded skin`, `unload sections`
and `Exiting the application...`, and the process is gone right away.

There is no film screenshot because the seat's Weston carries no screenshooter
module and `weston-screenshooter` writes nothing; the evidence is the journal,
Kodi's log, the process list and the `/proc` samples. The staged scripts for the
scripted half are `/gamedata/tmp/kodi-decode-proof.sh` (open a film through
JSON-RPC, then sample `/proc` and the compositor) and
`/gamedata/tmp/kodi-fs-start.sh` (start fullscreen, read the decoration state).

## Limits, stated as limits

- No film screenshot was possible on the seat: its Weston has no screenshooter
  module, so the evidence is the logs, process list and `/proc`.
- Kodi's own player cannot hold high-frame-rate full-HD playback on this board;
  it software-decodes and the picture drops frames while audio stays in time.
  The panel app is the VPU route. On the later image some streams still play in
  `kodi.bin` rather than being handed off; `ps` says which player has the item.
- Enabling Python needs SWIG, the Groovy archives from
  `mirrors.kodi.tv/build-deps/sources/` and a JVM supplied by the build host's
  `local.conf` (`JAVA_HOME` and `-DJava_JAVA_EXECUTABLE`). The layer ships no
  JVM. Enabling Python lets Python add-ons start; it does not guarantee a
  plugin's network path or playback.
- `Player.Stop` is not a reliable hand-back (see above); a failed stream is now
  ended by the panel app itself. Kodi's JSON-RPC answers only when the client
  closes its write side, and `Player.GetProperties` rejects the whole call for an
  unknown property.
- The channel lists stay on the seat's card (`/gamedata/iptv` and
  `/gamedata/media/iptv/free-tv.m3u8`); the repository carries only the
  mechanism, because the upstream Free-TV/IPTV list carries no LICENSE file.
- Samsung TV Plus add-ons carry no upstream licence file, so they are shipped
  under `LicenseRef-SlyGuy-No-License`; a seat needing a stated licence should
  not carry them. The local proxy and station resolution can make `Player.Open`
  block for a while, and the missing `inputstream.adaptive` complaint is
  harmless for these plain-HLS channels.
- The old GStreamer-codec Kodi and the old `ffmpeg-request` recipe are archived
  in the build host's scratch area; neither is built by this layer now.
