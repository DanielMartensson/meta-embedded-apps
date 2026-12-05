# Litecord - the Discord client that opens its own window on the panel

## Load it

```
bitbake litecord
```

`litecord_1.4.0-r0.01_arm64.deb` lands in `tmp-glibc/deploy/deb/cortexa35/`,
15 055 124 bytes, next to a `-dbg` of 124 MB that stays on the build host and a
1 216-byte empty `-dev`. One deb is all the seat needs: `readelf -d` of the
installed binary names eight libraries - `libstdc++.so.6`, `libfontconfig.so.1`,
`libasound.so.2`, `libssl.so.3`, `libcrypto.so.3`, `libgcc_s.so.1`, `libm.so.6`,
`libc.so.6` - and the panel already carries all eight in `/lib/`. No gtk, no
cairo, no pango, no xcb, and the seat needs none of them: the build asks for
those libraries, this collection's `-Wl,--as-needed` keeps only what the binary
really references.

```
scp -i ~/.ssh/id_rsa_ubuntu ubuntu@192.168.1.35:'.../cortexa35/litecord_*.deb' ./
scp litecord_1.4.0-r0.01_arm64.deb root@192.168.1.33:/tmp/
ssh root@192.168.1.33 'dpkg -i /tmp/litecord_1.4.0-r0.01_arm64.deb'
```

The host cannot reach the seat, so the deb goes host → here → seat, one hop at
a time. `df -h /` on the seat reads 839 M free before the install; the installed
binary is 61 MB.

The recipe builds from a pinned tag plus one tarball and needs no network at
`do_compile`, the same way the terminal client it replaces did: the 963 crates
`Cargo.lock` resolves to are vendored into `files/litecord-vendor-1.4.0.tar.gz`
(sha256 `2da4c34b360ad2185c37a58776b228a7f01feda66dd1d5b30c072b4ee57939b9`),
made by `cargo vendor --locked` at the tag, and the source replacement that
`cargo vendor` prints is installed as cargo's config - in `CARGO_HOME`, not
beside the manifest, for the reason PROOF.md gives. Two patches take the X11
window and tray halves of the dependency graph out; PROOF.md records what each
was answering.

## Use it

```
su weston -c 'cd /home/weston; export HOME=/home/weston \
    WAYLAND_DISPLAY=wayland-1 XDG_RUNTIME_DIR=/home/weston \
    PIPEWIRE_RUNTIME_DIR=/run/user/1000 PULSE_SERVER=unix:/run/user/1000/pulse/native; \
    exec /usr/bin/litecord --token <token>'
```

The window system is inherited, not configured: `WAYLAND_DISPLAY` and
`XDG_RUNTIME_DIR` are what weston exports, and Slint's winit back end opens a
window the way Kodi's own port does, on the same compositor, over Kodi's film.
Sound goes out through ALSA - the `alsa`/`alsa-sys` crates in the graph,
`libasound.so.2` on the seat - so the seat's pipewire pin applies here exactly
as it does to Kodi: the sink answers 48 kHz.

The client does not need a token to reach Discord, and this seat has none to
give it: started with no token on disk it runs its own QR-code login -
Discord Remote Auth v2 - and draws the QR in the window, so the `--token`
line above is one way in and not the only one. Nothing on the seat completes
that login for you.

Two facts that cost a minute to learn by hand: `--help` is not parsed - the
program starts anyway - and the renderer it reports is `winit-software`, Slint
in software and CPU-drawn, so this window arrives on the panel without GL. It
also asks dbus' `org.freedesktop.Settings` portal for the colour scheme twice;
the seat runs no settings portal, both calls time out at 100 ms, and the
client carries on. What each of those is worth to the panel is recorded in
PROOF.md.

## What it replaces

`recipes-apps/discordo/` - a terminal Discord client - is gone from this
branch. It needed a TUI in a terminal that speaks the kitty graphics protocol
to show a picture; this client draws its own window and plays its own voice,
so the seat needs neither the terminal nor the protocol. `dpkg -r discordo`
takes it off a seat that still has it.

## Files

```
litecord_git.bb   the recipe: the v1.4.0 tag, the vendored crates, cargo_bin, the two patches
files/0001-leave-every-x11-library-out-of-the-seat-s-build.patch
files/0002-drop-the-system-tray-icon-which-is-x11-task-bar-code.patch
files/litecord-vendor-1.4.0.tar.gz   963 crate sources, 171 MB, fixed mode and mtime
files/vendor-config.toml   the source replacement cargo vendor prints
README.md         this file: load and use
PROOF.md          the pin, the vendor tree, the build's answers, the seat run
```

Two `.bbappend` pairs stand beside this recipe in `recipes-graphics/`: they
clear oe-core's x11 distro-feature gate for `libxcb`, `xorgproto`, `libxau`
and `libxdmcp` so the one library the link asks for can be built. They are
build-time only - `x11` stays out of `DISTRO_FEATURES`, and the installed
binary asks for no xcb at all.
