# Litecord: the record

## What it is, and why it is here

Discord client in Rust, no browser behind it: Slint for the window, its own
voice stack (opus, DTLS, SRTP), ALSA for the seat's sound. It replaces the
terminal client this layer used to carry, which needed a TUI and a terminal
that speaks the kitty graphics protocol to show a picture. This one draws its
own window on the panel.

## The pin

| | |
| --- | --- |
| tag | `v1.4.0`, the newest release upstream has published |
| SRCREV | `332dd878a058d989b777aaa8d3285be3dbeebb40` |
| `Cargo.toml` says | `version = "1.4.0-beta"`, so `PV` names the tag, not the file |
| license | MIT, `LICENSE` md5 `226ae6ba7c44dea380bc59ee9a9fb7b5` |
| lock file | `Cargo.lock`, 966 package entries, 10357 lines |
| upstream's own patches | `vendor/i-slint-core` and `vendor/i-slint-backend-winit`: two Slint crates Litecord carries fixed copies of, both about animations that redraw forever |

## The crates, fetched

bitbake runs `do_compile` in a sandbox without network, so the fetch belongs to
`do_configure`, where network is still there - and it goes into the class's own
`CARGO_HOME`, one directory of the recipe's own
(`export CARGO_HOME = "${COMPATIBLE_PACKDIR}/cargo_home"`), which `do_compile`
then reads with `--offline`. Nothing is written beside the manifest: `cargo_bin`
runs cargo with `--manifest-path` from the build directory, so a
`.cargo/config.toml` beside `Cargo.toml` is never read at all.

| | |
| --- | --- |
| fetched from | crates.io, by `cargo fetch --manifest-path ${S}/Cargo.toml` in `do_configure` |
| fetched into | the class's `CARGO_HOME`, `${COMPATIBLE_PACKDIR}/cargo_home`, one directory per recipe |
| what pins them | upstream's `Cargo.lock` at SRCREV (966 entries), refreshed by the fetch after the patches; cargo verifies each package's own `hash` |
| crates fetched | **952** crate sources, the graph this build reaches; the Windows-only edges upstream's manifests name are fetched too and never compiled here |
| offline after that | every cargo call from `do_configure:append` on runs `--offline`; `cargo fetch --locked --offline` proves every crate the refreshed lock names is already in `CARGO_HOME`, without re-resolving - a fresh resolution would refuse `clipboard-win` 5.4.1, yanked on crates.io |
| what it used to be | `files/litecord-vendor-1.4.0.tar.gz`, 1.4 GB unpacked, **171 405 886 bytes**, sha256 `2da4c34b360ad2185c37a58776b228a7f01feda66dd1d5b30c072b4ee57939b9` - out of git, because GitHub refused a push carrying it: `File ... is 163.47 MB; this exceeds GitHub's file size limit of 100.00 MB` |
| why it was that big | measured out of the archive: windows-0.54.0 146609567 B, windows-0.58.0 122827730, `windows` 114291591, winapi-x86_64-pc-windows-gnu 53322156, winapi-i686-pc-windows-gnu 51092526, five windows-sys 116842658 between them - crates upstream's manifests name and this target never compiles |
| where the archive is kept | `~/scratch/litecord-vendor-1.4.0.tar.gz` on the build host, for a build that must have no network at all |ot binaries |

Every cargo call in the recipe runs `--offline`, so the fetched tree covering
the patched graph is proved rather than assumed: `cargo fetch --locked --offline`
fails at once if a crate the refreshed lock names is not already in
`CARGO_HOME`. It deliberately does not regenerate the lock: a fresh resolution
refuses clipboard-win 5.4.1 - the version this lock pins and copypasta asks for -
because crates.io has yanked it.

## The four answers the build gave

**1. `error: no matching package named aes-gcm found, location searched:
crates.io index`.** The source replacement was in a `.cargo/config.toml` beside
`Cargo.toml` and cargo never read it: `cargo_bin` invokes cargo with
`--manifest-path`, from the build directory, and cargo discovers that config
from the directory it is *run in*. The config that is always read is the one
under `CARGO_HOME`, which this class moves into the task's own directory - and
that is also why the crates are fetched there now, rather than from a tarball
unpacked beside the tree.

