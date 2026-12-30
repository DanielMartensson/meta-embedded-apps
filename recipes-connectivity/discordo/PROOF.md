# Discordo: the record

## What it is, and why it is here

Discordo is a Discord client that runs inside a terminal: a Go TUI built on
tview/tcell, with arikawa for the gateway and REST sides and a DAVE/MLS voice
path. This layer carried a `recipes-apps/discordo/` once (a Go terminal client,
then MIT, pinned to a 2024 commit that fitted the stack's older Go), removed it
in `623f3e5` when Litecord arrived, and now carries it again as
`recipes-connectivity/discordo/` beside Litecord. Upstream has relicensed to
GPL-3.0-only and now asks for Go 1.27; the recipe builds the current tip of
`main` with the voice path compiled in and draws on the seat's panel through
`weston-terminal`.

## The pin

- `SRC_URI = "git://github.com/ayn2op/discordo.git;protocol=https;branch=main"`
- `SRCREV = "8d7e75456df9d161b681e415a005e08de28b6f28"` - `memberstree: dim the
  names of members shown as offline`, 29 Dec 2026. Upstream publishes no tags
  (`/tags` answers `[]`) and no releases, so the pin is the tip of `main` at
  the time of writing.
- `LICENSE = "GPL-3.0-only"`, `LIC_FILES_CHKSUM = "file://LICENSE;md5=1ebbd3e34237af26da5dc08a4e440464"`
  (LICENSE is 35 149 bytes at this commit).
- `go.mod` is 3 077 bytes, 75 lines, `go 1.27.0`, with 59 `require` entries
  (36 marked indirect); `go.sum` is 15 929 bytes, 174 lines. `go list -m all`
  names 133 module versions. The probe arm64 build fetched 45 module zips; in
  the recipe `go mod download` followed by `go mod verify` prints
  `all modules verified`.
- `PV = "0.1+git${SRCPV}"`, `PKGR = "r0.01"`, so the deb version is
  `0.1+git0+8d7e75456d-r0.01`.

## The Go toolchain

The stack's `openembedded-core` carries only `go_1.26.8.bb`; with Go 1.26.8
`go.mod`'s `go 1.27.0` line is refused before anything compiles. The layer
therefore carries `recipes-devtools/go/go-1.27.5-host.bb`:

- `https://dl.google.com/go/go1.27.5.linux-amd64.tar.gz`, 70 771 336 bytes,
  sha256 `174b28eaedab04ef98bf14ee72d24122d14f66fcde618c76028b61d9f88fff91`,
  LICENSE md5 `7998cb338f82d15c0eff93b7004d272a`;
- installed into a dedicated host directory `${TMPDIR}/go-1.27.5-host`, with
  sanity checks for `bin/go`, `bin/gofmt` and `pkg/tool/linux_amd64/compile`;
- native-only, outside the recipe sysroots and never shipped in an image. Go
  cross-compiles the arm64 binary with `GOOS=linux GOARCH=arm64`; cgo uses the
  target C compiler. `do_configure` logs `go version go1.27.5 linux/amd64`;
- discordo names `go-1.27.5-host-native:do_install` in both
  `do_configure[depends]` and `do_compile[depends]`, because a plain `DEPENDS`
  only orders `do_configure`.

## The modules, fetched

The `go.sum` graph is fetched where this layer's other network-needing recipes
fetch - in `do_configure`, the only task marked `do_configure[network] = "1"`:

```
go version
go mod download
go mod verify
```

The cache is `${WORKDIR}/gomodcache`, private to the recipe. `do_compile`
exports `GOPROXY=off` and `GOFLAGS=-mod=readonly`, so it reads only what is
already on disk. It builds with `-trimpath -buildvcs=false -buildmode=pie`.

## Voice: why the first build had none, and what changed

The first recipe copied upstream's `no_voice` tag (README, "Tags": build
without voice support) to produce a pure-Go, `CGO_ENABLED=0`, static binary.
That build was clean and ran, but `internal/voice/session_no_voice.go` stubs
the voice session out: `Join` returns `built without voice (build tag:
no_voice)`, so voice cannot work in that package.

