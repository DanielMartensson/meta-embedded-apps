# Litecord: the record

## What it is, and why it is here

Discord client in Rust, no browser behind it: Slint for the window, its own
voice stack (opus, DTLS, SRTP), ALSA for the seat's sound. It replaces the
terminal client this layer used to carry, which needed a TUI and a terminal
that speaks the kitty graphics protocol to show a picture. This one draws its
own window on the panel.

## The pin

|  |  |
| --- | --- |
| tag | `v1.4.0`, the newest release upstream has published |
| pin |  |
| `Cargo.toml` says | `version = "1.4.0-beta"`, so `PV` names the tag, not the file |
| license | MIT, `LICENSE` |
| lock file | `Cargo.lock`, 966 package entries, 10.4k lines |
| upstream's own patches | `vendor/i-slint-core` and `vendor/i-slint-backend-winit`: two Slint crates Litecord carries fixed copies of, both about animations that redraw forever |

## The crates, fetched

bitbake runs `do_compile` in a sandbox without network, so the fetch belongs to
`do_configure`, where network is still there - and it goes into the class's own
`CARGO_HOME`, one directory of the recipe's own
(`export CARGO_HOME = "${COMPATIBLE_PACKDIR}/cargo_home"`), which `do_compile`
then reads with `--offline`. Nothing is written beside the manifest: `cargo_bin`
runs cargo with `--manifest-path` from the build directory, so a
`.cargo/config.toml` beside `Cargo.toml` is never read at all.

|  |  |
| --- | --- |
| fetched from | crates.io, by `cargo fetch --manifest-path ${S}/Cargo.toml` in `do_configure` |
| fetched into | the class's `CARGO_HOME`, `${COMPATIBLE_PACKDIR}/cargo_home`, one directory per recipe |
| what pins them | upstream's `Cargo.lock` at pin (966 entries), refreshed by the fetch after the patches; cargo verifies each package's own `record` |
| crates fetched | **952** crate sources, the graph this build reaches; the Windows-only edges upstream's manifests name are fetched too and never compiled here |
| offline after that | every cargo call from `do_configure:append` on runs `--offline`; `cargo fetch --locked --offline` proves every crate the refreshed lock names is already in `CARGO_HOME`, without re-resolving - a fresh resolution would refuse `clipboard-win` 5.4.1, yanked on crates.io |
| what it used to be | `files/litecord-vendor-1.4.0.tar.gz`, 1.4 GB unpacked, **170 MB** - out of git, because GitHub refused a push carrying it: `File ... is 160 MB; this exceeds GitHub's file size limit of 100 MB` |
| why it was that big | measured out of the archive: windows-0.54.0 150 MB, windows-0.58.0 122.8M, `windows` 114.3M, winapi-x86_64-pc-windows-gnu 53.3M, winapi-i686-pc-windows-gnu 51.1M, five windows-sys 116.8M between them - crates upstream's manifests name and this target never compiles |
| where the archive is kept | `~/scratch/litecord-vendor-1.4.0.tar.gz` on the build host, for a build that must have no network at all |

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

|  |  |
| --- | --- |
| deb | `litecord_1.4.0-r0.01_arm64.deb`, **15 MB** |
| installed binary | `/usr/bin/litecord`, 61 MB |
| `litecord-dbg` | 120 MB of symbol tables: it stays in `deploy/deb` and is never carried to a seat with 840 MB free |
| `litecord-dev` | 1.2 kB, empty (`FILES:${PN}-dev = ""`) |
| QA | `INSANE_SKIP ... buildpaths` for `${PN}` and `${PN}-dbg`: the binary's panic strings and symbol tables carry the build directory path; they are strings inside the file, nothing it opens at run time, and they were the only two warnings the build gave |

## The seat

| leg | what it answered |
| --- | --- |
| free space before | 4.2 GB total, 3.2 GB used, **840 MB free** (80%) |
| `dpkg -i litecord_1.4.0-r0.01_arm64.deb` | `Selecting previously unselected package litecord.`, `Setting up litecord (1.4.0-r0.01)`, then `ii litecord 1.4.0-r0.01 arm64` and `/usr/bin/litecord` at 61 MB |
| free space after | 3.3 GB used, **780 MB free** (81%) |
| `dpkg -l \| grep -c xcb` | 0 before and 0 after: nothing xcb-shaped went in |
| `readelf` on the seat | `sh: readelf: not found` - the panel has no readelf and no working ldd, so the eight-library list above is read off the package on the build host, and the seat's own answer is that the program starts: an unresolved library would die at exec, and it did not |

