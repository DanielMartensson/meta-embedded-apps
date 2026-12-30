# Litecord: the record

## What it is, and why it is here

Discord client in Rust, no browser behind it: Slint for the window, its own
voice stack (opus, DTLS, SRTP), ALSA for the seat's sound. It replaces the
terminal client this layer used to carry, which needed a TUI and a terminal
that speaks the kitty graphics protocol to show a picture. This one draws its
own window on the panel.

## The pin

Upstream's newest published release is pinned by tag; `Cargo.toml` declares a
beta version, so `PV` names the tag rather than the file. The license is MIT
(`LICENSE`). Upstream also carries fixed copies of the Slint crates under
`vendor/i-slint-core` and `vendor/i-slint-backend-winit`, both about
animations that redraw forever.

## The crates, fetched

bitbake runs `do_compile` in a sandbox without network, so the fetch belongs to
`do_configure`, where network is still there - and it goes into the class's own
`CARGO_HOME`, one directory of the recipe's own
(`export CARGO_HOME = "${COMPATIBLE_PACKDIR}/cargo_home"`), which `do_compile`
then reads with `--offline`. Nothing is written beside the manifest: `cargo_bin`
runs cargo with `--manifest-path` from the build directory, so a
`.cargo/config.toml` beside `Cargo.toml` is never read at all.

- fetched from crates.io, by `cargo fetch --manifest-path ${S}/Cargo.toml` in
  `do_configure`
- fetched into the class's `CARGO_HOME`, `${COMPATIBLE_PACKDIR}/cargo_home`,
  one directory per recipe
- pinned by upstream's `Cargo.lock` at pin, refreshed by the fetch after the
  patches; cargo verifies each package's own record
- the graph includes the Windows-only edges upstream's manifests name; they are
  fetched too and never compiled here
- every cargo call from `do_configure:append` on runs `--offline`;
  `cargo fetch --locked --offline` proves every crate the refreshed lock names
  is already in `CARGO_HOME`, without re-resolving - a fresh resolution would
  refuse the pinned `clipboard-win` version, which crates.io has yanked
- it used to be `files/litecord-vendor.tar.gz`, unpacked beside the tree and
  kept out of git because GitHub refused a push carrying it; most of the
  archive was Windows crates (`windows`, `winapi`, `windows-sys` families) that
  upstream's manifests name and this target never compiles. The archive is kept
  at `~/scratch/litecord-vendor.tar.gz` on the build host, for a build that
  must have no network at all

Every cargo call in the recipe runs `--offline`, so the fetched tree covering
the patched graph is proved rather than assumed: `cargo fetch --locked --offline`
fails at once if a crate the refreshed lock names is not already in
`CARGO_HOME`. It deliberately does not regenerate the lock: a fresh resolution
refuses the pinned `clipboard-win` version that copypasta asks for, because
crates.io has yanked it.

## The answers the build gave

**`error: no matching package named aes-gcm found, location searched: crates.io
index`.** The source replacement was in a `.cargo/config.toml` beside
`Cargo.toml` and cargo never read it: `cargo_bin` invokes cargo with
`--manifest-path`, from the build directory, and cargo discovers that config
from the directory it is *run in*. The config that is always read is the one
under `CARGO_HOME`, which this class moves into the task's own directory - and
that is also why the crates are fetched there now, rather than from a tarball
unpacked beside the tree.

**All vendored crates compiled, then `rust-lld: error: unable to find library
-lxcb`.** The X11 patch takes winit's X11 back end out: Litecord's own `winit`
line becomes `default-features = false` with the wayland features (`rwh_06`,
`wayland`, `wayland-dlopen`, `wayland-csd-adwaita`). The wayland half of winit
needed no C library at all - `wayland-client` and `xkbcommon` are in the lock
as Rust crates that speak the socket protocol themselves - and that part of
the first guess was right.

**`libxcb was skipped: missing required distro feature 'x11'`, and with libxcb
made available by hand the next answer was a missing xdo library.** This seat
has no X11: not in `DISTRO_FEATURES`, so oe-core skips every xorg-lib recipe,
and nothing in the collection has a recipe for libxdo. A
`DISTRO_FEATURES:append:pn-libxcb` written in this layer's `conf/layer.conf`
did not move the gate - `bitbake -e libxcb` still answered "skipped" - so the
gate is opened in `.bbappend` files instead, where it is set:
`REQUIRED_DISTRO_FEATURES = ""` for libxcb, xorgproto, libxau and libxdmcp only.