The recipe no longer passes `no_voice`. Voice needs the C side
(`malgo`/miniaudio; `go-opus` is pure Go): the recipe sets `CGO_ENABLED=1`,
exports the cgo flag variables from `CFLAGS`/`CPPFLAGS`/`CXXFLAGS`/`LDFLAGS`
as oe-core's `go.bbclass` does, keeps `-buildmode=pie`, and adds `alsa-lib` to
`RDEPENDS` beside `ca-certificates`. Upstream's Linux requirement is a C
compiler at build time and `libpulse` or `libasound` at run time; malgo loads
them with `dlopen`, so neither appears in `DT_NEEDED`.

The final `/usr/bin/discordo` answers `0` to
`strings /usr/bin/discordo | grep -c "built without voice"` and carries the
names `libpulse.so.0` and `libasound.so.2`.

## The build, its errors, and the final run

`bitbake discordo` finished rc=0: `Tasks Summary: Attempted 2722 tasks of which
2703 didn't need to be rerun and all succeeded`, with 0 `WARNING` lines and
0 `ERROR` lines. The errors on the way, each fixed:

| round | message | cause | fix |
| --- | --- | --- | --- |
| first build | `QA Issue: File '/usr/bin/discordo' from discordo was already stripped, this will prevent future debugging! [already-stripped]` | `-ldflags "-s -w"` pre-stripped the binary | dropped `-s -w`; `do_package` strips and splits the debug info into `-dbg` as for every other recipe here |
| second build | `rm: cannot remove 'gomodcache/...': Permission denied` in `do_rm_work` | Go's module cache is read-only by design (directories 0555, files 0444) | `chmod -R u+w "${GOMODCACHE}"` at the end of `do_compile` |
| voice build attempt | `ERROR: Nothing RPROVIDES 'libasound2'` | `libasound2` is the seat's deb name, not the OE recipe package | `RDEPENDS:${PN} += "ca-certificates alsa-lib"`; the seat's `libasound2` says `Provides: alsa-lib, libasound` |

Final deploy artifacts in `tmp/deploy/deb/cortexa35/`:

| file | bytes | digest |
| --- | --- | --- |
| `discordo_0.1+git0+8d7e75456d-r0.01_arm64.deb` | 6 259 428 | md5 `c3333229c55c221076d649a3c1079170`; sha256 `8593be6665695db159823691b9eec9b0cb25393b8a1881b5d2c5339e5302a6d8` |
| `discordo-dbg_0.1+git0+8d7e75456d-r0.01_arm64.deb` | 4 885 572 | stays on the build host |
| `discordo-dev_0.1+git0+8d7e75456d-r0.01_arm64.deb` | 1 212 | empty development package |

The deb's control fields: `Package: discordo`,
`Version: 0.1+git0+8d7e75456d-r0.01`, `Architecture: arm64`,
`Depends: alsa-lib, ca-certificates, libc6 (>= 2.43+git0+1c9988e525)`,
`Section: base`, and its description is `Discordo - a Discord client that runs
in a terminal`. It contains one file: `/usr/bin/discordo`, 26 089 960 bytes,
mode 0755, root/root.

The earlier static `no_voice` package was
`discordo_0.1+git0+8d7e75456d-r0.01_arm64.deb`, 5 324 080 bytes, md5
`112e711ecc764bff78bccde19497225f`, with a 21 139 144-byte static binary; the
seat carried it only until the voice build replaced it (same version, same
recipe revision).

## The binary

```
ELF 64-bit LSB pie executable, ARM aarch64, version 1 (SYSV),
dynamically linked, interpreter /usr/lib/ld-linux-aarch64.so.1,
BuildID[sha1]=90efc83d4a7d476218fc7058ec7e35c6ab351ded,
for GNU/Linux 5.15.0, stripped
```

`readelf -d` on the installed file: `NEEDED` is `libm.so.6`, `libc.so.6`,
`ld-linux-aarch64.so.1`; `FLAGS` is `BIND_NOW`; `FLAGS_1` is `NOW PIE`. The
seat has `libc6 2.43+git0+1c9988e525-r1.0`, `alsa-lib`-provided `libasound2
1.2.15.3-r0.0`, `libpulse0 17.0-r0.0` and `ca-certificates 20260816-r0.0`.

