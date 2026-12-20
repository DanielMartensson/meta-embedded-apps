SUMMARY = "Litecord - a native Discord client in Rust, in a Slint wayland window"
DESCRIPTION = "Litecord is a Discord client with no browser behind it: it keeps \
its own token and account state, draws its UI with Slint, talks the voice \
protocol itself (opus, DTLS, SRTP), and hands the seat's microphone and speakers \
to the sound through ALSA. It replaces Discordo, the terminal client, on this \
seat: Discordo needs a TUI and a graphics-protocol terminal to show a picture, \
while Litecord puts its own window on the panel and plays voice chat itself."
HOMEPAGE = "https://github.com/Ak4ai/Litecord"
BUGTRACKER = "https://github.com/Ak4ai/Litecord/issues"

LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=226ae6ba7c44dea380bc59ee9a9fb7b5"

# Pinned to the v1.4.0 tag, the newest release upstream has published. Its
# Cargo.toml says 1.4.0-beta, which is why PV names the tag and not the file.
SRC_URI = "git://github.com/Ak4ai/Litecord.git;protocol=https;branch=main"
SRCREV = "332dd878a058d989b777aaa8d3285be3dbeebb40"
PV = "1.4.0"

# PKGR: pinned, like every other recipe in this layer, so the deb version
# stays comparable across rebuilds. r0.02: the vendored crate archive is gone
# and the crates are fetched instead, so the deb's own content is unchanged
# while the recipe's source list is not.
# r0.03: the test-only automation socket is compiled in, and patch 0003 lists
# the servers and channels it can open, which is how this seat's voice path gets
# measured with no hand on the mouse.
# r0.04: the RTPS packet is opened the way the mode defines it (patch 0004), and
# the framing check the seat runs by itself is built beside the client (patch 0005).
PKGR = "r0.04"


# The 952 crates this build's graph reaches are fetched, not carried: bitbake
# runs do_compile in a sandbox without network, and a cargo build that fetches
# its dependencies dies there - so the fetch belongs to do_configure, where the
# class's CARGO_HOME is one directory of this recipe's own
# (`export CARGO_HOME = "${COMPATIBLE_PACKDIR}/cargo_home"`), which do_compile
# then reads with --offline. Upstream ships a vendor/ of its own holding two
# patched Slint crates, which is why nothing here writes into that name.
#
# A tarball of `cargo vendor --locked` output used to sit in files/ instead, and
# it cannot: 171 MB, against GitHub's 100 MB limit for a pushed file, and the bulk
# of it is crates this board never compiles - measured out of the archive itself,
# windows-0.54.0 is 146609567 bytes, windows-0.58.0 122827730, `windows` 114291591,
# winapi-x86_64-pc-windows-gnu 53322156, winapi-i686-pc-windows-gnu 51092526 and
# the five windows-sys versions 116842658 between them, all of it Windows-only. The
# archive is kept on the build host at ~/scratch/litecord-vendor-1.4.0.tar.gz in case
# a no-network build of this client is wanted again; the recipe no longer asks for it.
SRC_URI += " \
    file://0001-leave-every-x11-library-out-of-the-seat-s-build.patch \
    file://0002-drop-the-system-tray-icon-which-is-x11-task-bar-code.patch \
    file://0003-name-the-servers-and-channels-the-seat-can-open.patch \
    file://0004-open-the-rtps-packet-the-way-the-mode-defines-it.patch \
    file://0005-check-the-voice-framing-without-a-second-account.patch \
"

# The layer's own Rust: meta-rust-bin carries pre-built toolchains, and the
# class wires this board's cross compiler into cargo's cc wrapper, sets
# CARGO_HOME and CARGO_TARGET_DIR out of tree, and installs from the target's
# profile directory.
inherit cargo_bin

