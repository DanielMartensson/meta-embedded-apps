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
| [mtPaint](https://github.com/wjaguar/mtPaint) | the pixel paint program: indexed-palette or 24-bit images, channels, layers; GTK 3's own Wayland window, a scripted edit and the file it saved are measured on the panel |
| [FeatherPad](https://github.com/tsujan/FeatherPad) | Qt 6 text and code editor, built with its X11 workspace path switched off and hunspell at run time; opening a file at a given line, and the UTF-8 locale Qt insists on, are measured on the panel |
| [Gnumeric](https://gitlab.gnome.org/GNOME/gnumeric) | spreadsheet on its own GOffice library: sheet arithmetic, the saved sheet, and the same formulas read back without a compositor by its own converter - on the panel and at the command line |
| [GNU Octave](https://www.octave.org) | high-level numerical language, built here as its command line interpreter: linear algebra through LAPACK, transforms through FFTW, plots drawn by the gnuplot toolkit this layer installs beside it; needs Fortran enabled in the compiler, see Build-side requirements. Its Qt front end is not built here, and the reason is narrower than it looks: Qt 6.11.3 is already in the seat's image, and the half that is missing is a desktop `libGL.so` for this machine, which Octave's figure windows ask for by name |
| [PdfCraft](https://github.com/storytold/pdfcraft) | PDF desk suite in Rust, one command-line half and one window half: `info`, `render`, `text`, `edit`, `combine`, `extract`, `split`, `check`, `audit`, scripted `run`, and a PKCS-12 signature and its verification, all measured on the seat; the window's packaged desktop entry names the renderer this board can open, and `/usr/bin/pdfcraft` is a wrapper that makes the same choice for a person who just types `pdfcraft` |

## Dependencies

These layers must be present on `BBLAYERS` to build this layer:

| Layer | Provides |
| --- | --- |
| `openembedded-core`, `meta-oe`, `meta-python`, `meta-multimedia` | Base BSP / package recipes; `meta-multimedia` carries the `ffmpeg` this layer's Kodi DEPENDS on, `meta-oe` the `lapack`, `fftw`, `hunspell` and `gnuplot` that Octave and FeatherPad build or draw with (`gd` and `cairo`, which gnuplot's own raster terminals go through, come along), and `openembedded-core` the Ghostscript Octave's raster print paths ask for - which this image does not install |
| `meta-gnome` | The GIMP stack this layer overrides: `gimp`, `gegl`, `librsvg`, `libmypaint`, `mypaint-brushes` - Gnumeric and GOffice are this layer's own recipes, not the ones `meta-gnome` carries |
| `meta-qt6` | Qt 6 (`qtbase`, `qtwebengine`, `qtshadertools`, …) - NanoBrowser and FeatherPad. Measured on the seat, `dpkg -l` lists `qtbase 6.11.3-r0.0` and `/usr/lib/libQt6Core.so.6.11.3` is on disk, so Qt 6 is already in the image; the same listing shows no `libGL.so`, which is why GNU Octave's Qt front end stays unbuilt here |
| `meta-clang` | Clang toolchain (required by QtWebEngine on aarch64) |

## Build-side requirements

Two of these applications need something that cannot live in their own recipe:

- **GNU Octave needs Fortran in the compiler.** This stack's GCC has
  `FORTRAN ?= ""`, so `gcc-cross` gets no `gfortran`, `libgfortran` is skipped
  as needing "fortran support to be enabled in the compiler", and Octave's
  configure stops at "a Fortran compiler is required to build Octave" before it
  looks at any library. Put

  ```bash
  FORTRAN:forcevariable = ",fortran"
  ```

  in `conf/local.conf`. It builds `gfortran`, `libgfortran` and `libquadmath`,
  and because it changes the compiler's sysroot, every C/C++ package in the
  image is rebuilt once.
- **PdfCraft needs a Rust newer than this stack carries.** Its workspace asks
  for `rust-version = "1.95"` and edition 2024; `meta-rust-bin`'s prebuilt
  cross-toolchain for it is not downloadable, and the stack's own cargo is too
  old for that edition. This layer therefore carries `rust-1.95.0-host.bb`
  (`recipes-devtools/rust/`), which stages official rustc, cargo and `rust-std`
  for the build host and the seat under `tmp/` and installs nothing into a
  sysroot; the pdfcraft recipe puts it on its `PATH` for its two cargo tasks.
- Hunspell is installed as FeatherPad's spell-checker, but no dictionary is:
  `meta-oe`'s `hunspell-dictionaries.bb` is not built here, so the spell-check
  path has nothing to check against. Say so in the recipe if it matters;
  `recipes-qt/featherpad/PROOF.md` records what is not proven.

## Getting started

Add the layer to `BBLAYERS` and build the applications:

```bash
bitbake litecord nanobrowser abiword ytgst kodi kodi-gst-player gimp mtpaint featherpad gnumeric octave pdfcraft
```
