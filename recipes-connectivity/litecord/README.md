# Litecord - the Discord client that opens its own window on the panel

## Load it

```
bitbake litecord
```

The deb lands in the deploy directory next to a debug package that stays on
the build host and a small empty development package. One deb is all the seat
needs: the installed binary links only the C and C++ runtime, fontconfig, ALSA,
OpenSSL, libm and libgcc, and the panel already carries all of them. No gtk,
cairo, pango or xcb is needed: the build asks for those libraries, this
collection's `-Wl,--as-needed` keeps only what the binary really references.

The host cannot reach the seat, so a deb goes host → here → seat, one hop at a
time, checking the copy matches at each hop:

```
scp -i ~/.ssh/seat-key ubuntu@<build-host>:'.../cortexa35/litecord_*.deb' ./
scp litecord_*.deb root@<seat>:/tmp/
ssh root@<seat> 'dpkg -i /tmp/litecord_*.deb'
```

The recipe builds from a pinned tag and fetches its crates once, in
`do_configure`, where bitbake still has network: the crate sources `Cargo.lock`
resolves to land in the class's own `CARGO_HOME`, a directory of the recipe's
own, and every cargo call after that runs `--offline`, so `do_compile` reads
only what is already on disk. A vendor tarball used to sit in `files/` instead,
but GitHub refused a push carrying it; most of it was Windows-only crates this
board never compiles, and PROOF.md says where the archive is kept for a build
with no network at all. The recipe carries patches that take the X11 window and
tray halves of the dependency graph out and give the seat a way to talk about
its own voice path: name the servers its token reaches, open a voice packet
the way the mode defines it, and check that framing with no second account
anywhere in the world. PROOF.md records what each was answering.

## Use it

```
su weston -c 'cd /home/weston; export HOME=/home/weston \
    WAYLAND_DISPLAY=wayland-1 XDG_RUNTIME_DIR=/home/weston \
    PIPEWIRE_RUNTIME_DIR=/run/user/<uid> PULSE_SERVER=unix:/run/user/<uid>/pulse/native; \
    exec /usr/bin/litecord --token <token>'
```

The window system is inherited, not configured: `WAYLAND_DISPLAY` and
`XDG_RUNTIME_DIR` are what weston exports, and Slint's winit back end opens a
window the way Kodi's own port does, on the same compositor, over Kodi's film.
Sound goes out through ALSA - the `alsa`/`alsa-sys` crates in the graph,
`libasound` on the seat - so the seat's PipeWire pin applies here exactly as it
does to Kodi.

The client does not need a token to reach Discord, and this seat has none to
give it: started with no token on disk it runs its own QR-code login - Discord
Remote Auth - and draws the QR in the window, so the `--token` line above is
one way in and not the only one. Nothing on the seat completes that login for
you.

Two facts learned by hand: `--help` is not parsed - the
program starts anyway - and the renderer it reports is `winit-software`, Slint
in software and CPU-drawn, so this window arrives on the panel without GL. It
also asks dbus' `org.freedesktop.Settings` portal for the colour scheme twice;
the seat runs no settings portal, both calls time out, and the client carries
on. What each of those is worth to the panel is recorded in PROOF.md.

## Voice

A seat this small is not going to be told to join a call by someone holding a
mouse, and the owner was asleep, so the client was given a way in that needs
neither hands nor a second account: `--features automation` builds
`src/automation.rs`, the fork's own control socket. It listens on loopback and
only while `LITECORD_AUTOMATION_PORT` holds a port - leave that variable alone
and nothing listens - and it answers the same calls the window's buttons
answer, so a script can ask which servers the token reaches, open a voice
channel, ask what the voice path thinks it is doing, and leave again. The token
comes from `~/.config/litecord/session.vault`, where the seat already keeps it:
nothing is typed into the window and nothing is asked of anyone.

The voice packet itself is opened by `src/voice_frame.rs`, and the seat can
weigh that module on its own, with no call in progress, as
`/usr/bin/voice-frame-check`: it seals the packet shapes this client has to
handle, opens them again, and says what the reading this client used before
makes of the same bytes. PROOF.md carries the run's words.

What that check is worth, and what it is not: it is an offline oracle, so it
proves the framing of packets this client builds and is asked to open, and it
names plainly which shapes the old reading could not get through. It does not
prove that a voice call is audible on this panel - no other member was in a
voice channel on the night, so no packet encrypted by another member reached
the board. PROOF.md's limits say where the claim stops.

## What it replaces

`recipes-apps/discordo/` - an older terminal Discord client that wanted a TUI
with the kitty graphics protocol for pictures - was removed from this branch
when Litecord arrived. A terminal client is back as
`recipes-connectivity/discordo/` (new upstream, voice compiled in, drawing in
a plain terminal), so Litecord and Discordo now sit side by side: Litecord
draws its own window, Discordo runs in a terminal. `dpkg -r discordo` still
takes Discordo off a seat that carries it.

## Files

```
litecord_git.bb   the recipe: the pinned tag, the crates fetched in do_configure, cargo_bin, the patches
files/0001-leave-every-x11-library-out-of-the-seat-s-build.patch
files/0002-drop-the-system-tray-icon-which-is-x11-task-bar-code.patch
files/0003-name-the-servers-and-channels-the-seat-can-open.patch
files/0004-open-the-rtps-packet-the-way-the-mode-defines-it.patch
files/0005-check-the-voice-framing-without-a-second-account.patch
README.md         this file: load, use, voice
PROOF.md          the pin, the fetched crates, the build's answers, the seat run, the voice round
```

The `.bbappend` pairs beside this recipe in `recipes-graphics/` clear oe-core's
x11 distro-feature gate for `libxcb`, `xorgproto`, `libxau` and `libxdmcp` so
the one library the link asks for can be built. They are build-time only -
`x11` stays out of `DISTRO_FEATURES`, and the installed binary asks for no xcb
at all.
