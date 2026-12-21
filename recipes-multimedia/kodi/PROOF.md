# kodi - numbers for this recipe

Everything below was asked of the seat (`stm32mp25`, 1920x1080 physical, 1282x754
logical, scale 1.5) or of the build host. Where a number is Kodi's own log line, the
line is quoted so a later round can grep for it. The measurements of the earlier
GStreamer-codec project are not repeated here; that tree and its notes live at
`~/scratch/archive-kodi-gstreamer-r088/kodi`.

## The seat runs this recipe, and under the name `kodi`

    ii kodi 21.3-r0.85 arm64 Kodi - media centre and IPTV player; its films are decoded by the VPU in the panel app
    dpkg -S /usr/lib/kodi/kodi.bin -> kodi: /usr/lib/kodi/kodi.bin
    kodi --version -> Kodi Media Center 21.3 (21.3.0) Git:31 Oct 2025-dirty

The recipe rode `f0.6` under the name `kodi-ffmpeg`. Renaming it to `kodi` and
keeping `f0.7` was refused by bitbake at packaging time:

    QA Issue: Package version for package kodi went backwards which would break package feeds
    (from 0:21.3-r0.84 to 0:21.3-f0.7) [version-going-backwards]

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

    vpu-player the process: /usr/bin/vpu-player video_fds=/dev/video5
    kodi.bin  the process: video_fds=[] vpu_fds=[]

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

## Why no Kodi plugin could start here, and what turning Python on cost

The YouTube plugin and Kodi's own bundled `service.xbmc.versioncheck` die at
startup on the seat with the same two-line shape, and neither line carries a
cause:

    CServiceAddonManager: starting plugin.video.youtube
    CServiceAddonManager: plugin.video.youtube failed to start
    CServiceAddonManager: starting service.xbmc.versioncheck
    CServiceAddonManager: service.xbmc.versioncheck failed to start

`service.xbmc.versioncheck` is Kodi's own, unpacked from this recipe's deb out of
the pinned tree into `/usr/share/kodi/addons`, so the fault is not this layer's
copy of the plugin. The shipped binary answers the rest: `readelf -d` on the
r0.86 deb's `kodi.bin` (23 MB) finds no `libpython` in its
`DT_NEEDED` entries. The r0.86 build carried `-DENABLE_PYTHON=OFF`, over the
default its own `CMakeLists.txt` carries (line 79, `option(ENABLE_PYTHON ...
ON)`), so no Python addon of any kind could start then. Eight `addon.xml` files in the
installed set name `xbmc.python`; seven import it, and the eighth is the marker
itself:

| addon.xml | what it is |
| --- | --- |
| `xbmc.python` | Kodi's Python API marker, shipped by this recipe |
| `service.xbmc.versioncheck` | Kodi's update check, shipped by this recipe |
| `metadata.generic.albums`, `metadata.generic.artists` | Kodi's own scrapers |
| `metadata.themoviedb.org.python`, `metadata.tvshows.themoviedb.org.python` | Kodi's own scrapers |
| `script.module.pil`, `script.module.pycryptodome` | Python modules Kodi ships |

The seat is not missing the runtime half: `/usr/lib/libpython3.12.so.1.0` is
there, `python3` is in DEPENDS and RDEPENDS, and `python3-dev` stages
`/usr/include/python3.12/Python.h`, `/usr/lib/libpython3.so` and the
`libpython3.12.so` symlink.

What the switch costs, measured with a `-c configure` probe carrying
`-DENABLE_PYTHON=ON`: Kodi's cmake enters
`xbmc/interfaces/swig/CMakeLists.txt`, which generates its `xbmc`, `xbmcaddon`,
`xbmcgui`, `xbmcplugin` and `xbmcvfs` bindings by running swig and then a Groovy
script on a JVM, and asks for that JVM itself:

    find_package(Java COMPONENTS Runtime REQUIRED)
    find_package(SWIG REQUIRED)
    ... COMMAND ${Java_JAVA_EXECUTABLE} ... groovy.ui.GroovyMain Generator.groovy ...

The probe dies there:

    CMake Error at .../FindPackageHandleStandardArgs.cmake
      Could NOT find Java (missing: Java_JAVA_EXECUTABLE Runtime)
    Call Stack ... xbmc/interfaces/swig/CMakeLists.txt:33 (find_package)

The same configure showed the switch's second half: its
`find_package(Python3 COMPONENTS Development)` answered out of the **native**
sysroot (`recipe-sysroot-native/usr/include/python3.12`, version 3.12.12), not
the target's, so `PYTHON_PATH` - the variable Kodi's
`cmake/modules/FindPython.cmake` documents - has to point at the target sysroot
too.

Availability, measured on this collection:

| what the codegen needs | state here |
| --- | --- |
| SWIG | `swig` 4.2.1 in `meta` |
| Groovy 4.0.26, commons-lang3 3.17.0, commons-text 1.13.0 | live on `mirrors.kodi.tv/build-deps/sources/` (HTTP 302), pinned by the records Kodi's cmake carries |
| a JVM | nothing: no `java`/`openjdk`/`groovy` recipe among the collection's 6417, and none on the build host |

The four moves were then taken, in r0.87, and one of them needed correcting.
Placing the three archives in Kodi's download directory the way the five build-dep
tarballs are placed is not enough for this part of Kodi's cmake: its FetchContent
pass populates during the configure step, measured leaves nothing at the three
directories the classpath is built out of (`${DEPENDS_PATH}/share/groovy/lib`,
`share/java/lang`, `share/java/text`), and do_compile stops at the first binding
it generates:

    FAILED: build/swig/AddonModuleXbmcaddon.i.cpp
    Error: Could not find or load main class groovy.ui.GroovyMain
    Caused by: java.lang.ClassNotFoundException: groovy.ui.GroovyMain

