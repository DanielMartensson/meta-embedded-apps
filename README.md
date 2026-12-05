# meta-embedded-apps

Yocto `scarthgap` layer: the applications that run on the seat. One screen long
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
| Litecord | `recipes-connectivity/litecord/litecord_git.bb` | [Ak4ai/Litecord](https://github.com/Ak4ai/Litecord), pinned to the `v1.4.0` tag | installed | Discord client in a Slint window of its own: the 963 crates its lock resolves to are fetched in `do_configure` and `do_compile` runs offline |
| NanoBrowser | `recipes-connectivity/nanobrowser/nanobrowser_git.bb` | [DanielMartensson/NanoBrowser](https://github.com/DanielMartensson/NanoBrowser), pinned to a commit | installed | minimal QML browser on QtWebEngine; `--page`, `NANOBROWSER_TIMING`, build default renderer OpenGL (measured 1.3 s to first frame against Vulkan's 3.1 s) |
| YtGst | `recipes-multimedia/ytgst/ytgst_git.bb` | [DanielMartensson/YtGst](https://github.com/DanielMartensson/YtGst), pinned to a commit | installed | YouTube client on GStreamer + yt-dlp with V4L2 hardware decode; picture in a Wayland subsurface of its own window, `YTGST_*` switches |
| Kodi | `recipes-multimedia/kodi/kodi_git.bb` | [xbmc/xbmc](https://github.com/xbmc/xbmc), pinned to the commit its own `21.3-Omega` tag carries on the `Omega` branch | installed: `kodi` | media centre and IPTV player: an `#EXTM3U` channel list walked item by item, HLS masters demuxed through the seat's ffmpeg and drawn in a Wayland window of its own over GLES 2 and the seat's EGL; `services.webserver` is off by default, so its JSON-RPC is driven over Kodi's own TCP port; a film already on the disk is not decoded here at all - Kodi execs the panel app beside it, and that app hardware-decodes it |
| kodi-gst-player | `recipes-multimedia/kodi/kodi-gst-player.bb` | none of its own: this layer's fork of YtGst, kept in the Kodi recipe's `files/kodi-gst-player` tree | installed: `kodi-gst-player` | the film player Kodi calls: it opens the file Kodi hands over on `/dev/video5` with `v4l2slh264dec`, draws the YtGst control panel over the picture and hands ESC back to Kodi when the film closes |
| Kodi's YouTube plugin | `recipes-multimedia/kodi/kodi-addons-youtube.bb` | [anxdpanic/plugin.video.youtube](https://github.com/anxdpanic/plugin.video.youtube) plus the repo's own `script.module.*` zips from `mirrors.kodi.tv` | installed | the search front end whose film then leaves Kodi for the panel app; one patch drops the plugin's import of a binary addon this board has no build of |

### Media payloads

The film that makes the player above a proof rather than an installation: a
1080p H.264 master is what shows the decode route carries a real picture to
this board's panel at the seat's own 1920x1080. **The film is that example and
nothing more** - it is not part of the seat's shelf, and what the seat-side
proof needs of it is a slice, relayed and then deleted.

| Payload | Recipe | Upstream pin | How it gets to the seat | What it is |
| --- | --- | --- | --- | --- |
| Big Buck Bunny 1080p | `recipes-multimedia/bigbuckbunny/bigbuckbunny.bb` | [download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_1080p_h264.mov.zip](https://download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_1080p_h264.mov.zip), pinned to its sha256 | the member is relayed to `/gamedata/media`, never `dpkg -i` | the Blender Foundation's open film, one file, licensed CC BY 3.0 and pinned as a `LicenseRef` in the recipe |

### Bundled dependencies

Additional recipes shipped in this layer because one of the applications above
needs them.

| Recipe | Needed by | Why |
| --- | --- | --- |
| `recipes-multimedia/gstreamer/gstreamer1.0-plugins-good_%.bbappend` | YtGst | adds the Qt6 QML video sink (`qml6glsink`) |
| `recipes-support/yt-dlp/yt-dlp_2026.08.19.bb` | YtGst | runtime downloader |
| `recipes-qt/qt6/qtwebengine_git.bbappend` | NanoBrowser | keeps QtWebEngine buildable on aarch64 |
| `recipes-multimedia/kodi/kodi-texturepacker_git.bb` | Kodi | Kodi's own skin-texture packer, out of the same pinned tree and built for the build host: a cross-built Kodi runs its own skin textures through it during its build and cannot run a seat-architecture copy there |
| `recipes-multimedia/kodi/kodi-jsonschemabuilder_git.bb` | Kodi | Kodi's own JSON-RPC expander, same reason: it writes Kodi's service descriptions into a header during its build |

Nothing else is vendored here. The two exceptions to "upstream somewhere
else" are this layer's own code: the panel app's fork of YtGst, kept in
`recipes-multimedia/kodi/files/kodi-gst-player/` so the recipe that calls it
carries the tree it builds, and the film's `files/LICENSE.txt`, the CC BY 3.0
note `LIC_FILES_CHKSUM` checksums, because a movie has no source-tree license
file of its own. The 18 files under `recipes-multimedia/kodi/files/` that are
patches rather than sources are the only changes this layer makes to Kodi's
pinned tree, and the one patch beside them belongs to the YouTube plugin. Kodi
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
| Kodi | 18 of the 19 patch files in `recipes-multimedia/kodi/files/` | 0001-0004 are places where Kodi 21.3 assumes the machine running its build is the machine the build is for; 0019-0032 came with the GStreamer-codec round this name used to sit on and are still applied, so the film-window plumbing they add is carried rather than used - dropping them is a round of its own, measured by rebuilding and looking at the panel again; `0022` sits beside them unapplied; 0033 puts the fullscreen answer back, so a Kodi started with `-fs` draws no title bar and no border - measured: `decorations active: false` and one sub-surface where the bar made five |
| kodi-gst-player | none from upstream: the fork's own tree is what is installed | the panel and the pipeline are this layer's, and the two switches that matter are `-DYTGST_VIDEO_DECODER=v4l2slh264dec` and `-DYTGST_AUDIO_SINK=pulsesink` |
| Kodi's YouTube plugin | one file | 0001 drops the plugin's `inputstream.adaptive` import, which this board has no build of: the repo lists that addon at 21.5.25 with no asset for this platform, so Kodi calls the dependency unsatisfiable and refuses the install |
| Big Buck Bunny | one file, not a patch: `files/LICENSE.txt` | the CC BY 3.0 note the recipe's `LicenseRef` checksums against; the film carries no license file of its own |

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
bitbake litecord nanobrowser ytgst
```

The film and the payload that puts it on the panel build together: the film is relayed as a file rather than installed, and what plays it is Kodi's own panel app beside the Kodi recipe
```bash
bitbake bigbuckbunny kodi-gst-player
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

The film is the exception, and the reason is space rather than licence: its deb
unpacks the whole 1080p master into `/usr/share`, against a rootfs that has
kilobytes of room left rather than megabytes, so `dpkg -i` of that deb is not
attempted at all. The member is relayed as the file it already is, to the seat's
own writable `/gamedata` mount, and verified there against the member's sha256 -
the numbers of both ends are in
[`recipes-multimedia/bigbuckbunny/PROOF.md`](recipes-multimedia/bigbuckbunny/PROOF.md).
Kodi's deb and the panel app's deb do go through `dpkg -i`, and the seat's
package database says so once they are in.

## Where the details live

| File | What is in it |
| --- | --- |
| `recipes-connectivity/litecord/README.md` + `PROOF.md` | README: how to load the deb and run the client on the seat. PROOF: the pin, the 963 vendored crates and their sha256, the six answers the build gave, the two patches and what each was for, and what the seat says about the installed binary |
| `recipes-connectivity/nanobrowser/README.md` | how to drive the browser on the seat, its switches as the installed binary answers them, and the OpenGL-against-Vulkan page timings |
| `recipes-multimedia/ytgst/README.md` | how to drive the YouTube client, its `YTGST_*` switches, what its window and subsurface are, and the panel timings that made OpenGL the shipped renderer |
| `recipes-multimedia/bigbuckbunny/README.md` + `PROOF.md` | README: what the film is for and how the decode route is proved on the seat. PROOF: the carrier's and the member's sizes and sha256s, the CC BY 3.0 note, and the two build answers the payload needed |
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
