# Discordo: the record

## What it is, and why it is here

Discordo is a Discord client that runs inside a terminal: a Go TUI on
tview/tcell, with arikawa for the gateway and REST sides and a DAVE/MLS voice
path. This layer carried an older Discordo recipe once, removed it when
Litecord arrived, and now carries it again as `recipes-connectivity/discordo/`
beside Litecord. Upstream has relicensed to GPL-3.0-only and now asks for a
newer Go; the recipe builds the current tip of `main` with the voice path
compiled in and draws on the seat's panel through `weston-terminal`.

## The pin

Upstream publishes no tags and no releases, so the recipe pins the tip of
`main` at the time of writing. The license is GPL-3.0-only, and its checksum
is recorded in the recipe as for every other recipe here. The Go modules the
module graph names are fetched in `do_configure`, the only task allowed to
reach the network, and verified into a cache of the recipe's own. `do_compile`
reads that cache with the module proxy off and a read-only module flag, so a
missing module fails at once.

## The Go toolchain

The stack's openembedded-core carries only an older Go; with that Go the
module's `go` line is refused before anything compiles. The layer therefore
carries a host Go recipe under `recipes-devtools/go/`:

- it stages the official host Go release under the build temporary directory
  and installs nothing into a sysroot or an image;
- its install is ordered before both configure and compile in the discordo
  recipe, because a plain dependency only orders configure;
- Go cross-compiles the board binary and uses the target C compiler for the
  cgo voice path.

## Voice: why the first build had none, and what changed

The first recipe copied upstream's `no_voice` tag to produce a pure-Go static
binary. That build was clean and ran, but its voice session is a stub: joining
returns `built without voice (build tag: no_voice)`, so voice cannot work in
that package.

The recipe no longer passes `no_voice`. Voice needs the C side (miniaudio
through malgo; the Opus codec is pure Go), so the recipe enables cgo, passes
the stack's C compiler and hardening flags, keeps a position-independent
executable, and adds `alsa-lib` to the runtime dependencies beside
`ca-certificates`. Upstream asks for a C compiler at build time and PulseAudio
or ALSA at run time; miniaudio loads those libraries at run time, so neither
is linked directly into the binary. The built binary no longer contains the
`built without voice` stub text and carries the library names it will look
for.

## The build, its errors, and the final run

`bitbake discordo` finished cleanly with no warnings or errors. The errors on
the way, each fixed:

- The first build passed linker strip flags itself, and packaging failed with
  `QA Issue: File '/usr/bin/discordo' from discordo was already stripped, this
  will prevent future debugging! [already-stripped]`; the flags were dropped
  and the packaging step strips and splits debug info as for every other
  recipe here.
- Cleaning the work directory failed with `rm: cannot remove 'gomodcache/...':
  Permission denied` because Go's module cache is read-only by design; the
  compile step makes the cache writable again before leaving.
- The voice build named `libasound2` in runtime dependencies and failed with
  `ERROR: Nothing RPROVIDES 'libasound2'`; that is the seat's package name, not
  the OpenEmbedded recipe package. The dependency now names `alsa-lib`, which
  the seat's `libasound2` provides.

The final package installs cleanly on the seat and contains `/usr/bin/discordo`.
The debug package stays on the build host; the development package is empty.

## The binary

The installed file is a stripped, position-independent ARM executable linked
against libc and libm (and the dynamic loader), with the cgo voice path built
in. The package only asks for libc, `alsa-lib` and `ca-certificates`, all
present on the seat. `discordo -version` prints a development placeholder for
a source build (`cmd/version.go` maps an empty module version to it), and
`discordo -h` lists the config path, log level, log path and version flags.
Without a controlling terminal, as over a plain non-pty ssh command, it exits
with `failed to init screen: open /dev/tty: no such device or address`.

## The seat

The package went through the local machine to the seat with matching copies at
each hop, installed with `dpkg -i` over the earlier static package, and
`dpkg --audit` stayed silent.

### The TUI over an ssh pty