The same file names the way in, above its three `FetchContent_Declare` calls:
"Default URL/Versions/records to use unless `*_SOURCE_DIR` are set for the
relevant binary". So the recipe unpacks the three archives itself under
`${WORKDIR}/kodi-codegen-deps`, each keeping the directory its archive carries,
and names those three directories to cmake. Measured from the green round, the
classpath ninja used, and how often the generator ran:

    -cp .../kodi/21.3+git/kodi-codegen-deps/groovy-4.0.26/lib/*:...commons-lang3-3.17.0/*:...commons-text-1.13.0/*:...
    groovy.ui.GroovyMain: 7 times in log.do_compile - Xbmcaddon, Xbmcdrm, Xbmcgui,
    Xbmc, Xbmcplugin, Xbmcvfs, Xbmcwsgi

What the package carries, read out of the deb before the seat saw it
(`kodi_21.3-r0.87_arm64.deb`, 23 MB,
`Tasks Summary: Attempted 6324 tasks of which 5736 didn't need to be rerun and
all succeeded`, no QA warning line):

    kodi.bin                              24 MB   (r0.86: 23 MB)
    readelf -d | grep NEEDED              libpython3.12.so.1.0, among 46 entries

so the interpreter is inside the shipped binary, and it is the target's own 3.12
- the soname the seat already carries - because the header, the library and the
library release are each named from `${RECIPE_SYSROOT}` rather than left to
`find_package`, which measured takes the header out of the native sysroot and
the library out of the target one. Two build-host notes belong to this round:
this build has `INHERIT += "rm_work"`, so after the round the work directory holds
only `temp/` and the task logs there are the evidence; and `JAVA_HOME` alone
measured does not reach the cmake task, so the build's `local.conf` names the JVM
twice - as `JAVA_HOME` and as `-DJava_JAVA_EXECUTABLE` - which keeps the JVM the
one input this layer cannot ship.

What Python did not settle at that time is worth keeping beside it: nothing in
that round says a Python plugin can play a film on this panel.

## Playing inside Kodi, measured at last

Three measurements close the question that section leaves open.

**This rig was cut off when most of this section was written, and is not now.**
At 02:13 the seat resolved no public name: `https://www.youtube.com/generate_204`
and `https://www.google.com/generate_204` each ended in `Temporary failure in
name resolution` after 20 s, its whole routing table was `eth0` to the gateway
the router calls itself, inside the router's own `/24` (a LAN ping to the board
next door answered in
74.7 ms, a ping to Google's public DNS answered nothing), and the build host failed the same
way on `api.github.com`. At 14:07 the same probes answered: `www.youtube.com`
resolved in 0.0 s to one of YouTube's own addresses and `https://www.youtube.com/generate_204`
returned **204**, so the plugin's play path could be measured. The paragraphs
below keep the cut-off numbers because they explain the plugin's own
`Other.playback_failed` event; the section after them is what the same play does
now that there is a network.

Asked to play anyway, the plugin reports its own failure, seen on Kodi's JSON-RPC
event stream:

    {"jsonrpc":"2.0","method":"Other.playback_failed","params":{"data":{"video_id":"aqz-KE-bpKQ"},"sender":"plugin.video.youtube"}}

Python is no longer the wall; the network is.

**Kodi's own player, on the known 1080p60 control.** Kodi was handed
`http://127.0.0.1:8000/timer60-a44100.mp4` - a `python3 -m http.server` on its
own loopback, so no name resolution is involved - and opened it:

    ffmpeg[0x36dd12f0]: Input #0, mov,mp4,m4a,3gp,3g2,mj2, from 'http://127.0.0.1:8000/timer60-a44100.mp4'
    ffmpeg[0x36dd12f0]:   Stream #0:0[0x1](und): Video: h264 (Constrained Baseline) (avc1 / 0x31637661), yuv420p(progressive), 1920x...

software decode, no `v4l2slh264dec` in that path. Inside the play window
(`VideoPlayer::OpenFile` 02:13:44.199 to `Marking video item` 02:14:35.981,
51.78 s of wall), read out of the same log:

    frameduration   16.7k us, the only value logged  -> the film is 60 fps
    presents        1249 over 51.78 s                        -> 24.1 frames/s, 40% of a 60 fps film
    drawing hint    1247 of the 1249 took it, 0 waited out the 50 ms
    sound           51.3 s of film handed over in 51.3 s of wall -> audio keeps 1:1

So the picture runs at 24/s while the sound stays exactly in time: choppy, not
out of step. That is the old fear about Kodi's internal player, now measured -
it cannot hold 1080p60 on this board, and `kodi-gst-player` remains the only
route that measured 57-60 fps, on `v4l2slh264dec`.

## The YouTube plugin, played through the same player

With the network back, the plugin's own play path was followed end to end, and it
is the external-player rule that carries it. Asked to play
`plugin://plugin.video.youtube/play/?video_id=aqz-KE-bpKQ`, Kodi resolved the
item itself and exec'd the panel app with what the plugin returned:

    OpenFile: https://manifest.googlevideo.com/api/manifest/hls_variant/expire/<a unix time>/...
    Process: File   : https://manifest.googlevideo.com/api/manifest/hls_variant/...
    ExecuteAppLinux: "/usr/bin/kodi-gst-player" "https://manifest.googlevideo.com/api/manifest/hls_variant/..."

so the hand-off is real, and the film does leave Kodi for the panel app.

**That address is not a plain HTTP source.** It is signed for
`inputstream.adaptive`'s iOS reader, and the headers that signature expects are
written into the address itself: `/User-Agent/com.google.ios.youtube%2F20.20.7+(iPhone16,2%3 B+U%3 B+CPU+iOS+18_5_0+like+Mac+OS+X)/X-YouTube-Client-Version/20.20.7/X-YouTube-Client-Name/5/Origin/https:%2F%2Fm.youtube.com/.../Referer/https:%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Daqz-KE-bpKQ/...`.
Measured on the seat: the master playlist answers **200** (36 kB, 17
variants), every variant answers **400 Bad Request** - including to a request
that replays the full list read out of the address, `Accept`,
`Accept-Language`, `Accept-Charset`, `Accept-Encoding`, `User-Agent`,
`X-YouTube-Client-Version`, `X-YouTube-Client-Name`, `Origin`,
`X-Goog-Visitor-Id`, `Referer` and `Range: bytes=0-`. So a plain `souphttpsrc`
cannot fetch it, which is what `GStreamer error: Could not fetch media
playlist: Bad Request` said.

**The address still names its film, and that is enough.** Its `/Referer/` part
carries the watch page the manifest was minted for. `kodi-gst-player` now reads
that id (only when the address carries one; a plain stream address still goes
straight to `souphttpsrc`, see `playFile()` in its `player.cpp`), and resolves
the film the way the panel always has - with yt-dlp - so the picture comes back
through the measured VPU pipeline. On the seat:

    kodi-gst-player: the address names youtube film aqz-KE-bpKQ, resolving it   (14:07:06)
    kodi-gst-player: video sink: 59 frames in 2.0 s = 29.5 fps                  (14:07:34)

26 s from hand-off to the first frames - 14:07:06, the fork's own line, to
14:07:32, where the 2 s window that ends at 14:07:34 begins - and a warm
`yt-dlp -j` for the HLS pair alone measured 24 s on its own. yt-dlp's own answer for that selector is
`312+234 m3u8_native+m3u8_native 1080 60.0`, so the film offers 1080p60.

**What the panel did with it - the first run.** While that play ran, the player's `/proc/<pid>/fd`
held `/dev/video5` (one descriptor) and its parent was `kodi.bin`, so the whole film did leave Kodi,
hardware decode included. Its own log said

    resolved 231 m3u8_native 480p 30 fps

i.e. the film played at the panel's default rung: `m_requestedHeight = 480` in `player.h`, the height
a resolution menu would have changed and that no menu can be clicked in a Kodi hand-off. The sink held
**30.0 fps** (12 consecutive readings: 59-68 frames per 2.0-2.2 s) and the compositor's screenshot came out
1920x1080, 1.7 MB, mean RGB [177.7, 178.5, 128.5], 0.0% near-black, 31.4% near-white and 10 631
distinct colours in a 160x90 sample: a real picture, at the wrong rung. From the sofa that is exactly
"it runs smooth, but the resolution is low".

**The two changes, then the same film at the seat's own rung.** `formatForHeight()` now asks for a variant
at 50 fps or more before the plain HLS/DASH alternatives, and `playFile()` - the entry Kodi uses - raises the
request to the panel's own height, 1080p60, unless `YTGST_HEIGHT` says otherwise. The rebuilt player, installed
over the running one and used by the next play, logged

    the address names youtube film aqz-KE-bpKQ, resolving it   (15:38:49)
    resolved 312 m3u8_native 1080p 60 fps

and held **52.0-60.0 fps** after that: six consecutive 2 s windows of 116, 124, 134, 131, 135 and 114 frames,
58.0, 55.1, 59.6, 58.2, 60.0 and 57.0 fps. Still one `/dev/video5` descriptor, still `ppid=kodi.bin` (151.6k),
and fd 61 pointing at `/memfd:pulseaudio` - the sound server client that the audio pad writes into. The
compositor's screenshot over this run was 1920x1080, 2.6 MB, mean RGB [137.9, 146.3, 111.1], 0.0% near-black,
12.9% near-white, 12 230 distinct colours in a 160x90 sample and 35 175 strong horizontal edges across a
1320x600 crop: full size, detailed, and the rate the panel is built for. The play ended at 5:51 of the film
with `kodi-gst-player: closing the player` - the Kodi hand-back, since a Kodi session has no next segment.

The 480p run is kept above because it is the measured cause of the low resolution, not an assumption: the film
offers 1080p60 (`312`), and the player had been asked for 480.

The two addon switches that make it hand this address are
`kodion.mpd.videos=false` and `kodion.video.quality.isa=false` - with ISA on,
Kodi's own player would take the film instead, measured above at 24.1 fps.

## IPTV: SVT 1, 1080p50 CMAF through the panel app

The seat's Swedish list is `/gamedata/iptv/sweden-playable.m3u8`, and it stays
there: the Free-TV/IPTV list it was filtered from carries no LICENSE file, so
neither the list nor its addresses belong in this repository. Its first entry
is SVT 1's own HLS master. The master's video rung is
`cmaf-video-avc-1920x1080p50-6000` - 1920x1080, 50 fps, H.264, packaged as
CMAF: an `#EXT-X-MAP` init segment followed by `.mp4` fragments. The sound is
a separate AAC rendition, `cmaf-audio-aac-sv-2ch-130`; both playlists carry the
same media sequence, program date-time and 3.2 s `#EXTINF`, so the two
renditions begin on the same media time.

This GStreamer 1.22.12 has no fMP4 demuxer, measured on the seat:

- `fmp4demux` and `mp4demux` are not in the release's `isomp4` module at all;
- `hlsdemux2` and `dashdemux2` refuse a plain pipeline with
  `Element requires a streams-aware context`;
- the classic `dashdemux` hands the fragments on as `video/quicktime`, which
  `h264parse` refuses - `caps: video/quicktime ... were not compatible with:
  video/x-h264`, then `streaming stopped, reason not-negotiated (-4)`;
- `qtdemux` does read them: a glued init + 3 segments was 480 frames over
  9.6 s in ffprobe, 50 fps.

The fork therefore reads the media playlist itself. A `CmafFeeder` fetches the
playlist, the `#EXT-X-MAP` init once and then the fragments in playlist order,
and pushes them into an `appsrc` in TIME format. In time format qtdemux ignores
a fragment's tfdt - SVT 1's is the live stream's absolute media time, about 54
days - and stamps the samples with the running time pushed from `#EXTINF`. The
fragment's own tfdt is rebased to the first fragment before it is pushed;
without that the pipeline reported `length of the film: 54 days` and the
sink got no frame (0.0 fps, measured). The two chains:

    video: appsrc ! qtdemux ! queue ! h264parse ! v4l2slh264dec ! waylandsink
    sound: appsrc ! qtdemux ! decodebin ! audioconvert ! audioresample
           ! capsfilter 48k/S16LE/2ch ! volume ! pulsesink

The first media segment of each rendition is held until both are ready
(`CmafStartGate`): the audio segments are much smaller, and before the gate the
sound timeline sat 211 ms ahead of the picture's at the sink probes. With the
gate the two first segments are pushed 5 ms apart (sound,
picture ...646 ms). The sound branch's own latency still puts its first decoded
buffer at the probe 582 ms after the push, against the video's 56 ms; both
sinks sit in one pipeline and share its base time, and the two media clocks
below are the same.

Measured on 2026-12-06, player the process, over 9.5 min:

- `playlist cmaf-video-avc-1920x1080p50-6000.m3u8 is CMAF, 1080p chosen, fed
  to qtdemux`; `sound rendition cmaf-audio-aac-sv-2ch-130.m3u8 is fed the same
  way`.
- video timeline slope 1 (100 %), sound 1 (100 %),
  residual sd 10.6 ms and 2.4 ms: no drift between the two clocks and the wall
  clock.
- the video sink received 43.10 buffers/s over the run (2 s windows at
  41-50 fps) against the stream's 50 fps timeline; the sound delivered 46.87
  buffers/s, exactly the AAC frame rate (48 kHz / 1024). The two clocks still
  ran at 100 %, and the same panel app held 55-60 fps on the 1080p60
  YouTube rung above, so this is not the VPU's ceiling; it is the rate this run
  delivered to the sink, kept here as measured.
- no `giving up`, `refused` or `not-negotiated` line; `/dev/video5` held,
  `ppid=kodi.bin`, `/memfd:pulseaudio` held.
- the compositor's screenshot was 1920x1080, 1.2 MB, mean RGB
  [69.7, 81.5, 68.0], 0.6% near-black, 0.0% near-white, 9 583 colours in a
  160x90 sample, with the SVT 1 logo in the corner: a real picture.

SVT 2, SVT 24 and Kunskapskanalen answered on the same host at 1280x720 50 fps
MPEG-TS and take the ordinary `hlsdemux`/`tsdemux` path; the list's remaining
five entries run from 1080p30 down to 216p50. The list stays on the seat: the
repository carries the mechanism, not the addresses.

### The wrynose seat, reading a list instead of one address

The round above was run against SVT 1's own master URL. At the wrynose seat the
same player was asked to read a generated playlist instead: the `Free-TV/IPTV`
master `playlist.m3u8`, 590 kB and 2 190 channels, staged on the card at
`/gamedata/media/iptv/free-tv.m3u8` (the repository carries the mechanism, not
the addresses; the card keeps the file, nothing is committed here). Read out of
that file, the group `Sweden` answers 9 HLS entries and the group `France` 23.
Six of them were opened one at a time through Kodi's own JSON-RPC on 2026-12-13
00:5x-01:0x - Expressen TV, Västmanlands TV and Sundskanalen from `Sweden`,
CGTN Français, Air Connect TV and Handicap TV from `France` - with the round in
`/gamedata/installs/iptv-round2.sh` and Kodi's own log at
`/gamedata/media/iptv3.log`.

`Player.Open` answered `"OK"` for all six. `Player.GetProperties` with
`time,speed,live` answered `speed=1` for Sundskanalen, Air Connect TV and
Handicap TV - playing at normal speed - and `speed=0` only for CGTN Français,
whose failure is DNS before Kodi has anything to decode: `ffmpeg[...]: [tcp]
Failed to resolve hostname livefr.cgtn.com: Name or service not known`, then
`[hls] parse_playlist error Input/output error
[https://livefr.cgtn.com/1000f/prog_index.m3u8]`. For the feeds that reached
their playlist Kodi names the input and shows the segments it pulls: `Input #0,
hls, from 'https://tv.airconnectradio.com/live.m3u8'` with `stream_1197131.ts`
through `stream_1197135.ts` fetched across the sample window, and the same
`Creating InputStream` line it writes for a file. No process holds a
`/dev/videoN` for these: an HLS feed goes through Kodi's own FFmpeg codec, the
VPU hand-off measured at the top of this file being the rule for a film on the
disk.

What these six still owe is the playhead number: `speed=1` plus a moving segment
window is a stream that plays, but the sampler in that round printed no `time`
value (its quoting, not Kodi's), so the time-against-wall-clock pair is the
half to redo. `/gamedata/installs/iptv-probe.py` on the card is the script that
prints that pair; it ran against the same six URLs.

### The next image: the same list, opened by a fresh card, now can reach the panel app

The 2026-12-13 round above was measured before this image's
`playercorefactory.xml` started naming the panel app for `http(s)` streams, and
before a flash wiped the home that held the old rule. The rule now on the card
(1.4 kB, the post-process's own file) prepends two rules: films on the disk by
extension, and `internetstream="true"` for a live stream. Kodi's own log then
carries `ExecuteAppLinux: "/usr/bin/kodi-gst-player" "<address>"` when it hands
one over - in the 2026-12-14 round, three times: the YouTube add-on's manifest,
the SVT 1 master and the CGTN Français list. Not every row handed off; the ones
that did not were played by `kodi.bin` itself, at 34-70 % of a core through the
same window, so on this image both players are reachable for a stream and `ps`
says which one has it. A hand-off that ends is logged `ExecuteAppLinux:
Failure: 15` - the app's exit status 15 - and not as a clean line.

The round, one item at a time, `Player.Open` then three samples then
`Player.Stop`: the YouTube add-on's `plugin://plugin.video.youtube/play/?video_id=aqz-KE-bpKQ`
(no API key on that card at all - the plugin's own fallback resolved a real
`https://manifest.googlevideo.com/api/manifest/hls_variant/...` address and Kodi
handed it to the app), SVT 1 (an address from the seat's generated playlist),
Expressen TV, Sundskanalen, CGTN Français, Air Connect TV, Handicap TV, then the
film `/gamedata/media/motion60.mp4`. `Player.Open` answered `"OK"` for every one,
and `Player.Stop` `"OK"` after it. The panel app's own numbers while Sundskanalen
played: 51 % of a core, RSS 290 MB; while the film played: RSS 200 MB,
and its `/proc/<pid>/fd` held `/dev/video0` with argv
`/usr/bin/kodi-gst-player /gamedata/media/motion60.mp4`.

Two facts about the RPC that cost this round a wrong turn. Kodi's server on this
build answers a request when the client closes its write side, not on a newline:
a client that sends one JSON object plus `\n`, `\r\n` or two newlines and keeps
the socket open times out on every port it tries, while `printf '<json>'; sleep 1 | nc 127.0.0.1 9090`
answers. And `Player.GetProperties` rejects the whole call when one property is
not in this build's enum: `percent` answers
`-32602 ... array element at index 3 does not match`, so the sampler must ask
for `time,totaltime` or `speed,live` and nothing else.

That also settles the playhead paragraph above from the other side: when the
panel app plays, Kodi's own player reports `time` 0 and `totaltime` 0 for the
whole item, because Kodi has handed the decode off and is not the player any
more. The pair to measure for these rows is the app's progress, not Kodi's, and
the app is a separate process with its own log and its own `/dev/videoN`.

A local `.m3u8` behaves like a file, not like a stream: opening
`/gamedata/media/hls/test.m3u8` made the rule hand `/gamedata/media/hls/seg000.ts`
to the app - the resolved segment, not the playlist - which is the extension
match doing what it says.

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
## The IPTV round, at the level of the package and the process

`kodi-addons-iptvsimple` builds against the Kodi headers from this layer and
installs the add-on payload under Kodi's own add-on directories. The package
also depends on `libpugixml1`, which the add-on loads at run time.

The seat carried the add-on, and Kodi's own add-on log showed the PVR client
loaded its instance and channel groups. A live channel opened through Kodi's
JSON-RPC then made `CPlayerSelectionRule::GetPlayers` add `KodiGstPlayer` for
the `live video streams` rule, and the same Kodi log carried:

    ExternalPlayer Filename: /usr/bin/kodi-gst-player
    Process: Player : /usr/bin/kodi-gst-player

`ps` on the seat showed a separate `kodi-gst-player` process beside
`kodi.bin` while the live channel played, so the live channel did not fall
back to Kodi's own FFmpeg player.

`kodi-gst-player` moved to `r0.10` for the panel's mode answer. The built
package on the build host was:

    kodi-gst-player_1.0-r0.10_arm64.deb

The installed QML has three mode properties, `isMovie`, `isYouTube`, and
`isIptv`. The speed control is greyed and deaf for `isIptv`. The CC control
stays available for `isYouTube`, and for `isIptv` it becomes grey and deaf
only when the player has no subtitle tracks to offer.

## Kodi sleeps while the panel app owns the picture

`kodi` moved to `r0.88` for the GUI-sleep patch:

    0041-kodi-puts-its-gui-away-while-the-external-player-owns-the-picture.patch

The patch looks for `CApplicationPlayer::IsExternalPlaying()` in the application's slow
loop. When that answer is true, Kodi remembers the skin and the active window and focused
control, switches rendering off, pauses its background jobs, unloads the skin, and trims
what the allocator can return. When the external process has gone, the slow loop loads the
remembered skin, activates the remembered window and focused control, unpauses the jobs,
and switches rendering back on.

The seat's round measured the three states with `/proc`, with Kodi PID `4522` and
`kodi-gst-player` PID `4600`:

| state | Kodi CPU over 10 s | Kodi RSS |
| --- | ---: | ---: |
| idle before the hand-off | 1.9 % | 174952 kB |
| the panel app owns the picture | 0.6 % | 160088 kB |
| the panel app has ended | 0.7 % | 184056 kB |

The hand-off and the wake-up are logged by Kodi itself:

    ExternalPlayer Filename: /usr/bin/kodi-gst-player
    ExecuteAppLinux: "/usr/bin/kodi-gst-player" "<the generated playlist's live address>"
    CApplication: suspending the GUI for an external player - skin skin.estuary, window 10000, control 0
    Unloaded skin
    ...
    ExecuteAppLinux: Failure: 15
    load skin from: /usr/share/kodi/addons/skin.estuary/ (version: 4.0.0)
    Activating window ID: 10000
    CApplication: the external player is done - the GUI is awake again

The address in that log belongs to the seat's generated playlist and is not part of the
repository. `Failure: 15` is the expected status of the panel-app process when this test
closes it deliberately; Kodi treats the ended process as the signal to wake up.

## Samsung TV Plus - the package, and the seat's numbers

    dpkg -s kodi-addons-samsungtvplus
    Package: kodi-addons-samsungtvplus
    Status: install ok installed
    Version: 1.0-r0.1

The deb is 1659896 bytes and holds 1189 files, all root-owned; 14.1 MB of add-on
files land under `/usr/lib/kodi/addons` (`slyguy.samsung.tv.plus`,
`script.module.slyguy`, `slyguy.dependencies`). The `repository.slyguy` directory
that an earlier round had copied in by hand is deleted on the seat, and after it
the installed files carry no trace of it:

    grep -rl repository.slyguy /usr/lib/kodi/addons/slyguy.samsung.tv.plus \
                   /usr/lib/kodi/addons/script.module.slyguy   -> no output
    grep -c check_repo /usr/lib/kodi/addons/script.module.slyguy/service.py -> 0

Browsing, through `plugin://slyguy.samsung.tv.plus/` over the JSON-RPC on 9090:
the top level answers 5 entries; `?_=live_tv&code=us` answers 21 groups; the
`News & Opinion` group answers 23 channels.

Playing `USBA370000104` execs the panel app, `kodi-gst-player` with the station's
proxied Google DAI `master.m3u8`, and the suspend/resume pair of patch 0041 runs
around it:

    CApplication: suspending the GUI for an external player - skin skin.estuary, window 10000, control 0
    CApplication: the external player is done - the GUI is awake again

The common code's own lines are worth knowing when a channel is read, in
particular that the proxy is the thing at `127.0.0.1:8095`, and that the
`inputstream.adaptive` complaint is harmless for the channels this seat plays
- they are plain HLS, no Widevine:

    script.module.slyguy - Shared Service: Started
    script.module.slyguy - Proxy Started: http://127.0.0.1:8095/
    script.module.slyguy - Widevine Level (fallback): 3
    EXCEPTION: Unknown addon id 'inputstream.adaptive'.

## The hand-back that a refused stream was missing, r0.11

One news channel (`USBB2200014DK`) has a `master.m3u8` its CDN answers with a 403
page, so it is the cheapest way to reach the seat's worst failure: the picture
belongs to the panel app, the stream is not coming back, and nothing ends.

The same refused address, one build either side of the fix, with `timeout 45`
around the app so the old build's own run is what times out:

    old, r0.10: rc=124, still running when the timeout killed it after 45s
    new, r0.11: rc=0, closed itself after 2.8s

The new build's journal lines are the ones to grep for in a later round:

    kodi-gst-player: GStreamer error: Forbidden
    kodi-gst-player: the stream failed in a Kodi session - closing
    qml: kodi-gst-player: closing the player

`Player.Stop` is not the same path, and is measured separately: on a direct
`https://.../master.m3u8` handed to the panel app it answers `OK` while the panel
app keeps running and Kodi stays asleep behind it, and on a `plugin://` item
Kodi takes down the whole application instead. That asymmetry is why the app
ends its own Kodi session when the session is over.

## What this stack costs the seat, in CPU and RAM

All of it was read from `/proc` on the seat, with nothing installed for the
purpose: fields 14 and 15 of `stat` are centiseconds of CPU, so 100 clocks is
one core spent over a one-second window, and the seat has two cores. `ps`
percent-CPU is an average since the process started and says nothing about a
phase, so it is not quoted. Kodi ran as user `weston` under its own systemd
user unit, stopped between phases.

    a resting Kodi, nothing on screen   673 clocks over 90s  = 7.5% of one core
        main thread 465, LanguageInvoker 155, PeripEventScan 14, AESink 6
    the same while the panel app owns the picture
                                          84 clocks over 72s  = 1.2% of one core
        PeripEventScan 32, LanguageInvoker 23, main thread 20
    the panel app during a live HLS channel
                                         117 clocks over 6s  = 19.5% of one core
        multiqueue0:src 28, vqueue:src 26, QNetworkAccessM 25, main 15, threaded-ml 8
    Kodi at startup                    351 clocks over 3.3s = 106% of one core
        the JSON-RPC on 9090 answers 3.0s in; nothing is running before it
    the wake path, after the panel app is told to leave
                                          161 clocks over 18s, main thread 81
        and the GUI is awake again 1.0s after the signal

The second row is patch 0041's answer being measured: with rendering off, jobs
paused and the skin unloaded, a Kodi that has handed its picture away is
nearly free, and the cost of a playing channel sits in the panel app - whose
decode is the VPU's (`v4l2slh264dec`) and whose CPU is the demux, the segment
fetch and the network threads, not the H.264.

RSS, same sessions: 153 MB when the menu is up and about 216 MB ninety seconds
into a session that has read a listing; 211 MB after 25 minutes of sitting idle,
247 MB after two hours in the earlier round - a slow creep that stays in that
band. The panel app holds 145 MB at rest and 169 MB into a live channel.

What still costs, and is not the GUI:

    Player.Open on a plugin://slyguy.samsung.tv.plus item blocks 30-70s
        while the add-on resolves the station through jmp2.uk and Google DAI;
        the panel app is not started until that answer arrives.
    a listing is a burst, not a load: the add-on's top level read cost 43 clocks
        over 0.25s - 170% of one core for a quarter of a second - and its 21
        groups and the 23 channels of one group cost the same again each.
    `Player.Stop` is not a hand-back: on a direct https://.../master.m3u8 it
        answers OK while the panel app keeps running and Kodi stays asleep
        behind it, and on a plugin item Kodi takes down the whole application.
        The refused-stream path is now ended by the app itself (r0.11 above),
        and a panel app sent the signal Kodi's own teardown sends leaves the
        GUI awake 1.0s later.

Thermal, because the seat has no fan: its two zones sit at 48.3-49.9 °C with
nothing running, and a Kodi session lifts them to 52-59 °C. A round of
measurement therefore stops Kodi, and waits for both zones to fall back below
51 °C before starting the next, up to 15 minutes of cooling.

One later resting session sampled in six 30 s windows agreed once its first
window was past: window 1 was a startup burst of 1502 clocks (50.1% of one core,
`LanguageInvoker` 1234), and windows 2-5 held 212-214 clocks each (7.1% of one
core) with `kodi.bin` 152-156 and `LanguageInvoker` 47-56; Kodi RSS 202592 kB,
zones 48.36/49.19 -> 49.14/50.07 °C.

## The 1080p film, played to its end by one clean Kodi

The film is `/gamedata/videos/big_buck_bunny_1080p_h264.mov`, 725106140 bytes
(`sha256 dc2146a2b1172def56730143ad80cd1825b7fad15f1fc9c23a4e7d01a741ac11`).
In the 16:08-16:18 run the harness cleared any earlier `kodi.bin` first, then
started one Kodi and opened the film over JSON-RPC (Kodi pid 13215, panel app
pid 13247):

    kodi gone: True
    kodi ready in 3.0s
    Player.Open -> OK in 0.1s
    CApplication: suspending the GUI for an external player - skin skin.estuary, window 10000, control 9000
    ExecuteAppLinux: "/usr/bin/kodi-gst-player" "/gamedata/videos/big_buck_bunny_1080p_h264.mov"

The panel app's journal for that run:

    Dec 19 16:08:43 ... kodi-gst-player: character type was ANSI_X3.4-1968, using en_US.UTF-8
    Dec 19 16:08:43 ... kodi-gst-player: using OpenGL renderer (the build's choice)
    Dec 19 16:08:44 ... qml: panel built: 720 140 root 720 140 chrome 720 140 items 16
    Dec 19 16:08:44 ... qml: kodi-gst-player panel: window 0 0 1920 1080 scale 1.5 film 1920 1080 strip 420 846 root 720 140 1.5 chrome 720 140 1 visible true
    Dec 19 16:08:45 ... kodi-gst-player: picture embedded in the application's own window
    Dec 19 16:08:46 ... kodi-gst-player: length of the film: 596461 ms
    Dec 19 16:18:42 ... kodi-gst-player: the film ended, closing
    Dec 19 16:18:42 ... qml: kodi-gst-player: closing the player
    2026-12-19 16:18:43.616 T:13215 info <general>: CApplication: the external player is done - the GUI is awake again

The film is 9 min 56.461 s long and the panel app closed itself at its end;
its closing lines are at 16:18:42 and Kodi's wake line is at 16:18:43.616.

## What the film cost the seat

A 10 s `/proc` sample during the film:

    kodi-gst-player  167 clocks = 16.7% of one core, 151420 kB RSS
    kodi.bin          10 clocks =  1.0% of one core, 186280 kB RSS
    thermal zones    57787 / 59009 m°C = 57.787 / 59.009 °C

That is the hottest state measured on the seat: Kodi is asleep behind the panel
app at 1.0% of one core, and the panel app's 16.7% is the demux and stream path
around the VPU decode. After the film stopped, the cooling loop read:

    55.638 / 56.371 °C
    53.830 / 54.710 °C
    52.951 / 53.733 °C
    52.218 / 53.049 °C
    51.730 / 52.690 °C
    51.339 / 52.218 °C
    51.095 / 51.876 °C
    50.820 / 51.632 °C

## No film screenshot, and why

The seat's weston carries only `desktop-shell`, `fullscreen-shell`,
`kiosk-shell`, `libexec_weston`, `screen-share` and `systemd-notify` modules;
there is no screenshooter module, and `weston-screenshooter` writes nothing.
The only PNGs under `/home/weston` are dated 15 Dec. The film run therefore has
no new picture file: its evidence is the journal, Kodi's log, the two pids and
the `/proc` CPU/RSS sample in the section above.

## Two Kodi processes: the stale one, and the clean exit

Before the film run a second `/usr/lib/kodi/kodi.bin` (pid 9051) had been alive
since about 12:53, started with no systemd unit and no arguments:

    PID  ELAPSED  %CPU  RSS    COMMAND
    9051 02:47:21  9.8  254640 /usr/lib/kodi/kodi.bin
    state=S wchan=__futex_wait threads=26

It was a full Kodi with its own fullscreen window; beside the harness's Kodi it
put two Kodi GUIs over the seat, which is what made a session look audio-only.
Killing it left one Kodi. The film harness now clears any process whose cmdline
contains `kodi.bin` before starting its own and checks `kodi gone: True`.

Kodi also leaves cleanly on SIGTERM; the 16:26 check logged:

    2026-12-19 16:26:51.221 T:13215 info <general>: Unloaded skin
    2026-12-19 16:26:51.287 T:13215 info <general>: unload sections
    2026-12-19 16:26:51.432 T:13215 info <general>: Exiting the application...

and the process was gone right away (`kodi gone after 0s: yes`).

## The lightweight YouTube add-on, the ~100 s freeze, and the audio-queue ceiling

### The add-on's path

The round used both new packages on the seat:

    kodi-gst-player             1.0-r0.12 arm64
    kodi-addons-youtube-ytdlp   1.0-r0.0 all

The JSON-RPC round asked `plugin://plugin.video.ytdlp/?action=play&v=JYTz91pJGbo`.
The RPC began answering 3.0s in and `Player.Open` answered `OK`;
`Player.GetActivePlayers` returned `playerid 0`, `playertype external`, `type video`.
Kodi logged the add-on's hand-off and the external-player rule's hand-off:

    [plugin.video.ytdlp] handing watch page of JYTz91pJGbo to Kodi
    ExecuteAppLinux: "/usr/bin/kodi-gst-player" "https://www.youtube.com/watch?v=JYTz91pJGbo"

The panel app logged:

    resolved 270 m3u8_native 1080p 24 fps

so the add-on did not resolve the film's playback format; it named the watch page,
Kodi passed it to `kodi-gst-player`, and the panel app resolved the 1080p H.264
HLS rung. No sign-in, API key, cookie, InputStream.Adaptive or third-party add-on
repository was involved in that play.

### What went wrong about 100 s into playback

The first round had passed through Kodi, started the panel app, played correctly,
and begun failing about 100 seconds after the first buffers arrived. Its zones were
only 57.6 °C, and the guard was below that, so the failure was not heat.

The pre-fix player's own memory was the first answer. In the second pre-fix round,
the panel app's RSS was 116.3 MB at t=40, reached 163 MB when playback started,
and 458 MB at t=70: +342 MB in 30 seconds, about 11.4 MB/s. Its CPU during that
phase was 96.3% of one core, while the same video with `YTGST_NO_AUDIO=1` used
only the video decoder and its RSS stopped at 154 MB. The board's telemetry
aborted a later pre-fix round at t=100 on `memavail=338544` with zones 53.0/53.8 °C.
A little over 100 seconds at that rate is roughly 1.1-1.2 GB added to a board with
about 1.4 GB available - the freeze path.

The failure was narrowed further before it was fixed:

- `jytz8` localized the growth to the panel app's anonymous RSS, about 12 MB/s.
  The mapped file bytes stayed at roughly 80 MB, `[heap]` stayed 12.6 MB, and
  descriptors stayed constant: this was not a file, thread or dmabuf descriptor leak.
- `YTGST_NO_AUDIO=1` was flat, while `YTGST_DEBUG_FPS=1` kept the video at 24 fps.
  The fault was in the sound branch, not the VPU video branch.
- `YTGST_AUDIO_SINK='fakesink name=asink sync=true async=true'` also grew, to the
  telemetry's 450 MB guard. The sound server was not the source.
- Standalone GStreamer bisected the source to the audio HLS path. With the player's
  queue limits (`max-size-buffers=0 max-size-bytes=0 max-size-time=5s`) and the
  decoder behind it, RSS rose from 252 kB to 173.7 MB in 9s; network received about
  12.4 MB in that same window, an audio stream far faster than real time.
  Queue levels during a leak kept reporting a zero start time, and replacing the
  time-only queue with a byte or buffer limit both stopped the growth and paced
  `hlsdemux` normally: RSS samples were 63.2, 66.8, 67.4, 67.4 MB... with only
  2.25 MB received in 10s, most of that the playlist itself.

The fault, in one sentence, is that the audio-only HLS queue had no practical
ceiling: `hlsdemux`'s raw ADTS fragments do not give GStreamer's time-sized queue
timestamps it can count, and the byte and buffer ceilings were explicitly zero.
The demuxer therefore ran ahead of playback, and the memory handed behind it
accumulated until the board's memory was gone. The fix is `r0.12`:

    max-size-buffers = 512
    max-size-bytes   = 262144      // 256 KiB, about 15 s of this audio
    max-size-time    = 5 s

### The fix, over the original 100 s point and five minutes

The 300 second guarded `jytz9` round started Kodi, opened `plugin.video.ytdlp`,
and let the panel app play `JYTz91pJGbo`. The first video buffer was at wall
epoch `1797884323`, at telemetry `t=47`; the final sink reports were:

    sound sink 13680 buffers, last pts 0:05:17.625
    video sink 7680 buffers, last pts 0:05:20.320

That is 7680 video buffers over 320.3s - 24.0 fps - and 13680 AAC buffers over
317.6s, the expected AAC frame rate. The round ended normally with
`ROUND_COMPLETE t=301` and telemetry exit 0; no guard aborted.

At the original trouble point, playback +100s (`t=126`), the player was 176.2 MB
with `MemAvailable` 945.3 MB and the zones 55.1 °C. The round then continued for
200 more seconds:

    player RSS: 158.0 MB at first buffer, 176.1 MB after 2 min, maximum 179.3 MB
    system RSS maximum: 635.6 MB
    minimum MemAvailable: 820.1 MB
    player CPU during steady playback: 17.5% of one core (13.2-24.6%)
    kodi.bin CPU during steady playback: 1.1% of one core (0.0-3.1%)
    steady network receive: 94 kB/s
    maximum zone during the round: 57.3 °C

After the round killed the process group, the zones were 55.0/55.7 °C and the
board was still reachable. The important difference is not the temperature: it
is that the 100-second playback point was passed with 945 MB available, memory
flat in the 176-179 MB band, video at 24.0 fps, sound paced, and CPU reduced from
the pre-fix 96% phase to 17.5%.