# The C libraries the crates ask pkg-config for, read off this tree. `gtk =
# "0.18"` is one of Litecord's own dependencies, and the gtk/gdk/gio/glib
# names also come from the `cameras` crate's deps (gdk-sys, gdk, gdk-pixbuf),
# with cairo-rs and pango beside them; `alsa`/`alsa-sys` ask for asound, and
# native-tls - which both reqwest and tokio-tungstenite select - is OpenSSL.
# No X11 library is in the list, and that is 0001 and 0002's job rather than a
# fact of upstream: the build died at the last step, after all 963 vendored crates
# compiled, on `rust-lld: error: unable to find library -lxcb`, and once libxcb
# was made available by hand, `unable to find library -lxdo`. `cargo tree
# --invert` named the chain for the second one as `tray-icon -> muda -> libxdo
# -> x11`, and that library belongs to the system-tray icon: libxdo is the X11
# task-bar API, a menu an X11 window manager draws, and this seat's compositor
# is weston, which has no equivalent. So 0001 builds winit with its wayland
# features only and 0002 removes the tray icon. Turning tray-icon's features
# off instead of removing it was tried first and does not work: muda, the crate
# behind it, gates its only Linux back ends on exactly those features in
# platform_impl/mod.rs, so with both off it has no `platform` module at all and
# fails to compile - `error[E0432]: could not find platform in self` - which is
# why 0002 rewrites the call sites rather than asking for a smaller feature set.
# `libxcb` is the exception, and it is in the list: with both patches applied
# the link asks for xcb alone - no libxdo, no X11 proper - because Slint's own
# `backend-winit` feature turns on the `x11` feature of its winit back end, and
# that half of the feature set is not reachable from Litecord's manifest without
# giving up slint's defaults along with it. Carrying one library is cheaper than
# disabling the renderer, and this seat only needs it to exist: the code path
# that would use it is not the one weston is on. oe-core gates libxcb behind
# the x11 distro feature ("libxcb was skipped: missing required distro feature
# 'x11'"), so four .bbappend files in this layer clear that gate for libxcb and
# the three recipes it needs - xorgproto, libxau, libxdmcp - and for nothing
# else: x11 stays out of DISTRO_FEATURES and no X server enters the image.
DEPENDS = " \
    openssl \
    alsa-lib \
    gtk+3 \
    cairo \
    pango \
    fontconfig \
    libxcb \
    shared-mime-info \
    pkgconfig-native \
"

# The crates' own build scripts (glib-sys, gobject-sys, the gtk/gio bindings the
# tray-icon feature pulls) find their library through pkg-config-rs, which
# refuses a target sysroot unless the build says it is a cross build. The .pc
# files are staged for this recipe - gtk+-3.0.pc, glib-2.0.pc and gobject-2.0.pc
# are all in ${RECIPE_SYSROOT}/usr/lib/pkgconfig because gtk+3, glib, gio and
# cairo are in DEPENDS - and the crate still answers
#
#   Package gobject-2.0 was not found in the pkg-config search path
#   The system library `gobject-2.0' required by crate `gobject-sys' was not found
#
# with only the host's default search path in hand. Naming the sysroot and
# allowing the cross lookup is what makes those staged files visible; cargo
# itself sets no pkg-config environment of its own. The same applies one crate
# deeper: gdk-pixbuf-2.0.pc Requires shared-mime-info, and that .pc is staged
# in the arch-independent ${RECIPE_SYSROOT}/usr/share/pkgconfig, which is where
# the shared-mime-info recipe installs it - measured in this recipe's own sysroot
# - so both pkgconfig directories go on the search path.
export PKG_CONFIG_ALLOW_CROSS = "1"
export PKG_CONFIG_PATH = "${RECIPE_SYSROOT}/usr/lib/pkgconfig:${RECIPE_SYSROOT}/usr/share/pkgconfig:"
export PKG_CONFIG_SYSROOT_DIR = "${RECIPE_SYSROOT}"

# What the crates are fetched into, and where the compile then reads them: the
# class sets `export CARGO_HOME = "${COMPATIBLE_PACKDIR}/cargo_home"`, one directory
# of this recipe's own, shared by do_configure and do_compile, so a fetch in the first
# is visible to the --offline compile without any source replacement written down. A
# `.cargo/config.toml` beside the tree would not have been read at all: this class runs
# cargo with --manifest-path from the build directory.
do_configure:append() {
    mkdir -p "${CARGO_HOME}"
    # The one place in this recipe allowed to reach the network, and the only
    # reason it may: CARGO_HOME below is this recipe's own directory, so what
    # lands here is what the --offline compile reads. The patched manifests
    # changed features, so the lock is refreshed as part of this fetch rather
    # than against the old vendored tree.
    cargo fetch --manifest-path ${S}/Cargo.toml
    bbnote "crates in CARGO_HOME: $(find "${CARGO_HOME}/registry/src" -maxdepth 3 -name Cargo.toml 2>/dev/null | wc -l)"
}

# This is the one task in the recipe that must reach the network: it fetches the
# crates into CARGO_HOME. Bitbake otherwise runs a task in a network namespace
# where index.crates.io does not resolve - the log fills with "spurious network
# error ... Could not resolve host" - so the task carries the same flag do_fetch
# does. Every cargo call after the fetch still runs --offline.
do_configure[network] = "1"