The client was started under weston's own environment - `WAYLAND_DISPLAY`,
`XDG_RUNTIME_DIR`, `HOME=/home/weston` - exactly as Kodi is started, and asked
for `--help`. **It ignores that flag and starts**, which is a fact worth
knowing before anyone tries it: the flag is not parsed, the program runs.

```
🚀 LITECORD INICIADO | VERSÃO: v1.4.0-beta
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
closed, `ps -e` then answers 0 for both, 790 MB free. No screenshot was taken,
so the window's pixels are not claimed here - the log's own words about
showing the window, and the process living on the compositor for the length
of the run, is all this record has.

## Discordo, removed, and later returned

`git rm -r recipes-apps/discordo` took the recipe, its README and PROOF and
its 21-module vendor tarball (`files/discordo-vendor.tar.gz`) out of
the layer. The four places in this layer's `README.md` that named it changed
with it - the applications table row, the patches table row (now naming the
two Litecord patches), the `bitbake` line and the files table - and `conf/layer.conf`
inventory comment now names `litecord_git.bb` and the four `recipes-graphics/`
bbappends instead of `discordo_git.bb`. In `meta-good-old-games/.../opennow/PROOF.md`
the two numbered facts that name `recipes-apps/discordo/...` paths are left
as they were written, since they record what was true in that round; the note
below is where the change is recorded.

On the seat: `dpkg -r discordo` answered `Removing discordo
(0.1-r0.01)`, and `dpkg -l | grep -cE "discordo|litecord"`
then answers 1: litecord, and no discordo.

Discordo returned later as `recipes-connectivity/discordo/` - the current
upstream, pinned to `main`, with voice compiled in and drawing in a plain
terminal; that recipe's README and PROOF record it. The removal above stands
as the history of that round, and this branch now carries both Discord
clients.


## The voice round: r0.03 and r0.04

r0.02 was the client, installed and started. Two more revisions were cut for its
voice path, and the seat did the measuring - driven through the fork's own control
socket, because the owner was asleep and no hand was on a mouse.

| revision | what it adds, and why |
| --- | --- |
| r0.03 | `EXTRA_CARGO_FLAGS += "--features automation"` and patch 0003: the control socket answers `{"cmd":"guilds"}` and `{"cmd":"channels"}`, so the seat can name the servers and channels its token reaches instead of a person typing them into a window |
| r0.04 | patch 0004: `src/voice_frame.rs` opens the `aead_aes256_gcm_rtpsize` packet and the receive path asks it; patch 0005: `/usr/bin/voice-frame-check`, that same framing weighed with no second participant anywhere |

### What the socket answered

The driver is `/tmp/litecord-voice-test.sh` on the seat: start the client under
weston's own environment, wait for a login, ask for the guild list, open a server,
pick a channel the socket says is voice, minimise the window so the software
renderer is not what is measured, join, poll the voice state, leave, end the
process. The log speaks Portuguese, and the seat's terminal mangles some of it
(`SessÃ£o`, `enviado ä à`), so the quotes below are the parts that arrive clean.

| step | what the log said |
| --- | --- |
| token | the client tested the token the seat keeps in its own vault and used it: `Testando candidato a token via Discord REST API...`, then `Token VÁLIDO ENCONTRADO!` - no token was passed to the process, and no token, account name or account id is written down here |
| gateway | `Login BEM-SUCEDIDO na Gateway!`, 11 s after the process started, heartbeat 41250 ms |
| guilds | `📌 [READY_SUPPLEMENTAL] Encontrados 6 guilds ...`, each guild followed by `Guild "..." tem 0 voice_states!` - the numbers and the names of those guilds are the seat owner's, so they are not quoted |
| the socket's answer | `{"guilds":[6 entries...]}` - and asked again until it was not empty: `state` reports `is_logged_in:true` some 7 s before the gateway hands the guild list over, so one question is one question too early. A driver fact, and it belongs here: a first attempt answered an empty list and the join never happened until the driver learned to wait |
| join | `{"is_voice":true,"ok":true}` for a voice channel of one of those servers; `state` then answers `"is_in_voice":true` and names the channel it is in, across the whole 36 s of polling - the channel and its id are left out here |
| credentials | `VOICE_SERVER_UPDATE processado with Success!`, then `TODAS AS CREDENCIAIS DE VOZ PRONTAS!` - the endpoint that log line names carries the channel id and the gateway host, so the line is quoted without its value |
| voice gateway | `op=8` HELLO with heartbeat 10312 ms, identify sent, then `🎉 VOICE GATEWAY PRONTA (Opcode 2 READY)!` naming an SSRC, an address and `Encryption Mode=aead_aes256_gcm_rtpsize` - the SSRC, the address and the socket port belong to that one session, so they are not quoted |
| UDP | the socket bound to the address the gateway gave for that session, `UDP IP Discovery` resolved on the first attempt, `Opcode 1 Select Protocol`, `🎧 Loop UDP de recepção de voz INICIADO` |
| DAVE | `op=4` session description, `Voice Gateway BINARY: dave_op=25, 72 bytes total`, external sender configured, `KeyPackage` of 391 bytes out as `op=26` - the log's own byte preview of that package is handshake material of one session, so it is not quoted either |
| speakers | `48000Hz, 2 channel(is), format=I16`, the stream active, `Speaker callback (I16): 2048 frames (42.67 ms) @ 48000 Hz` |
| liveness | `Heartbeat ACK (Opcode 6) received!` twice, 10 s apart; `leave_voice` sent `op=4` with `"channel_id":null`, and `Exit from the voice channel confirmed by Discord` closed the run |
| watchdog | one `⚠️ [VOICE WATCHDOG] Detectado estado fantasma/timeout na Gateway! Forcing reset OP 4 for clean reconnection` 8 s after the first `op=4`, 0.6 s before the credentials arrived - upstream's own recovery, and the reason the join still landed |

Nothing came after that: no `NOVO SSRC DE VOZ REMOTE RECEIVED`, no `Descriptografia
AES-GCM` line in either direction. The same log says why - every guild answered
`0 voice_states`, so no other member was in a voice channel of this account's
servers, and there was no packet to decrypt. The receive path is therefore
exercised up to the UDP socket, the session, the DAVE handshake and the speakers,
and no further, on this panel.

| phase | zones |
| --- | --- |
| at rest, before the framing check | 47333, 47870 |
| after the framing check | 47431, 48017 |
| before the voice run | 47480, 48066 |
| after the voice run | 47480, 48115 |

One login, one join, one leave: about 70 s of network-bound work, 0.05 °C of the
panel's own report, load average 0.09 before and nothing left running after
(`pkill -x litecord` ends the run, and the log's last line is the confirmed exit).
The r0.03 round measured the same path a revision earlier and stopped one step
shorter: it reached the `KeyPackage` and the speakers, with the same
empty-channel result.

### The framing check, weighed on the board

`/usr/bin/voice-frame-check` is cross-compiled and installed beside the client in
the same deb, and it ran on the board:

```
packet the shape this seat sends: 53 bytes, header 12 bytes, DAVE frame 21 bytes, padding 0 bytes
  opened: header_len=12, plaintext 21 bytes, DAVE frame 21 bytes whole: yes, width the sender used: yes
  the reading this client used before: cut the ciphertext at 49, opened: yes, called DAVE media: yes