`discordo -version` prints `v0.0.0-dev` (rc 0). `cmd/version.go` reads
`debug.ReadBuildInfo()` and maps `""`/`(devel)` to `v0.0.0-dev`, which is what
a source build without a module version gets. `discordo -h` lists
`-config-path` (default `$HOME/.config/discordo/config.toml`),
`-log-level` (default `info`), `-log-path` (default
`$HOME/.cache/discordo/logs.txt`) and `-version`. Without a controlling
terminal, as over a plain non-pty ssh command, it exits rc 1 with `failed to
init screen: open /dev/tty: no such device or address`.

## The seat

The deb went build host -> local machine -> seat over scp; both hops matched
md5 `c3333229c55c221076d649a3c1079170`. `dpkg -i` over the earlier same-version
package printed `Unpacking discordo (0.1+git0+8d7e75456d-r0.01) over
(0.1+git0+8d7e75456d-r0.01) ... Setting up discordo`, rc 0; `dpkg --audit` was
silent. `df -k /` reported 589 724 kB free before the first install, 569 068 kB
after the static package, and 543 572 kB free after the voice package
(3 561 524 kB used of 4 334 208 kB, 87 %).

### The TUI over an ssh pty

A Python `pty` harness ran as `weston` with a 140x40 terminal,
`TERM=xterm-256color`, `HOME=/home/weston`, a scratch `XDG_CONFIG_HOME` and
`XDG_CACHE_HOME`, and `-log-level debug`. The client stayed alive through the
7 s capture, then quit cleanly on `Ctrl-C` -> `Are you sure you want to
quit?` (No / Yes) -> Tab+Enter, exit 0. The full session produced 14 323 bytes
of terminal output (8 320 bytes up to the pre-quit screen), and VmRSS was
43 524 kB (VmHWM 43 524 kB; the earlier static `no_voice` build measured
23 696 / 23 228 kB). The rendered login frame:

```
Password | QR | Token
Login
Password
Login
^l next tab • A-. toggle help • ^. full help • ^z suspend • ^c quit
```

Its log (`XDG_CACHE_HOME/discordo/logs.txt`) had three lines: the missing
config file falling back to defaults, `failed to init clipboard` (the
clipboard package wants an X11 display; this seat is Wayland-only), and
`failed to retrieve token from keyring` (`org.freedesktop.secrets` service not
provided).

### On the panel

Run as `weston` under the compositor's environment
(`HOME=/home/weston`, `XDG_RUNTIME_DIR=/home/weston`,
`WAYLAND_DISPLAY=wayland-1`, `PIPEWIRE_RUNTIME_DIR=/run/user/1000`,
`PIPEWIRE_CORE=/run/user/1000/pipewire-0`) as
`weston-terminal --shell=/usr/bin/discordo`: the process tree was
`/usr/bin/weston-terminal --shell=/usr/bin/discordo` -> `/usr/bin/discordo`,
and the window titled `discordo` showed the same Password | QR | Token tabs,
Login field and footer. `weston-screenshooter` wrote
`wayland-screenshot-2026-12-30_20-50-57.png`, 648 483 bytes, md5
`d687aad496b562415d92ff682b9245ab` (1920x1080), showing the harness window in
front of the seat's other open discordo windows. On stderr weston-terminal
printed notices about cursor files and unsupported terminal sequences
(`could not load cursor 'dnd-copy'`/`'dnd-none'`, `Unknown CSI escape: p`/
`q`, `Unknown parameter: ?2026` and similar, `Unimplemented windowOp 22`/`2`)
while the login screen drew; they are cosmetic terminal notices, not errors
from Discordo.

### The live session, voice and audio

After the voice build was installed the seat's owner logged in, joined a
voice channel, unmuted, and reported audio working. The process ran
`/usr/bin/discordo` as `weston` with `HOME=/home/weston`,
`WAYLAND_DISPLAY=wayland-1`, `TERM=xterm` and `XDG_RUNTIME_DIR=/home/weston`
(no PulseAudio/PipeWire override in its environment) and still reached
`pipewire-pulse`. The client's log over that session recorded:

- `failed to set token to keyring` (`org.freedesktop.secrets` absent) - the
  token is not persisted, so each restart needs a fresh login or
  `DISCORDO_TOKEN`;