**`error: unresolved import self::platform` in `muda`.** Switching
tray-icon's features off (the X11 patch's first attempt) does not work: `muda`
is the crate behind tray-icon, and its `platform_impl/mod.rs` gates its only
Linux back ends on `feature = "gtk"` and `feature = "libxdo"`, so with both off
there is no `platform` module at all. Hence the tray patch removes the crate
instead: `tray-icon` out of `Cargo.toml`, `src/utils/tray.rs` rewritten as the
calls the rest of the program makes (`update_tray_tooltip` takes the string and
drops it, `SystemTrayManager::setup` answers that there is nothing to set up),
and the `MenuEvent`/`TrayIconEvent` handler blocks in `main.rs` taken out.
`cargo tree --invert --package x11` then answers "did not match any packages":
the crate that linked libxdo is gone, not left dangling.

With the X11 and tray patches applied the link asks for xcb alone, and gets it:
`slint`'s own `backend-winit` feature turns `i-slint-backend-winit/x11` back
on, and that half of the feature set cannot be switched off from Litecord's
manifest without giving up slint's defaults along with it. One library carried
is cheaper than a disabled renderer - and, measured below, the binary never
asks for it.

Successive builds worked through those failures: first the unread cargo
config, then missing xcb, then the distro-feature gate and missing xdo, then
muda's missing platform module, then confirmation that removing the tray
dropped xdo while xcb remained. The final build was clean, with no errors or
warnings.

## What each build dependency answers, read off the fetched tree

| name in `DEPENDS` | which crates asked | where that came from |
| --- | --- | --- |
| `openssl` | `openssl`, `native-tls` | `reqwest` and `tokio-tungstenite` both select `native-tls` |
| `alsa-lib` | `alsa`, `alsa-sys` | `cpal`, the microphone and speakers |
| `gtk+3` | `gtk` | Litecord's own `[target.'cfg(target_os = "linux")'.dependencies]` block |
| `cairo`, `pango`, `fontconfig` | `cairo-rs`, `cairo-sys-rs`, `pango` | the `cameras` crate, upstream's camera capture path, and Slint's text shaping |
| `libxcb` | the link line, not a crate | the X11 half of Slint's winit back end, which `slint`'s `backend-winit` feature turns on |
| `pkgconfig-native` | the `pkg-config` crate | present in the lock; the class also adds it |

## The runtime list, measured rather than guessed

`readelf -d` of `/usr/bin/litecord` on the seat names only the C and C++
runtime, fontconfig, ALSA, OpenSSL, libm and libgcc, and each of those answers
from `/lib/` on the panel already, before anything was installed. So
`RDEPENDS` names `openssl alsa-lib fontconfig libstdc++ libgcc` and nothing
else:

- no gtk, no gdk, no cairo, no pango, even though their crates compiled and
  their pkg-config probes ran: this collection's `-Wl,--as-needed` drops a
  library nothing in the binary references;
- no xcb either, which is the notable one - the link line asked for `-lxcb`,
  the installed binary does not, `libxcb` therefore stays a build-only
  dependency, and no xcb package is installed on the seat before or after
  litecord is installed.

The deb carries `/usr/bin/litecord`; the debug package with symbol tables stays
in `deploy/deb` and is never carried to the seat; the development package is
empty (`FILES:${PN}-dev = ""`). Packaging skips buildpaths QA for `${PN}` and
`${PN}-dbg` because the binary's panic strings and symbol tables carry the
build directory path; those are strings inside the file, nothing it opens at
run time, and they were the only warnings the build gave.

## The seat

`dpkg -i` installed the package cleanly over the earlier one; `dpkg` listed
litecord installed and `/usr/bin/litecord` in place.
`dpkg --audit` stayed silent, and no xcb package went in. The seat has no
`readelf` and no working `ldd`, so the library list was read off the package on
the build host; the seat's own answer is that the program starts - an
unresolved library would die at exec, and it did not.

The client was started under weston's own environment - `WAYLAND_DISPLAY`,
`XDG_RUNTIME_DIR`, `HOME=/home/weston` - exactly as Kodi is started, and asked
for `--help`. It ignores that flag and starts, which is a fact worth knowing
before anyone tries it: the flag is not parsed, the program runs. The
Portuguese startup log reports the Slint window starting with renderer
`winit-software`, the audio effects engine starting through CPAL, the H.264
decoder thread starting, no saved token found so a QR-code login session
begins, and the keybind listener starting. The settings portal call then timed
out.

