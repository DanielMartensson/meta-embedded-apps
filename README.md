# meta-embedded-apps

Yocto `wrynose` layer for embedded apps.

Every upstream source below is pinned to a commit or a tarball, and the pin's exact
record lives in the recipe's `SRC_URI` - and in the recipe's `PROOF.md` where that file
exists - rather than in this table: records do not belong on the screen this file is
meant to be read from.

## What is in this branch

| Application | What it does |
| --- | --- |
| [Litecord](https://github.com/Ak4ai/Litecord) | Lightweight discord client |
| [NanoBrowser](https://github.com/DanielMartensson/NanoBrowser) | Minimal QML browser with QtWebEngine |
| [AbiWord](https://gitlab.gnome.org/World/AbiWord) | GTK+3 word processor: a document read and written through libgsf and wv, `--to=` conversion, `--geometry`, printing; its window, its page and the ink of the document's own text lines are measured on the panel |
| [YtGst](https://github.com/DanielMartensson/YtGst) | YouTube client on GStreamer + yt-dlp with V4L2 hardware decode |
| [Kodi](https://github.com/xbmc/xbmc) | Media centre and IPTV player |
| [GIMP](https://gitlab.gnome.org/GNOME/gimp) | GTK+3 image editor: draws through GTK 3's own Wayland backend, and the painting pipeline - feathered selections, fills, a gradient fill, flatten, export - plus the image window and the canvas' own colours are measured on the panel |

## Dependencies

These layers must be present on `BBLAYERS` to build this layer:

| Layer | Provides |
| --- | --- |
| `openembedded-core`, `meta-oe`, `meta-python`, `meta-multimedia` | Base BSP / package recipes; `meta-multimedia` carries the `ffmpeg` this layer's Kodi DEPENDS on |
| `meta-gnome` | The GIMP stack this layer overrides: `gimp`, `gegl`, `librsvg`, `libmypaint`, `mypaint-brushes` |
| `meta-qt6` | Qt 6.8 (`qtbase`, `qtwebengine`, `qtshadertools`, …) - NanoBrowser |
| `meta-clang` | Clang toolchain (required by QtWebEngine on aarch64) |


## Getting started

Add the layer to `BBLAYERS` and build the applications:

```bash
bitbake litecord nanobrowser abiword ytgst kodi kodi-gst-player gimp
```