A pty harness ran as `weston` in a wide terminal with `TERM`, `HOME` and
scratch `XDG_CONFIG_HOME`/`XDG_CACHE_HOME` set and debug logging on. The client
stayed alive through the capture, drew the login screen, then quit cleanly on
`Ctrl-C` after the confirmation dialog. The rendered screen showed the
`Password | QR | Token` tabs, the Login heading, Password field, Login button
and the footer with the tab, help, suspend and quit hints. Its log showed the
missing config file falling back to defaults, `failed to init clipboard` (the
clipboard package wants an X11 display and this seat is Wayland-only), and
`failed to retrieve token from keyring` (`org.freedesktop.secrets` is not
provided).

### On the panel

Run as `weston` under the compositor's environment as
`weston-terminal --shell=/usr/bin/discordo`: the terminal started Discordo
and the window titled `discordo` showed the same tabs, Login field and footer.
A screenshot of the panel shows that window in front of the seat's other open
Discordo windows. On stderr weston-terminal printed notices about missing
cursor files and unsupported terminal sequences while the login screen drew;
they are cosmetic terminal notices, not errors from Discordo.

### The live session, voice and audio

After the voice build was installed the seat's owner logged in, joined a voice
channel, unmuted, and reported audio working. The client ran as `weston` with
the session environment and reached the seat's PulseAudio interface on
PipeWire. Its log showed:

- `failed to set token to keyring` (`org.freedesktop.secrets` absent), so the
  token is not persisted and each restart needs a fresh login or
  `DISCORDO_TOKEN`;
- the DAVE/MLS group created, its proposals processed and committed, and the
  client joined the group;
- two `failed to load image` entries: an emoji PNG with `png: invalid format:
  invalid checksum` and an mp4 attachment that Discord's server refused as an
  unsupported media type. Neither is on the voice path; they are upstream's
  image and attachment fetches refusing formats it does not decode;
- no voice or audio error lines.

PipeWire showed both directions during the session: the default sink was the
USB headset, with the onboard HDMI sink beside it; the default source was the
headset's mono input, with the seat's stereo microphone filter beside it.
Discordo had a live playback stream on the headset and, after unmuting, a live
capture stream from the headset's source. `wpctl` also printed PipeWire's own
RTKit fallback warnings because the seat runs no RTKit service; they are not
Discordo messages.

The card inventory explains the hardware: the onboard STM32MP25 controller
exposes playback only and no capture PCM; the USB headset adds playback and
capture. The ALSA default in `/etc/asound.conf` goes through PipeWire, and
`aplay` through that default opens cleanly. Discordo joins muted by design, so
its capture stream appears when the client is unmuted. A short test tone
played to the default sink without error, and the seat's owner then reported
voice working.

The seat reaches Discord over TLS with its own CA bundle: Python's default
`ssl` context opened a TLS connection to `discord.com`. No login token is kept
in this record.

## Limits, stated as limits

- No login, channel listing, message or voice session was automated from the
  build side: the login screen, the package and the audio graph were measured
  here, and the live voice run was the seat's owner's. QR and password login
  were not driven by the build side.
- Clipboard is unavailable on this X11-less seat (logged at startup), so keys
  that copy text need a working clipboard elsewhere; the token is not stored
  in a keyring because no `org.freedesktop.secrets` service runs.
  `DISCORDO_TOKEN` or a fresh login is the way in.
- `-version` answers with a development placeholder for any source build of
  this commit; no release or tag version exists upstream.
- The live voice check was on the seat with a USB headset and was reported by
  the seat's owner; the build side verified the DAVE/MLS group join and the
  active PipeWire playback and capture streams, not the sound itself. The
  onboard STM32MP25 controller has no capture device, so microphone capture
  there needs a source such as the USB headset.
- `no_voice` is no longer used. Running the voice build needs the target C
  compiler (provided by the stack) and PulseAudio or ALSA at run time (the
  seat carries both); without either, opening the audio device at voice join
  fails, which this seat did not exercise.
- The emoji PNG checksum error and the mp4 unsupported-media error seen in the
  live session are left as upstream behaviour; they do not affect text or
  voice and no patch was written for them.