Those lines answer several things, and each changes an assumption:

- **no token is needed to get to Discord.** The client has no token saved on
  disk and starts its own QR-code login (Discord Remote Auth), so the
  `--token` path in README is one way in, not the only way: the window shows a
  QR to scan. What is still unproven is what happens after the QR is scanned
  by something else - no login, channel list or voice chat is claimed here.
- **the renderer is `winit-software`:** Slint's software renderer, CPU-drawn.
  That is why the binary links no GL, no EGL and no GL ES library, and it is a
  limit on this panel: Litecord's own window is drawn in software, unlike
  Kodi's film, which arrives as pictures from the board's `v4l2slh264dec`.
- **it has its own H.264 decoder thread** for chat video, in process. So the
  seat carries two H.264 decoders: the board's, which Kodi feeds the panel, and
  this one, which decodes into a Slint texture. Nothing here measured what the
  second one asks of the panel.

The `color-scheme` errors are the seat's: the client asks dbus'
`org.freedesktop.Settings` portal for the colour scheme twice, and the panel
runs no settings portal service, so both calls time out and the client carries
on. The `zbus` lines around them show dbus itself is reached - the per-user
dbus runtime directory is there - it is only the portal that answers nothing.

The run was ended at the seat's owner's request: both litecord and Kodi were
closed and nothing of either was left running. No screenshot was taken, so the
window's pixels are not claimed here - the log's own words about showing the
window, and the process living on the compositor for the length of the run, is
all this record has.

## Discordo, removed, and later returned

`git rm -r recipes-apps/discordo` took the recipe, its README and PROOF and its
vendor tarball (`files/discordo-vendor.tar.gz`) out of the layer. The places in
this layer's `README.md` that named it changed with it - the applications table
row, the patches table row, the `bitbake` line and the files table - and
`conf/layer.conf`'s inventory comment now names `litecord_git.bb` and the
`recipes-graphics/` bbappends instead of `discordo_git.bb`. In
`meta-good-old-games/.../opennow/PROOF.md` the facts that name
`recipes-apps/discordo/...` paths are left as they were written, since they
record what was true in that round; the note here is where the change is
recorded.

On the seat `dpkg -r discordo` removed it, and only litecord remained installed.

Discordo returned later as `recipes-connectivity/discordo/` - the current
upstream, pinned to `main`, with voice compiled in and drawing in a plain
terminal; that recipe's README and PROOF record it. The removal above stands as
the history of that round, and this branch now carries both Discord clients.

## The voice round

Later revisions were cut for the voice path, and the seat did the measuring -
driven through the fork's own control socket, because the owner was asleep and
no hand was on a mouse.

- the automation feature (`EXTRA_CARGO_FLAGS += "--features automation"`) and
  the servers-and-channels patch let the control socket answer
  `{"cmd":"guilds"}` and `{"cmd":"channels"}`, so the seat can name the servers
  and channels its token reaches instead of a person typing them into a window
- the voice-frame patch makes `src/voice_frame.rs` open the
  `aead_aes256_gcm_rtpsize` packet and the receive path asks it; the
  framing-check patch adds `/usr/bin/voice-frame-check`, weighing that same
  framing with no second participant anywhere

### What the socket answered

The driver is `/tmp/litecord-voice-test.sh` on the seat: start the client under
weston's own environment, wait for a login, ask for the guild list, open a
server, pick a channel the socket says is voice, minimise the window so the
software renderer is not what is measured, join, poll the voice state, leave,
end the process. The log speaks Portuguese, and the seat's terminal mangles
some of it (`SessÃ£o`, `enviado ä à`), so the quotes below are the parts that
arrive clean.

- token: the client tested the token the seat keeps in its own vault and used
  it (`Testando candidato a token via Discord REST API...`, then `Token VÁLIDO
  ENCONTRADO!`) - no token was passed to the process, and no token, account
  name or account id is written down here
- gateway: `Login BEM-SUCEDIDO na Gateway!` logged shortly after the process
  started
- guilds: the ready supplement reported the guilds, each followed by a line
  saying it has no voice states - the numbers and names of those guilds are the
  seat owner's, so they are not quoted
