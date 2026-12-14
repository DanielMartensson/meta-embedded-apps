# meta-embedded-apps

Yocto `wrynose` layer (openembedded-core describes this tree as `yocto-6.0.4`, which is
the Yocto OpenSTLinux 6.18 builds from; the `scarthgap` branch beside it is the older
BSP's copy): the applications that run on the seat. One screen long
on purpose -- everything that was measured, tried or patched lives in the detail
file next to the recipe that owns it. The games and the engines they run on live
in `meta-good-old-games`, and everything that is OS-level lives in
`layers/meta-watermelon-wine`.

Every upstream source below is pinned to a commit or a tarball, and the pin's exact
hash lives in the recipe's `SRC_URI` - and in the recipe's `PROOF.md` where that file
exists - rather than in this table: hashes do not belong on the screen this file is
meant to be read from.

## What is in this branch

| Application | Recipe | Upstream pin | Installed on the seat | What it does |
| --- | --- | --- | --- | --- |
| Litecord | `recipes-connectivity/litecord/litecord_git.bb` | [Ak4ai/Litecord](https://github.com/Ak4ai/Litecord), pinned to the `v1.4.0` tag | installed | Discord client in a Slint window of its own: the 952 crates its lock resolves to are fetched in `do_configure` and `do_compile` runs offline |
| NanoBrowser | `recipes-connectivity/nanobrowser/nanobrowser_git.bb` | [DanielMartensson/NanoBrowser](https://github.com/DanielMartensson/NanoBrowser), pinned to a commit | installed | minimal QML browser on QtWebEngine; `--page`, `NANOBROWSER_TIMING`, build default renderer OpenGL (measured 1.3 s to first frame against Vulkan's 3.1 s) |
| AbiWord | `recipes-gnome/abiword/abiword_3.0.8.bb` | [GNOME's AbiWord](https://gitlab.gnome.org/World/AbiWord), pinned to the `release-3.0.8` tag | installed | GTK+3 word processor: a document read and written through libgsf and wv, `--to=` conversion, `--geometry`, printing; its window, its page and the ink of the document's own text lines are measured on the panel |
| YtGst | `recipes-multimedia/ytgst/ytgst_git.bb` | [DanielMartensson/YtGst](https://github.com/DanielMartensson/YtGst), pinned to a commit | installed | YouTube client on GStreamer + yt-dlp with V4L2 hardware decode; picture in a Wayland subsurface of its own window, `YTGST_*` switches |
| Kodi | `recipes-multimedia/kodi/kodi_git.bb` | [xbmc/xbmc](https://github.com/xbmc/xbmc), pinned to the commit its own `21.3-Omega` tag carries on the `Omega` branch | installed: `kodi` | media centre and IPTV player: an `#EXTM3U` channel list walked item by item, HLS masters demuxed through the seat's ffmpeg and drawn in a Wayland window of its own over GLES 2 and the seat's EGL; `services.webserver` is off by default, so its JSON-RPC is driven over Kodi's own TCP port; a film already on the disk is not decoded here at all - Kodi execs the panel app beside it, and that app hardware-decodes it; embedded Python has been on since r0.87, measured as `libpython3.12.so.1.0` inside the 46 `DT_NEEDED` entries of the packaged `kodi.bin`, where r0.86 carried none |
| kodi-gst-player | `recipes-multimedia/kodi/kodi-gst-player.bb` | none of its own: this layer's fork of YtGst, kept in the Kodi recipe's `files/kodi-gst-player` tree | installed: `kodi-gst-player` | the player Kodi calls for a film and for an http(s) channel: it opens the file or stream on `/dev/video0` with `v4l2slh264dec`, reads an HLS CMAF master's init and fragments itself (SVT 1, 1080p50) or leaves MPEG-TS to `hlsdemux`/`tsdemux`, draws the YtGst control panel over the picture and hands ESC back to Kodi when it closes |
| Kodi's YouTube plugin | `recipes-multimedia/kodi/kodi-addons-youtube.bb` | [anxdpanic/plugin.video.youtube](https://github.com/anxdpanic/plugin.video.youtube) plus the repo's own `script.module.*` zips from `mirrors.kodi.tv` | installed, playing | the search front end whose film then leaves Kodi for the panel app; one patch drops the plugin's import of a binary addon this board has no build of. It plays now: with Kodi's embedded Python on, the seat's log shows `initializing python engine`, `-->Python Interpreter Initialized<--` and the plugin's own `service_runner` lines, and a play resolves a real address - `OpenFile: https://manifest.googlevideo.com/api/manifest/hls_variant/...`, then `ExecuteAppLinux: "/usr/bin/kodi-gst-player" "https://manifest.googlevideo.com/..."`. That address is signed for `inputstream.adaptive`'s iOS reader and answers 400 to any plain client, even one replaying every header its own path names; what it carries is the watch page in its `/Referer/` part, and the panel app reads the id from there and resolves the film with yt-dlp instead - measured `the address names youtube film aqz-KE-bpKQ, resolving it`, then `resolved 312 m3u8_native 1080p 60 fps` with the sink holding 55-60 fps while `/proc/<pid>/fd` held `/dev/video0` and the sound server client beside it. Browsing and search need a personal API key in the add-on's `api_keys.json` (kept on the seat, never in this repo); without one, search answers `YouTube: key.requirement`. A Kodi hand-off has no resolution menu to click, so the panel app now asks for the seat's own 1080p60 rung there instead of its 480p menu default - which is what `resolved 231 m3u8_native 480p 30 fps` measured before. `PROOF.md` carries the API-key measurement, both runs and these counts |

### IPTV on the seat

The V4L2 indices are per boot, and this branch's boot gives two: `/dev/video0`
and `/dev/video1` (measured on the seat, `ls -l /dev/video*` on 14 Dec 2026), where
the scarthgap-era rows of this file wrote `/dev/video5`. The decoder path is the
same `v4l2slh264dec` on the same Vivante H264 block, so only the name of the
subsurface device changes between the branches, and every row below was re-measured
against `/dev/video0` on wrynose: Kodi's hand-off of a local film and of the SVT 1
HLS master both hold that device, at 24.5 % of a core for the film and 31.9 % for
the live channel, against 77 % for Kodi's own FFmpeg decode.

The hand-off rule itself is not in this layer: a Kodi player map has to sit in the
weston session user's own home, `/home/weston/.kodi/userdata/playercorefactory.xml`,
uid/gid 1000, 1383 B, and that file is written by the OS layer's
`recipes-st/images/st-image-weston.bbappend` as a rootfs post-process, because a
package cannot own a directory under `/home` of a user it does not create.

The channel lists stay off this repository: they come from Free-TV/IPTV,
which carries no LICENSE file, so they live on the seat under
`/gamedata/iptv/`, and `playercorefactory.xml` sends every http(s) item to
`kodi-gst-player`. The Swedish list's first entry is SVT 1's HLS master: the
fork picks the 1080p50 CMAF rung and reads its init and fragments itself,
because this GStreamer has no fMP4 demuxer; measured 1920x1080 on the 50 fps
timeline on `/dev/video0`, both media clocks at 100.000 % over 9.5 min and no
stall. SVT 2,
SVT 24 and Kunskapskanalen are 720p50 MPEG-TS on the same host and take the
ordinary `hlsdemux`/`tsdemux` path. `PROOF.md` has the runs.

### Bundled dependencies

Additional recipes shipped in this layer because one of the applications above
needs them.

| Recipe | Needed by | Why |
| --- | --- | --- |
| `recipes-multimedia/gstreamer/gstreamer1.0-plugins-good_%.bbappend` | YtGst | adds the Qt6 QML video sink (`qml6glsink`) |
| `recipes-support/yt-dlp/yt-dlp_2026.12.06.bb` | YtGst | runtime downloader |
| `recipes-qt/qt6/qtwebengine_git.bbappend` | NanoBrowser | keeps QtWebEngine buildable on aarch64 |
| `recipes-multimedia/kodi/kodi-texturepacker_git.bb` | Kodi | Kodi's own skin-texture packer, out of the same pinned tree and built for the build host: a cross-built Kodi runs its own skin textures through it during its build and cannot run a seat-architecture copy there |
| `recipes-multimedia/kodi/kodi-jsonschemabuilder_git.bb` | Kodi | Kodi's own JSON-RPC expander, same reason: it writes Kodi's service descriptions into a header during its build |

Nothing else is vendored here. The exceptions to "upstream somewhere
else" are this layer's own code: the panel app's fork of YtGst, kept in
`recipes-multimedia/kodi/files/kodi-gst-player/` so the recipe that calls it
carries the tree it builds, and the fork's `LICENSE` beside that tree, the MIT
note its `LIC_FILES_CHKSUM` checksums, and
`recipes-gnome/abiword/files/inline-plugin-lists.py`, the helper that pastes the
generated plugin lists into AbiWord's `configure.ac` because autoconf no longer
expands the `m4_include` AbiWord writes inside `AC_CONFIG_FILES`. The 22 patch
files the layer carries are the only changes it makes to upstream trees: the 20
under `recipes-multimedia/kodi/files/`, of which Kodi's recipe applies 18, one
belongs to the YouTube plugin and `0022` is carried unapplied, and the two beside
AbiWord's recipe. Kodi
brings no new seat-side recipe of its own either: the three host build tools it
runs during its build are this layer's two recipes above beside the collection's
own `flatbuffers` under its `-native` spelling, and none of the three is installed
on the seat, while the ffmpeg halves it links at runtime are this board's ffmpeg,
whose two switches Kodi needs live in `layers/meta-watermelon-wine`. The panel app
asks the seat for the two split packages of `gstreamer1.0-plugins-bad` that carry
the panel sink and the board's H.264 decoder, and for nothing that is not already
on this board.

### Patches on top of upstream

| Recipe | Patches applied | What they are for |
| --- | --- | --- |
| Litecord | two patches | 0001 builds winit's wayland back end without its X11 one, 0002 drops the system-tray icon, which is X11 task-bar code |
| NanoBrowser, YtGst | none | pristine upstream; only the two bbappends above are not pristine |
| AbiWord | two patches | 0001 drops the `X11/Xlib.h` include the one file that has it uses nothing from - the recipe's own sed then takes the `x11` entry out of configure.ac's pkg-config list; 0002 reads the `--geometry` string with this layer's own `parseGeometryString()` in place of X11's `XParseGeometry` |
| Kodi | 18 of the 20 patch files in `recipes-multimedia/kodi/files/` | 0001-0004 are places where Kodi 21.3 assumes the machine running its build is the machine the build is for; 0019-0032 came with the GStreamer-codec round this name used to sit on and are still applied, so the film-window plumbing they add is carried rather than used - dropping them is a round of its own, measured by rebuilding and looking at the panel again; `0022` sits beside them unapplied; 0033 puts the fullscreen answer back, so a Kodi started with `-fs` draws no title bar and no border - measured: `decorations active: false` and one sub-surface where the bar made five |
| kodi-gst-player | none from upstream: the fork's own tree is what is installed | the panel and the pipeline are this layer's, and the two switches that matter are `-DYTGST_VIDEO_DECODER=v4l2slh264dec` and `-DYTGST_AUDIO_SINK=pulsesink` |
| Kodi's YouTube plugin | one file | 0001 drops the plugin's `inputstream.adaptive` import, which this board has no build of: the repo lists that addon at 21.5.25 with no asset for this platform, so Kodi calls the dependency unsatisfiable and refuses the install |

## Dependencies

### Companion layers

These layers must be present on `BBLAYERS` to build this layer:

| Layer | Provides |
| --- | --- |
| `openembedded-core`, `meta-oe`, `meta-python`, `meta-multimedia` | Base BSP / package recipes; `meta-multimedia` carries the `ffmpeg` this layer's Kodi DEPENDS on |
| `meta-qt6` | Qt 6.8 (`qtbase`, `qtwebengine`, `qtshadertools`, …) - NanoBrowser |
| `meta-clang` | Clang toolchain (required by QtWebEngine on aarch64) |

---

## Prerequisites

- A Yocto `scarthgap` environment with the companion layers above activated
  (ST BSP manifest pulls them in automatically).
- **Network access** during the build: GitHub for the sources fetched by
  `SRC_URI`, `mirrors.kodi.tv` for the build-dependency tarballs Kodi's own cmake asks for, and for the addon zips Kodi's own repository serves
  asks for - the two DVD archives come from GitHub's tag-named release archives
  instead, because that mirror does not carry them -
  `download.blender.org` for the film's carrier. The launcher fetches nothing,
  so a build of it alone needs no network at all.

---

## Getting started

Add the layer to `BBLAYERS` and build the applications:

```bash
bitbake litecord nanobrowser abiword ytgst
```

The player Kodi hands a film to builds beside Kodi's own recipe:
```bash
bitbake kodi-gst-player
```

Kodi builds with its two host build tools beside it, and they are not installed on the seat: they run on the build host while Kodi is built. It asks the OS layer for nothing new underneath
```bash
bitbake kodi
```

To build everything into the reference Weston image:

```bash
bitbake st-image-weston
```

Results are the regular root filesystem archives / images, e.g.
`tmp-glibc/deploy/images/…`.

## Installing on the seat

A package from this layer is built as an `arm64` `.deb` in
`tmp-glibc/deploy/deb/cortexa35/` and installed on the seat with `dpkg -i`: the
seat is the machine the deb was built for, so nothing is rebuilt there and no
reboot is needed. This board's build host cannot ssh to the seat, so the deb is
relayed through the local machine. Seat-side records live in
`layers/meta-watermelon-wine`.

Kodi's deb and the panel app's deb go through `dpkg -i`, and the seat's
package database says so once they are in.

## Where the details live

| File | What is in it |
| --- | --- |
| `recipes-connectivity/litecord/README.md` + `PROOF.md` | README: how to load the deb and run the client on the seat. PROOF: the pin, the 952 fetched crates and their sha256, the six answers the build gave, the two patches and what each was for, and what the seat says about the installed binary |
| `recipes-connectivity/nanobrowser/README.md` | how to drive the browser on the seat, its switches as the installed binary answers them, and the OpenGL-against-Vulkan page timings |
| `recipes-gnome/abiword/PROOF.md` | what the seat's package carries, the document round through `--to=`, and the two GUI rounds read off `weston-screenshooter`: the window's own rect, the page's rule, and the ink of every text line of the document |
| `recipes-multimedia/ytgst/README.md` | how to drive the YouTube client, its `YTGST_*` switches, what its window and subsurface are, and the panel timings that made OpenGL the shipped renderer |
| `recipes-multimedia/kodi/README.md` + `PROOF.md` | README: how to build Kodi and run it on the seat, what its playlist home is, what its control channel answers and which spelling of a settings override takes effect. PROOF: why the pin is a release line rather than the newest tag, the five build-dependency tarballs, the four patch mechanisms, the three build-host tools Kodi runs during its build, the debs, the rebuilt ffmpeg halves this board's OS layer supplies, the seat install against its own package set and the measured IPTV legs |

Where an application of this layer was measured, its numbers now live in a `PROOF.md`
next to its recipe rather than in the `README.md`, so the README stays the one screen
a human reads before building or running something. The games layer keeps the same
shape, and its `PROOF.md` files stay in that layer.

The OpenNOW clients, the game engines and the games themselves live in
`meta-good-old-games`, whose `scarthgap` branch carries the long record of
every game round, including the OpenNOW round log and the seat's troubleshooting
table.

---
