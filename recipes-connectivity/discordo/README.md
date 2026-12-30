# Discordo - the Discord client that runs in a terminal

## Load it

```
bitbake discordo
```

`discordo_0.1+git0+8d7e75456d-r0.01_arm64.deb` lands in `tmp/deploy/deb/cortexa35/`,
next to a `-dbg` package that stays on the build host and a small `-dev`. One deb
is all the seat needs from this recipe: `/usr/bin/discordo`, a PIE binary
dynamically linked against libc and libm, with the voice path compiled in. The
Opus codec is pure Go; the audio device side (malgo/miniaudio) is cgo and loads
libpulse or libasound with `dlopen` at run time, so the recipe depends on
`alsa-lib` (the seat package `libasound2` provides it) and the seat also
carries `libpulse0`. Its other runtime dependencies, `ca-certificates` and
libc6, are on the seat too.

Upstream publishes no tags and no releases, so the recipe pins the tip of
`main` at the time of writing. The `go.sum` modules are fetched once in
`do_configure`, where bitbake still has network, into a `GOMODCACHE` of the
recipe's own; `do_compile` runs with `GOPROXY=off` and `-mod=readonly`, so a
missing module fails there at once. `go.mod` asks for Go 1.27.0 and the stack
carries Go 1.26.8, so the recipe builds with this layer's `go-1.27.5-host.bb`
(`recipes-devtools/go/`), which stages the official host toolchain under
`tmp/` and installs nothing into a sysroot or image; Go cross-compiles for
`linux/arm64` from there, with the target C compiler for the cgo half.

The host cannot reach the seat, so a deb goes host -> here -> seat, one hop at
a time, and each hop is checked against the same md5:

```
scp -i ~/.ssh/seat-key ubuntu@192.168.1.x:'.../cortexa35/discordo_*.deb' ./
scp discordo_0.1+git0+8d7e75456d-r0.01_arm64.deb root@192.168.1.x:/tmp/
ssh root@192.168.1.x 'dpkg -i /tmp/discordo_0.1+git0+8d7e75456d-r0.01_arm64.deb'
```

## Use it

```
discordo                        # the login screen: Password | QR | Token tabs
discordo -log-level debug       # same, with debug logging
discordo -config-path <file>    # use another config file
discordo -log-path <file>       # write the log somewhere else
discordo -version               # built from source: answers v0.0.0-dev
DISCORDO_TOKEN=<token> discordo # supply a token and skip the login screen
```

Started with no token in the environment or keyring the client shows the login
screen; nothing on the seat completes that login for you. On the login screen
`Ctrl+L` cycles Password -> QR -> Token and `Ctrl+H` goes back. `DISCORDO_TOKEN`
in the environment supplies a token directly, skipping the login screen. After
a login the client tries to store the token in the keyring; the seat has no
`org.freedesktop.secrets` service, so the log reports `failed to retrieve token
from keyring` and `failed to set token to keyring`, and the token is not saved
across restarts.

Config defaults to `$XDG_CONFIG_HOME/discordo/config.toml` (or
`$HOME/.config/discordo/config.toml`), logs to `$XDG_CACHE_HOME/discordo/logs.txt`
(or `$HOME/.cache/discordo/logs.txt`). A missing config file is not an error:
the log notes the fallback and the defaults are used.

For the panel, `weston-terminal --shell=/usr/bin/discordo` starts it in a normal
Wayland terminal window; over ssh a pty is enough. `tcell` opens `/dev/tty`, so
a plain pipe with no terminal attached exits with `failed to init screen: open
/dev/tty: no such device or address`.

## Keys

These are the default keybinds; `Ctrl+.` shows the full list, and they can be
changed in `config.toml`.

Login screen:

```
Ctrl+L  next tab (Password -> QR -> Token)
Ctrl+H  previous tab
```

Global:

```
Ctrl+.  show or hide the full keybind help
Alt+.   show or hide the compact help bar
Ctrl+C  quit (asks to confirm)
Ctrl+Z  suspend the client
Ctrl+D  log out
Ctrl+K  open the channels picker
Alt+G   show or hide the guilds tree
Alt+M   show or hide the members tree
Ctrl+G  focus the guilds tree
Ctrl+Y  focus the members tree
Ctrl+T  focus the messages list
Ctrl+I  focus the composer
Ctrl+H  focus the previous pane
Ctrl+L  focus the next pane
```

Messages (when the messages list has focus):

```
Up/k     select the previous message
Down/j   select the next message
Home/g   first message
End/G    last message
R        reply to the selected message
r        reply and mention its author
s        select the message it replies to
e        edit your selected message
d        delete the selected message (asks to confirm)
a        add a reaction
o        open an attachment
O        open an attachment or link in the browser
p        play or pause a voice message
y/u/i    copy text / URL / message ID (needs a clipboard)
Esc      cancel a reply or edit
```

Composer:

```
Enter        send
Shift+Enter  new line
Up           edit your last message when the composer is empty
Esc          cancel a reply
Tab          complete a username mention
Ctrl+E       open the message in an external editor
Ctrl+\       open the file picker for an attachment
Ctrl+U       undo
```

## Voice

Discordo joins a voice channel muted by default. Once in a channel the client
opens a playback stream on the default PipeWire sink, and unmuting opens a
capture stream on the default source.

```
Alt+V   toggle mute / unmute
Alt+D   toggle deafen
Alt+L   leave the voice channel
v       join or leave the highlighted voice channel in the guilds tree
> / <   turn the highlighted voice member up / down in the guilds tree
0       mute or unmute the highlighted voice member in the guilds tree
```

On this board the onboard STM32MP25 audio controller has playback only; a USB
headset adds both playback and capture. The seat's `/etc/asound.conf` pins the
ALSA default PCM to PipeWire, and weston's session environment carries
`PIPEWIRE_RUNTIME_DIR` and `PIPEWIRE_CORE`; the seat's `libpulse0` socket is at
`/run/user/1000/pulse/native`. If a shell was started without those, add them
as `PIPEWIRE_RUNTIME_DIR=/run/user/1000 PIPEWIRE_CORE=/run/user/1000/pipewire-0`
(or `PULSE_SERVER=unix:/run/user/1000/pulse/native` for the PulseAudio
backend). PROOF.md records the seat's audio graph and the stream measurements.

## Limits on this seat

- The clipboard package upstream pulls in talks X11; this seat has no X server,
  so startup logs `failed to init clipboard` and the client carries on without
  a system clipboard.
- There is no keyring service (`org.freedesktop.secrets`), so tokens cannot be
  stored or read from a keyring; see above.
- Voice is compiled in, and the seat's owner reported audio working in a voice
  channel with the USB headset as the default sink; the onboard audio
  controller itself has no capture device, so microphone capture needs a source
  such as that headset.
- `-version` answers `v0.0.0-dev` because a source build has no module version
  stamp; that is upstream's own fallback, not a build failure.

## What came back

The old `recipes-apps/discordo/` - also a Go terminal client, then MIT and
pinned to a 2024 commit that fitted the stack's older Go - was removed from
this branch when Litecord arrived. This recipe brings the same upstream back
today: now GPL-3.0-only, pinned to `main`, built with the host Go toolchain,
with voice compiled in and drawing in a plain terminal. Litecord remains the
seat's window client; Discordo sits beside it as the terminal client.

## Files

```
discordo_git.bb   the recipe: the commit pin, the host Go toolchain, go mod download in do_configure, the cgo voice build
README.md         this file: load, use, keys, voice, limits
PROOF.md          the pin, the toolchain, the module fetch, the build's answers, the seat run, the audio graph
```