- the socket's answer: a `guilds` list - and asked again until it was not
  empty: `state` reports `is_logged_in:true` before the gateway hands the guild
  list over, so one question is one question too early. A driver fact, and it
  belongs here: a first attempt answered an empty list and the join never
  happened until the driver learned to wait
- join: `{"is_voice":true,"ok":true}` for a voice channel; `state` then answers
  `"is_in_voice":true` and names the channel it is in, across the whole
  polling period - the channel and its id are left out here
- credentials: `VOICE_SERVER_UPDATE processado with Success!`, then `TODAS AS
  CREDENCIAIS DE VOZ PRONTAS!` - the endpoint line names the channel id and the
  gateway host, so the line is quoted without its value
- voice gateway: the HELLO arrived, identify was sent, then a READY line
  (`VOICE GATEWAY PRONTA`) came back naming an SSRC, an address and
  `Encryption Mode=aead_aes256_gcm_rtpsize` - those session details are not
  quoted
- UDP: the socket bound to the address the gateway gave for that session, `UDP
  IP Discovery` resolved on the first attempt, `Select Protocol` was sent, and
  `Loop UDP de recepção de voz INICIADO`
- DAVE: session description, `Voice Gateway BINARY` DAVE op, external sender
  configured, `KeyPackage` sent - the log's own preview of that package is
  handshake material of one session, so it is not quoted either
- speakers: the speaker stream opened and callbacks ran
- liveness: heartbeat ACKs arrived; `leave_voice` sent a null channel, and
  `Exit from the voice channel confirmed by Discord` closed the run
- watchdog: the voice watchdog detected a phantom/timeout gateway state and
  forced a reset for clean reconnection shortly after the first session
  description, before the credentials arrived - upstream's own recovery, and
  the reason the join still landed

Nothing came after that: no remote voice SSRC line, no AES-GCM decryption line
in either direction. The same log says why - every guild reported no voice
states, so no other member was in a voice channel of this account's servers,
and there was no packet to decrypt. The receive path is therefore exercised up
to the UDP socket, the session, the DAVE handshake and the speakers, and no
further, on this panel.

A login, a join and a leave ran cleanly, and nothing was left running after
(`pkill -x litecord` ends the run, and the log's last line is the confirmed
exit). The earlier voice round measured the same path and stopped one step
shorter: it reached the `KeyPackage` and the speakers, with the same
empty-channel result.

### The framing check, weighed on the board

`/usr/bin/voice-frame-check` is cross-compiled and installed beside the client
in the same deb, and it ran on the board. It seals the packet shapes this
client has to handle and opens them with the current reading and with the
reading this client used before.

- **the shape this seat already sends opens before and after**, so the change
  cannot regress what already reaches Discord. That header is not invented: the
  pristine send path writes a plain RTP header - version fixed by the mode, no
  padding bit, no extension bit, no CSRC counts, payload type for Opus - and
  appends the nonce counter as a suffix. The check seals exactly that.
- **a padded packet is opened by the old reading and still misread.** The byte
  the old code took for the padding count lies inside the authentication tag;
  in this run that byte happened to be zero, so the old cut landed where it
  should have, the plaintext kept its padding, and the client's own test for a
  DAVE frame trailer answered no. Any other byte there would have shortened
  the ciphertext, moved the tag and failed the tag outright. Which of the two a
  packet gives is the encryption's business, not this client's; what is certain
  is that the count the P bit promises cannot be read off the wire.
- **a header carrying an extension block is not opened by the old reading at
  all**, and that part is arithmetic rather than luck: the header that
  authenticated had the base length plus an extension block whose length this
  client measures inside the block, and the widths the old code tried did not
  include it. The new path tries the widths a packet of this mode is built
  with and lets the tag say which one was meant.

`voice-frame-check` links only `libgcc_s` and `libc`, both already
on the panel, and it ran almost instantly. The deb also carries
`/usr/bin/litecord` with the same libraries as before, and brings nothing
xcb-shaped. Both programs in the deb are stamped with the recipe's
`SOURCE_DATE_EPOCH` rather than the build's clock. The install succeeded,
and no xcb package appeared.

### How that framing got iterated, since bitbake is a slow loop for it

A recipe round-trip is slow, so the module was weighed in a standalone
crate on the build host first: `/tmp/vfcheck`, `Cargo.toml` asking for nothing
but `aes-gcm`, `src/` holding the same files in the same shape as the
patched tree - `src/voice_frame.rs` as a module, the check as a bin root that
declares `mod voice_frame;` - and `CARGO_HOME` pointed at the recipe's own
fetched crate tree so the whole build runs `--offline`. Changes built quickly
on the same toolchain, and the identical code then went into the patch.

