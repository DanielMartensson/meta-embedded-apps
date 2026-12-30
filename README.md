# meta-embedded-apps

Yocto `wrynose` layer for embedded apps.

Every upstream source below is pinned to a commit or a tarball, and the pin's exact
record lives in the recipe's `SRC_URI` - and in the recipe's `PROOF.md` where that file
exists - rather than in this table: records do not belong on the screen this file is
meant to be read from.

## What is in this branch

| Application | What it does |
| --- | --- |
| [Litecord](https://github.com/Ak4ai/Litecord) | Lightweight Discord client with its own window |
| [Discordo](https://github.com/ayn2op/discordo) | Discord client in a terminal: login by password, QR code or token, with voice compiled in and using the seat's audio stack |
| [NanoBrowser](https://github.com/DanielMartensson/NanoBrowser) | Minimal QML browser with QtWebEngine |
| [AbiWord](https://gitlab.gnome.org/World/AbiWord) | GTK word processor: documents read and written through libgsf and wv, conversion, geometry and printing |
| [YtGst](https://github.com/DanielMartensson/YtGst) | YouTube client on GStreamer and yt-dlp with hardware video decode |
| [Kodi](https://github.com/xbmc/xbmc) | Media centre and IPTV player |
| [GIMP](https://gitlab.gnome.org/GNOME/gimp) | GTK image editor: selections, fills, gradients, flattening and export through its own painting pipeline |
| [mtPaint](https://github.com/wjaguar/mtPaint) | Pixel paint program: indexed-colour or true-colour images, channels and layers, in its own GTK Wayland window |
| [FeatherPad](https://github.com/tsujan/FeatherPad) | Qt text and code editor, built with its X11 workspace path switched off and hunspell at run time |
| [Gnumeric](https://gitlab.gnome.org/GNOME/gnumeric) | Spreadsheet on its own GOffice library, with converters that also work without a compositor |
| [PdfCraft](https://github.com/storytold/pdfcraft) | PDF desk suite in Rust, with a command-line half and a window half: inspect, render, extract, edit, combine, split, audit, script and sign; the packaged desktop entry and the `/usr/bin/pdfcraft` wrapper choose the renderer this board can open |

## Dependencies

These layers must be present on `BBLAYERS` to build this layer:

| Layer | Provides |
| --- | --- |
| `openembedded-core`, `meta-oe`, `meta-python`, `meta-multimedia` | Base BSP and package recipes; `meta-multimedia` carries the `ffmpeg` Kodi depends on and `meta-oe` the `hunspell` FeatherPad spells with |
| `meta-gnome` | The GIMP stack this layer overrides: `gimp`, `gegl`, `librsvg`, `libmypaint`, `mypaint-brushes` - Gnumeric and GOffice are this layer's own recipes, not the ones `meta-gnome` carries |
| `meta-qt6` | Qt (`qtbase`, `qtwebengine`, `qtshadertools`, and the rest) for NanoBrowser and FeatherPad; Qt is already in the image |
| `meta-clang` | Clang toolchain, required by QtWebEngine on aarch64 |

## Build-side requirements

Some of these applications need something that cannot live in their own recipe:

- **PdfCraft needs a Rust newer than this stack carries.** Its workspace asks
  for a newer Rust and edition than the stack provides; `meta-rust-bin`'s
  prebuilt cross-toolchain is not downloadable, and the stack's own cargo is
  too old. This layer therefore carries a host Rust recipe under
  `recipes-devtools/rust/`, which stages official rustc, cargo and the Rust
  standard library for the build host and the seat under `tmp/` and installs
  nothing into a sysroot; the pdfcraft recipe puts it on its `PATH` for its
  cargo tasks.
- **Discordo needs a Go newer than this stack carries.** Its `go.mod` asks for
  a newer Go than `openembedded-core` carries, and an older Go refuses the
  module before compiling it. This layer therefore carries a host Go recipe
  under `recipes-devtools/go/`, which stages the official host Go under `tmp/`
  and installs nothing into a sysroot or image; the discordo recipe builds
  with it and uses the stack's target C compiler for the cgo voice path.
- Hunspell is installed as FeatherPad's spell-checker, but no dictionary is:
  `meta-oe`'s `hunspell-dictionaries.bb` is not built here, so the spell-check
  path has nothing to check against. Say so in the recipe if it matters;
  `recipes-qt/featherpad/PROOF.md` records what is not proven.

## Getting started

Add the layer to `BBLAYERS` and build the applications:

```bash
bitbake litecord nanobrowser abiword ytgst kodi kodi-gst-player gimp mtpaint featherpad gnumeric pdfcraft discordo
```
