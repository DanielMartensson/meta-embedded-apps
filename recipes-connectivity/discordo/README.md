# Discordo - the Discord client that runs in a terminal

## Load it

```
bitbake discordo
```

The package lands in the deploy directory next to a debug package that stays on
the build host and a small development package. One package is all the seat
needs: `/usr/bin/discordo`, a PIE binary linked against libc and libm, with the
voice path compiled in. The Opus codec is pure Go; the audio device side
(miniaudio through malgo) is cgo and loads libpulse or libasound at run time.
The recipe therefore depends on `ca-certificates` and `alsa-lib`; the seat
provides both and carries a PulseAudio library too.

Upstream publishes no tags or releases, so the recipe pins the tip of `main` at
the time of writing. The Go modules are fetched once in `do_configure`, where
bitbake still has network, into a cache of the recipe's own; `do_compile` runs
offline and fails at once if a module is missing. Upstream asks for a newer Go
than the stack carries, so the recipe uses this layer's host Go recipe
(`recipes-devtools/go/`), which stages the official toolchain under the build
temporary directory and installs nothing into a sysroot or image; Go
cross-compiles for the board and uses the target C compiler for the cgo voice
path.

The host cannot reach the seat, so copy the built package to your machine, then
to the seat, checking the copy matches at each hop, and install it there with
`dpkg -i`.

## Use it

```
discordo                        # the login screen: Password | QR | Token tabs
discordo -log-level debug       # same, with debug logging
discordo -config-path <file>    # use another config file
discordo -log-path <file>       # write the log somewhere else
discordo -version               # print the version and exit
DISCORDO_TOKEN=<token> discordo # supply a token and skip the login screen
```

Started with no token in the environment or keyring the client shows the login
screen; nothing on the seat completes that login for you. On the login screen
`Ctrl+L` cycles Password -> QR -> Token and `Ctrl+H` goes back. `DISCORDO_TOKEN`
in the environment supplies a token directly, skipping the login screen. After
a login the client tries to store the token in the keyring; the seat has no
`org.freedesktop.secrets` service, so the log reports failing to retrieve and
set the token there, and the token is not saved across restarts.

Config defaults to `$XDG_CONFIG_HOME/discordo/config.toml` (or
`$HOME/.config/discordo/config.toml`), logs to `$XDG_CACHE_HOME/discordo/logs.txt`
(or `$HOME/.cache/discordo/logs.txt`). A missing config file is not an error:
the log notes the fallback and the defaults are used.

For the panel, `weston-terminal --shell=/usr/bin/discordo` starts it in a normal
Wayland terminal window; over ssh a pty is enough. `tcell` opens `/dev/tty`, so
a plain pipe with no terminal attached fails with an error about the missing
device.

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
headset adds both playback and capture. The seat's ALSA default goes through
PipeWire, and the seat's Weston session carries the PipeWire environment; the
PulseAudio socket sits in the seat user's runtime directory. If a shell was
started without those, launch Discordo from the desktop session or set the same
variables yourself. PROOF.md records what was checked.

## Limits on this seat

- The clipboard package upstream pulls in talks X11; this seat has no X server,
  so startup logs the clipboard failure and the client carries on without a
  system clipboard. Keys that copy text need a working clipboard.
- There is no keyring service (`org.freedesktop.secrets`), so tokens cannot be
  stored or read from a keyring; see above.
- Voice is compiled in, and the seat's owner reported audio working in a voice
  channel with the USB headset as the default sink; the onboard audio
  controller itself has no capture device, so microphone capture needs a source
  such as that headset.
- `-version` answers with a development placeholder because a source build has
  no module version stamp; that is upstream's own fallback, not a build
  failure.

## What came back

The old Discordo recipe - also a Go terminal client, then under a different
licence and pinned to an older commit that fitted the stack's older Go - was
removed from this branch when Litecord arrived. This recipe brings the same
upstream back today: now under the current licence, pinned to `main`, built
with the host Go toolchain, with voice compiled in and drawing in a plain
terminal. Litecord remains the seat's window client; Discordo sits beside it as
the terminal client.

## Files

```
discordo_git.bb   the recipe: the pin, the host Go toolchain, module fetch in do_configure, the cgo voice build
README.md         this file: load, use, keys, voice, limits
PROOF.md          the record: the pin, the toolchain, what was built and what the seat showed
```