- `error: mismatched closing delimiter: }` in `src/gateway/voice.rs`: the
  replacement block had dropped the openers whose closers sit further down the
  receive loop; the brace depth of the removed span and of the new block are now
  compared before the patch is written at all
- `error: cannot find 'voice_frame' in 'crate'`: this package is a library
  with a thin `main`: `src/lib.rs` is the module root that
  `src/gateway/voice.rs` is compiled inside, so `mod voice_frame;` belongs in
  `lib.rs` as well as `main.rs`, and the voice-frame patch carries both
- `error: struct fields are separated by ','`: this rustc refuses `;` between
  struct fields, commas are wanted. Upstream writes it that way already -
  `struct DaveFlow` in the very file being patched separates its fields with
  commas - so the new module matches the code it stands beside
- `mismatched types` on `Vec.contains(value)` and on `Nonce::from_slice(array)`:
  on this compiler `contains` on a slice is a subslice test, so the dedup asks
  `iter().any(...)`; and `from_slice` wants `&` in front of an array, which
  upstream's own call gets for free because its nonce candidates are already
  references
- `error: could not execute process 'rustc -vV'` in the harness: cargo resolves
  `rustc` by name, so the toolchain directory has to be on `PATH`, not only
  `cargo`
- `QA Issue: /usr/bin/voice-frame-check installed but not shipped`: both
  programs in one package; `FILES:${PN}` names both, `FILES:${PN}-dbg` names
  both symbol tables
- `do_patch: Applying patch ... failed`: a generated hunk lost the `+` on one
  added line, and a blank line was inserted before a declaration instead of
  after it: both were the patch writer's, `difflib.unified_diff` over files
  fetched at SRCREV with the `Upstream-Status` header by hand; quilt reports the
  second one only after applying the first file

## Limits, stated as limits

- The seat has no Discord token, no keyring service and no D-Bus secrets
  service. Measured from that starting point: the client, finding no token on
  disk, starts its own QR-code login (Discord Remote Auth) and draws the QR in
  its window rather than printing anything a terminal could use. That path
  proves the binary installs, resolves its libraries, and says what it says
  when asked to run; it does not prove a completed QR login, a channel list, a
  voice chat or a picture in a chat window.
- `tray-icon` is gone (the tray patch), so the system-tray menu - "show
  Litecord" and "quit" in an X11 task bar - does not exist here. The window is
  minimised and restored by Litecord's own window code and closed from the
  window itself; the tray listener thread stays parked because nothing sends to
  it.
- `x11rb`, one of Litecord's own Linux dependencies, is compiled in and talks
  X11 at run time; on this seat there is no `DISPLAY` for it to talk to, so
  what those native-decoration calls do here is recorded from the run's log,
  not assumed.
- The `cameras`, NVENC and AMD-AMF paths are why GTK, cairo and pango are in
  `DEPENDS` at all. `--bin litecord` keeps upstream's driver-probe targets
  (`test_nvenc`, `test_ffmpeg_nvenc`, `test_amd_amf_pipeline`,
  `test_amd_sender`, `test_wmf`) out of the build; the client still carries
  their code.
- The `.bbappend` files in this layer clear the x11 distro-feature gate for
  libxcb and the recipes it needs. That is a build-time exception and nothing
  more: `x11` stays out of `DISTRO_FEATURES`, and no X server, window manager
  or X11 library enters the image.
- The voice measurements stop where the panel's traffic stops. In both voice
  rounds every guild reported no voice states: no other member was in a voice
  channel of this account's servers, so no packet encrypted by another member
  arrived, and no successful decryption of real Discord traffic is claimed
  here. The framing evidence is offline - the check's own packets - plus the
  whole join path up to the DAVE handshake and the speakers, logged above. A
  second account in a call is what would close that gap, and none was available
  while the owner slept.
- `--features automation` ships a test-only door into voice: the control socket
  binds loopback, and only while `LITECORD_AUTOMATION_PORT` is set, so a seat
  that leaves that variable alone has nothing listening. Ship it knowingly:
  anyone who can reach that port can drive the client's voice path, join a call
  and leave one, which is exactly what the measurements above needed.