- `mls group created`, `mls proposals processed and committed`
  (`pending_epoch_id=1`), `joined group ... epoch=1` - the DAVE/MLS group
  came up;
- two `failed to load image` entries: an emoji PNG (`png: invalid format:
  invalid checksum`) and an mp4 attachment (`unexpected HTTP status: 415
  Unsupported Media Type`). Neither is on the voice path; they are upstream's
  image/attachment fetches refusing formats it does not decode;
- no voice or audio error lines.

PipeWire 1.6.8 (queried as `weston`) showed both directions during the
session:

| object | what it was |
| --- | --- |
| sinks | 55 `Built-in Audio Digital Stereo (HDMI)` vol 0.40; default 67 `Blackwire C5220 headset (remote control and 3.5mm audio adapter) Analog Stereo` vol 0.40, unmuted |
| sources | default 59 `Blackwire C5220 headset (remote control and 3.5mm audio adapter) Mono` vol 1.00; filter 36 `stereo_micro_dk` (`Stereo Microphone`, link group `combine-source-1114-30`) |
| discordo playback | node 57, `media.name = "miniaudio:0"`, `Stream/Output/Audio`, `node.latency = 256/48000`, `stream.is-live = "true"`, volume 1.00; ports 58 `output_FR` and 72 `output_FL` active -> `Plantronics Blackwire 5220 Seri:playback_FR`/`playback_FL` (sink 67) |
| discordo capture | node 65, `media.name = "miniaudio:1"`, `Stream/Input/Audio`, `node.latency = 480/48000`, `stream.is-live = "true"`, volume 1.00; port 76 `input_MONO` active <- `Plantronics Blackwire 5220 Seri:capture_MONO` (source 59) |

The `wpctl` runs themselves printed PipeWire's RTKit fallback warnings (the
seat has no RTKit service, so PipeWire uses lower realtime priorities); they
are not Discordo messages.

The card inventory explains the hardware: card 0 `STM32MP25DK` exposes one
playback PCM (`00-00: 400b0000.audio-controller-i2s-hifi ... playback 1`) and
no capture PCM, and the ALSA default PCM in `/etc/asound.conf` is `type
pipewire`. With the USB headset attached, card 1 (`Seri`, USB-Audio
`Plantronics Blackwire 5220`) appears with `playback 1 : capture 1`; `aplay`
through the ALSA default to PipeWire opens cleanly (`aplay -D default` of a 1 s
silence finished rc 0, with and without the PipeWire environment variables
set). Discord joins muted by design, so the capture stream is for an unmuted
client. A 0.3 s, 440 Hz, 16-bit stereo tone at 0.15 amplitude, played to the
default sink through `aplay -q -D default`, finished rc 0; the seat's owner
then reported voice working.

The seat reaches Discord over TLS with its own CA bundle: Python 3.14.7's
default `ssl` context opened `discord.com:443` and negotiated `TLSv1.3
TLS_AES_256_GCM_SHA384`. No login token is kept in this record.

## Limits, stated as limits

- No login, channel listing, message or voice session was automated from the
  build side: the login screen, the package and the audio graph were measured
  here, and the live voice run was the seat's owner's. QR login and password
  login were not driven by the build side.
- Clipboard is unavailable on this X11-less seat (logged at startup); the
  token is not stored in a keyring because no `org.freedesktop.secrets`
  service runs. `DISCORDO_TOKEN` or a fresh login is the way in.
- `-version` answers `v0.0.0-dev` for any source build of this commit; no
  release/tag version exists upstream.
- The live voice check was on the seat with a USB headset and was reported by
  the seat's owner; the build side verified the DAVE/MLS group join and the
  active PipeWire playback and capture streams, not the sound itself. The
  onboard STM32MP25 controller has no capture device, so microphone capture
  there needs a source such as the USB headset.
- `no_voice` is no longer used. Running the voice build requires the target C
  compiler (provided by the stack) and at run time one of `libpulse`/`libasound`
  (on this seat, both `libpulse0` and `libasound2` are present); without either
  the audio device open fails at voice join, which this seat did not exercise.
- The emoji PNG (`invalid checksum`) and mp4 attachment (`415 Unsupported
  Media Type`) load errors seen in the live session are left as upstream
  behaviour; they do not affect text or voice and no patch was written for
  them.