# The patch changes features, and features change which crates the graph
# resolves to - tray-icon's gtk/libxdo half disappears with it - so upstream's
# Cargo.lock no longer matches the manifests: the online fetch above refreshes
# it. What follows is the offline proof that the refreshed lock covers the
# graph. It must not regenerate the lock: a fresh resolution picks the newest
# version of every crate, and clipboard-win 5.4.1 - the version this lock pins
# and copypasta asks for - is yanked now, so `cargo generate-lockfile` refuses
# it. `cargo fetch --locked --offline` keeps the pin and only checks that every
# crate it names is already in CARGO_HOME.
do_configure:append() {
    cargo fetch --offline --locked --manifest-path ${S}/Cargo.toml
    bbnote "lock entries after the patch: $(grep -c 'name = \"' ${S}/Cargo.lock)"
}

# No network after do_configure: the crates land in CARGO_HOME there and every
# cargo call from do_configure on runs --offline, so the compile reads only what
# is already on disk - which is also the proof that the fetch covered the graph
# the two patches reduce: a crate missing from CARGO_HOME fails at once.
EXTRA_CARGO_FLAGS = "--offline"

# Upstream's Cargo.toml declares six more targets than the client: test_nvenc,
# test_ffmpeg_nvenc, test_amd_amf_pipeline, test_amd_sender, test_wmf. They are
# driver bring-up probes for encoder SDKs this board does not carry, and the
# client is the only program of the seat's. One target also keeps the link
# time to what the seat needs.
EXTRA_CARGO_FLAGS += "--bin litecord"

# The framing check of patch 0005 is the other program of this seat's: the voice
# packet is sealed and opened here with no second account in the call, which is
# what a seat holding one token has to do to learn its framing at all.
EXTRA_CARGO_FLAGS += "--bin voice-frame-check"

# src/automation.rs is this fork's control socket for measurements: it listens on
# 127.0.0.1 only when LITECORD_AUTOMATION_PORT holds a port, and it joins a voice
# channel with {"cmd":"open_channel"} exactly as the join button does. The seat's
# voice measurements are driven through it, so the voice path can be exercised
# without a hand on the mouse.
EXTRA_CARGO_FLAGS += "--features automation"

# Read off the built package, not guessed: `readelf -d` of /usr/bin/litecord
# names eight libraries and no more - libstdc++.so.6, libfontconfig.so.1,
# libasound.so.2, libssl.so.3, libcrypto.so.3, libgcc_s.so.1, libm.so.6,
# libc.so.6 - and each of those answers from /lib/ on the seat already, so the
# runtime list below is what owns them and nothing else. No gtk, no gdk, no
# cairo, no pango: those pkg-config probes happen, the crates compile, and
# this collection's `-Wl,--as-needed` then drops the libraries nothing in the
# binary references. The same thing happened to xcb, which is the notable one:
# the link line asked for -lxcb and the installed binary asks for no libxcb
# at all, so libxcb stays a build-only dependency and the seat gains nothing
# for it - `dpkg -l | grep -c xcb` answers 0 before and after.
RDEPENDS:${PN} += " \
    openssl \
    alsa-lib \
    fontconfig \
    libstdc++ \
    libgcc \
"

# The binary's panic strings and symbol tables carry the build directory path,
# which is what the [buildpaths] QA check reports as a warning: strings inside
# the file, nothing it opens at run time. Upstream's cargo build has no prefix
# map for them, and the two warnings are the only ones the build gave.
INSANE_SKIP:${PN} += "buildpaths"
INSANE_SKIP:${PN}-dbg += "buildpaths"

# Two programs of one package: the client and the framing check of patch 0005.
# Both are shipped, and both have symbol tables, so the -dbg file list covers
# them; an installed file no package claims is a QA error, not a warning.
FILES:${PN} = "${bindir}/litecord ${bindir}/voice-frame-check"
FILES:${PN}-dev = ""
FILES:${PN}-dbg = "${bindir}/.debug/litecord ${bindir}/.debug/voice-frame-check"

# What this resolves to, counted off a build: upstream's Cargo.lock has 966 entries
# and the fetch brings the 952 this build's graph reaches. Windows-only crates are
# part of that graph - `windows`, the five `windows-sys` versions and the two `winapi`
# packages are named by upstream's own manifests - so they are fetched and never
# compiled for this target: fetching them costs a build minute, committing them cost
# 171 MB and a push GitHub refused outright.