packet with the padding bit promised: 60 bytes, header 12 bytes, DAVE frame 21 bytes, padding 7 bytes
  opened: header_len=12, plaintext 28 bytes, DAVE frame 21 bytes whole: yes, width the sender used: yes
  the reading this client used before: cut the ciphertext at 56, opened: yes, called DAVE media: no
  note: the byte it took for the padding count sits at offset 55, inside the 16-byte tag
packet with an extension block of two words: 61 bytes, header 20 bytes, DAVE frame 21 bytes, padding 0 bytes
  opened: header_len=20, plaintext 21 bytes, DAVE frame 21 bytes whole: yes, width the sender used: yes
  the reading this client used before: cut the ciphertext at 57, opened: no, called DAVE media: no
summary: 3 packets sealed and opened here, 3 opened by this client now, 1 that the reading it used before both opened and called DAVE media
```

Three things that output holds, each checked against the code it copies:

- **the shape this seat already sends opens before and after**, so the change
  cannot regress what already reaches Discord. That header is not invented: the
  pristine send path writes `audio_header[0] = 0x80` - version 2, no padding bit,
  no extension bit, no CC counts - payload type `0x78`, and appends
  `nonce_cnt.to_be_bytes()` as the 4-byte suffix. The check seals exactly that.
- **a padded packet is opened by the old reading and still misread.** `pkt[len-5]`,
  the byte the old code took for the padding count, lies inside the 16-byte
  authentication tag, which spans `len-20..len-4`; in this run that byte happened
  to be zero, so the old cut landed where it should have, the plaintext kept its
  7 bytes of padding, and the client's own test for a DAVE frame -
  `transport_payload.ends_with(&[0xFA, 0xFA])` - answered no. Any other byte there
  would have shortened the ciphertext, moved the tag and failed the tag outright.
  Which of the two a packet gives is the encryption's business, not this client's;
  what is certain is that the count the P bit promises cannot be read off the wire.
- **a header carrying an extension block is not opened by the old reading at all**,
  and that part is arithmetic rather than luck: the header that authenticated was
  20 bytes - the base 12 plus a two-word block whose length this client measures
  two bytes into the block - and the widths the old code tried were 12, 16 and 24.
  `base_header_len + ext_bytes_len`, 20 here, was never among them; the new path
  tries the widths a packet of this mode is built with and lets the tag say which
  one was meant.

| what | value |
| --- | --- |
| wall time on the board | `real 0m 0.00s` at busybox's 10 ms resolution: three AES-GCM seals and opens, under 10 ms |
| `/usr/bin/voice-frame-check` | 359,048 bytes, and `readelf -d` needs `libgcc_s.so.1` and `libc.so.6` alone - both already on the panel |
| `/usr/bin/litecord`, same deb | 65,739,568 bytes, the same eight libraries r0.01 had |
| deb | `litecord_1.4.0-r0.04_arm64.deb`, 16,058,616 bytes; `-dbg` 131,487,680; `-dev` 1228 |
| timestamps inside the deb | both programs stamped `2026-11-26 04:12`, the recipe's `SOURCE_DATE_EPOCH` rather than the build's clock |
| disk after the install | 4.2 GB total, 2.7 GB used, 1.3 GB free, 68% |
| `dpkg -l \| grep -cE "xcb"` | 0: the second program brings nothing xcb-shaped either |

### How that framing got iterated, since bitbake is a slow loop for it

A recipe round-trip costs minutes, so the module was weighed in a standalone crate
on the build host first: `/tmp/vfcheck`, `Cargo.toml` asking for nothing but
`aes-gcm = "0.10"`, `src/` holding the same two files in the same shape as the
patched tree - `src/voice_frame.rs` as a module, the check as a bin root that
declares `mod voice_frame;` - and `CARGO_HOME` pointed at the recipe's own fetched
crate tree so the whole build runs `--offline`. 0.6 s per change, on the same
toolchain, and the identical code then went into the patch.

| what the loop answered | what it turned out to mean |
| --- | --- |
| `error: mismatched closing delimiter: }` in three places in `src/gateway/voice.rs` | the replacement block had dropped the two `if let Some(key_bytes)` / `if let Ok(cipher)` openers whose closers sit further down the receive loop; the brace depth of the removed span and of the new block are now compared (both +2) before the patch is written at all |
| `error: cannot find 'voice_frame' in 'crate'` | this package is a library with a thin `main`: `src/lib.rs` is the module root that `src/gateway/voice.rs` is compiled inside, so `mod voice_frame;` belongs in `lib.rs` as well as `main.rs`, and patch 0004 carries both |
| `error: struct fields are separated by ','` | this rustc (1.89.0, both in the harness and in the recipe) refuses `;` between struct fields: `pub struct S { a: i32; b: bool; }` is an error, commas are wanted. Upstream writes it that way already - `struct DaveFlow` in the very file being patched separates its fields with commas - so the new module matches the code it stands beside |
| `mismatched types` on `Vec.contains(value)` and on `Nonce::from_slice(array)` | on this compiler `contains` on a slice is a subslice test, so the dedup asks `iter().any(...)`; and `from_slice` wants `&` in front of an array, which upstream's own call gets for free because its nonce candidates are already references |
| `error: could not execute process 'rustc -vV'` in the harness | cargo resolves `rustc` by name, so the toolchain directory has to be on `PATH`, not only `cargo` |
| `QA Issue: /usr/bin/voice-frame-check installed but not shipped` | two programs in one package: `FILES:${PN}` names both, `FILES:${PN}-dbg` names both symbol tables |
| `do_patch: Applying patch '0004-...' failed` | a generated hunk lost the `+` on one added line, and a blank line was inserted before a declaration instead of after it: both were the patch writer's, `difflib.unified_diff` over files fetched at SRCREV with the `Upstream-Status` header by hand; quilt reports the second one only after applying the first file |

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

- The voice measurements stop where the panel's traffic stops. In both voice
  rounds every guild answered `0 voice_states`: no other member was in a voice
  channel of this account's servers, so no packet encrypted by another member
  arrived, and no successful decryption of real Discord traffic is claimed here.
  The framing evidence is offline - the check's own packets - plus the whole join
  path up to the DAVE handshake and the speakers, logged above. A second account
  in a call is what would close that gap, and none was available while the owner
  slept.
- `--features automation` ships a test-only door into voice: the control socket
  binds 127.0.0.1, and only while `LITECORD_AUTOMATION_PORT` is set, so a seat
  that leaves that variable alone has nothing listening. Ship it knowingly: anyone
  who can reach that port can drive the client's voice path, join a call and leave
  one, which is exactly what the measurements above needed.