**2. all 963 vendored crates compiled, then `rust-lld: error: unable to find library
-lxcb`.** Patch 0001 takes winit's X11 back end out: Litecord's own `winit =
"0.30"` line becomes `default-features = false` with the four wayland features
(`rwh_06`, `wayland`, `wayland-dlopen`, `wayland-csd-adwaita`). The wayland half
of winit needed no C library at all - `wayland-client` and `xkbcommon` are in
the lock as Rust crates that speak the socket protocol themselves - and that
part of the first guess was right.

**3. `libxcb was skipped: missing required distro feature 'x11'`, and with
libxcb made available by hand the next answer was `unable to find library
-ldo`** (the log says `-lxdo`). This seat has no X11: not in `DISTRO_FEATURES`,
so oe-core skips every xorg-lib recipe, and nothing in the collection has a
recipe for libxdo. A `DISTRO_FEATURES:append:pn-libxcb` written in this layer's
`conf/layer.conf` did not move the gate - `bitbake -e libxcb` still answered
"skipped" - so the gate is opened in `.bbappend` files instead, where it is
set: `REQUIRED_DISTRO_FEATURES = ""` for libxcb, xorgproto, libxau and
libxdmcp only.

**4. `error[E0432]: unresolved import self::platform` in `muda`.** Switching
tray-icon's features off (0001's first attempt) does not work: `muda` is the
crate behind tray-icon, and its `platform_impl/mod.rs` gates its only Linux
back ends on `feature = "gtk"` and `feature = "libxdo"`, so with both off
there is no `platform` module at all. Hence patch 0002 removes the crate
instead: `tray-icon` out of `Cargo.toml`, `src/utils/tray.rs` rewritten as the
two calls the rest of the program makes (`update_tray_tooltip` takes the string
and drops it, `SystemTrayManager::setup` answers that there is nothing to set
up), and the `MenuEvent`/`TrayIconEvent` handler blocks in `main.rs` - 28 lines
of X11 task-bar plumbing - taken out. `cargo tree --invert --package x11` then
answers "did not match any packages": the crate that linked libxdo is gone,
not left dangling.

With 0001 and 0002 applied the link asks for xcb alone, and gets it: `slint`'s
own `backend-winit` feature turns `i-slint-backend-winit/x11` back on, and that
half of the feature set cannot be switched off from Litecord's manifest without
giving up slint's defaults along with it. One library carried is cheaper than
a disabled renderer - and, measured below, the binary never asks for it.

| round | wall seconds | answer |
| --- | --- | --- |
| 1 | 167 | no matching package `aes-gcm` |
| 2 | 155 | `-lxcb` |
| 3 | 257 | `libxcb` skipped for the x11 distro feature; by hand, then `-lxdo` |
| 4 | 73 | `muda`: no `platform` in `self` |
| 5 | 223 | `-lxcb` alone, no `-lxdo`: tray removal had worked |
| final | 370 | clean, 0 errors, 0 warnings; `litecord_1.4.0-r0.01_arm64.deb` |

## What each build dependency answers, read off the fetched tree

| name in `DEPENDS` | which crates asked | where that came from |
| --- | --- | --- |
| `openssl` | `openssl` 0.10.81, `native-tls` 0.2.18 | `reqwest` and `tokio-tungstenite` both select `native-tls` |
| `alsa-lib` | `alsa`, `alsa-sys` | `cpal` 0.15.3, the microphone and speakers |
| `gtk+3` | `gtk` 0.18 | Litecord's own `[target.'cfg(target_os = "linux")'.dependencies]` block |
| `cairo`, `pango`, `fontconfig` | `cairo-rs`, `cairo-sys-rs`, `pango` | the `cameras` crate, upstream's camera capture path, and Slint's text shaping |
| `libxcb` | the link line, not a crate | the X11 half of Slint's winit back end, which `slint`'s `backend-winit` feature turns on |
| `pkgconfig-native` | the `pkg-config` crate | present in the lock; the class also adds it |

## The runtime list, measured rather than guessed

`readelf -d` of `/usr/bin/litecord` on the seat names **eight** libraries and
no more:

```
libstdc++.so.6 libfontconfig.so.1 libasound.so.2 libssl.so.3
libcrypto.so.3 libgcc_s.so.1 libm.so.6 libc.so.6
```

and each of those answers from `/lib/` on the panel already, before anything
was installed. So `RDEPENDS` names `openssl alsa-lib fontconfig libstdc++
libgcc` and nothing else:

- no gtk, no gdk, no cairo, no pango, even though their crates compiled and
  their pkg-config probes ran: this collection's `-Wl,--as-needed` drops a
  library nothing in the binary references;
- no xcb either, which is the notable one - the link line asked for
  `-lxcb`, the installed binary does not, `libxcb` therefore stays a build-only
  dependency, and `dpkg -l | grep -c xcb` answers 0 on the seat before and
  after litecord is installed.

| | |
| --- | --- |
| deb | `litecord_1.4.0-r0.01_arm64.deb`, **15 055 124 bytes**, sha256 `d8d2c9bd64ca99c73cf24e0b6757d29047901803303b89b8cb1777505ba9d7c6` |
| installed binary | `/usr/bin/litecord`, 61 407 152 bytes |
| `litecord-dbg` | 123 876 556 bytes of symbol tables: it stays in `deploy/deb` and is never carried to a seat with 839 M free |
| `litecord-dev` | 1 216 bytes, empty (`FILES:${PN}-dev = ""`) |
| QA | `INSANE_SKIP ... buildpaths` for `${PN}` and `${PN}-dbg`: the binary's panic strings and symbol tables carry the build directory path; they are strings inside the file, nothing it opens at run time, and they were the only two warnings the build gave |

## The seat

| leg | what it answered |
| --- | --- |
| free space before | 4.2 G total, 3.2 G used, **839 M free** (80%) |
| `dpkg -i litecord_1.4.0-r0.01_arm64.deb` | `Selecting previously unselected package litecord.`, `Setting up litecord (1.4.0-r0.01)`, then `ii litecord 1.4.0-r0.01 arm64` and `/usr/bin/litecord` at 61 407 152 bytes |
| free space after | 3.3 G used, **780 M free** (81%) |
| `dpkg -l \| grep -c xcb` | 0 before and 0 after: nothing xcb-shaped went in |
| `readelf` on the seat | `sh: readelf: not found` - the panel has no readelf and no working ldd, so the eight-library list above is read off the package on the build host, and the seat's own answer is that the program starts: an unresolved library would die at exec, and it did not |

The client was started under weston's own environment - `WAYLAND_DISPLAY`,
`XDG_RUNTIME_DIR`, `HOME=/home/weston` - exactly as Kodi is started, and asked
for `--help`. **It ignores that flag and starts**, which is a fact worth
knowing before anyone tries it: the flag is not parsed, the program runs.

```
🚀 LITECORD INICIADO | VERSÃO: v1.4.0-beta (332dd87)
🖥️ Inicializando Slint AppWindow (renderizador: winit-software)...
🖥️ Exibindo janela principal (app.show())...
🖥️ Janela Slint exibida com sucesso!
🔊 [SOUND EFFECTS] Motor de áudio tátil initiated with success via CPAL
🎬 [VIDEO DECODER WORKER] Thread dedicated of decoding H.264 started
Nenhum token salvo em disco. Iniciando session of QR Code...
⌨️ [KEYBINDS] Global listener of shortcuts (Linux evdev) started with success
📱 Starting session of QR Code Login (Discord Remote Auth v2)...
ERROR sctk_adwaita::config XDG Settings Portal did not return response in time: timeout: 100ms, key: color-scheme
```

Three things that log answers, and each changes an assumption I had:

- **no token is needed to get to Discord.** The client has no token saved on
  disk and starts its own QR-code login (Discord Remote Auth v2), so the
  `--token` path in README is one way in, not the only way: the window shows
  a QR to scan. What is still unproven is what happens after the QR is
  scanned by something else - no login, channel list or voice chat is
  claimed here.
- **the renderer is `winit-software`:** Slint's software renderer, CPU-drawn.
  That is why the binary links no GL, no EGL and no GL ES library, and it is
  a limit on this panel: Litecord's own window is drawn in software, unlike
  Kodi's film, which arrives as pictures from the board's `v4l2slh264dec`.
- **it has its own H.264 decoder thread** for chat video, in process. So the
  seat carries two H.264 decoders: the board's, which Kodi feeds the panel,
  and this one, which decodes into a Slint texture. Nothing here measured
  what the second one costs the panel.

The `color-scheme` errors are the seat's: the client asks dbus'
`org.freedesktop.Settings` portal for the colour scheme twice, and the panel
runs no settings portal service, so both calls time out at 100 ms and the
client carries on. The `zbus` lines around them show dbus itself is reached -
`/run/user/1000/dbus-1` is there - it is only the portal that answers nothing.

The run was ended at the seat's owner's request: both litecord and Kodi were
closed, `ps -e` then answers 0 for both, 786 M free. No screenshot was taken,
so the window's pixels are not claimed here - the log's own words about
showing the window, and the process living on the compositor for the length
of the run, is all this record has.

## Discordo, removed

`git rm -r recipes-apps/discordo` took the recipe, its README and PROOF and
its 21-module vendor tarball (`files/discordo-vendor-31905f3e.tar.gz`) out of
the layer. The four places in this layer's `README.md` that named it changed
with it - the applications table row, the patches table row (now naming the
two Litecord patches), the `bitbake` line and the files table - and `conf/layer.conf`
inventory comment now names `litecord_git.bb` and the four `recipes-graphics/`
bbappends instead of `discordo_git.bb`. In `meta-good-old-games/.../opennow/PROOF.md`
the two numbered facts that name `recipes-apps/discordo/...` paths are left
as they were written, since they record what was true in that round; the note
below is where the change is recorded.

On the seat: `dpkg -r discordo` answered `Removing discordo
(0.1+git0+31905f3e79-r0.01)`, and `dpkg -l | grep -cE "discordo|litecord"`
then answers 1: litecord, and no discordo.


## Limits, stated as limits

- The seat has no Discord token, no keyring service and no D-Bus secrets
  service. What is measured is that the client, finding no token on disk,
  starts its own QR-code login (Discord Remote Auth v2) and draws the QR in
  its window rather than printing anything a terminal could use: nothing here
  proves a completed login, a channel list, a voice chat or a picture in a
  chat window. It proves the binary installs, resolves its libraries, and
  says what it says when asked to run.
- `tray-icon` is gone (patch 0002), so the system-tray menu - "show Litecord"
  and "quit" in an X11 task bar - does not exist here. The window is minimised
  and restored by Litecord's own window code and closed from the window itself;
  the tray listener thread stays parked because nothing sends to it.
- `x11rb`, one of Litecord's own Linux dependencies, is compiled in and talks
  X11 at run time; on this seat there is no `DISPLAY` for it to talk to, so
  what those native-decoration calls do here is recorded from the run's log,
  not assumed.
- The `cameras`, NVENC and AMD-AMF paths are why GTK-3, cairo and pango are
  in `DEPENDS` at all. `--bin litecord` keeps upstream's five driver-probe
  targets (`test_nvenc`, `test_ffmpeg_nvenc`, `test_amd_amf_pipeline`,
  `test_amd_sender`, `test_wmf`) out of the build; the client still carries
  their code.
- Four `.bbappend` files in this layer clear the x11 distro-feature gate for
  libxcb and the three recipes it needs. That is a build-time exception and
  nothing more: `x11` stays out of `DISTRO_FEATURES`, and no X server, window
  manager or X11 library enters the image.
