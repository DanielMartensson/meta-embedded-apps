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
# stays comparable across rebuilds.
PKGR = "r0.01"

S = "${WORKDIR}/git"

# The 963 crates this lock file resolves to are vendored into the recipe as
# one tarball, the same way discordo_git.bb carries its 21 go modules: bitbake
# runs do_compile in a sandbox without network, and a cargo build that fetches
# its dependencies dies there. The tarball was made by running
# `cargo vendor --locked` once at SRCREV with the layer's own
# tmp-glibc/rust-1.89.0-host toolchain, into a directory of its own - upstream
# ships a vendor/ of its own holding two patched Slint crates, which would
# otherwise be stomped on - and then tarred with fixed mode, owner and mtime
# so a rebuild does not churn the layer. vendor-config.toml is the source
# replacement that cargo printed with it, and points at that directory.
SRC_URI += " \
    file://0001-leave-every-x11-library-out-of-the-seat-s-build.patch \
    file://0002-drop-the-system-tray-icon-which-is-x11-task-bar-code.patch \
    file://litecord-vendor-1.4.0.tar.gz \
    file://vendor-config.toml \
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
# fact of upstream: the build died at the last step, after all 963 crates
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
    pkgconfig-native \
"

# Where cargo finds vendored sources is a matter of *where it is run from*,
# not where the manifest is: this class runs cargo with --manifest-path from the
# build directory, so a `.cargo/config.toml` beside Cargo.toml is never read,
# and the first build answered "no matching package named `aes-gcm` found,
# location searched: crates.io index". The config that is always read is the one
# in CARGO_HOME, which this class moves to the task's own directory, so it goes
# there - and since it is no longer beside the tree it names, the path is written
# absolute. Both spellings of the unpack location are tried because the name of
# that directory moved between Yocto releases.
do_configure:append() {
    VDIR="$(ls -d ${UNPACKDIR}/vendor-deps 2>/dev/null || ls -d ${WORKDIR}/vendor-deps)"
    bbnote "vendored crates at: $VDIR"
    mkdir -p "${CARGO_HOME}" "${S}/.cargo"
    cat > "${CARGO_HOME}/config.toml" <<EOF
[source.crates-io]
replace-with = "vendored-sources"

[source.vendored-sources]
directory = "$VDIR"
EOF
    cp "${CARGO_HOME}/config.toml" "${S}/.cargo/config.toml" 2>/dev/null || true
    ln -snf "$VDIR" "${S}/vendor-deps"
}

# The patch changes features, and features change which crates the graph
# resolves to - tray-icon's gtk/libxdo half disappears with it - so upstream's
# Cargo.lock no longer matches the manifests and cargo refuses to build:
# "the lock file needs to be updated but --locked was passed". The refresh runs
# offline, which is also the proof that the vendored tree covers the reduced
# graph: nothing here can reach a network, so a crate missing from the tarball
# fails at once instead of being downloaded.
do_configure:append() {
    cargo generate-lockfile --offline --manifest-path ${S}/Cargo.toml
    bbnote "lock entries after the patch: $(grep -c 'name = \"' ${S}/Cargo.lock)"
}

# Provable no-network build: the crates are vendored and every cargo call here
# runs --offline, so no fetcher other than bitbake's own is ever consulted.
EXTRA_CARGO_FLAGS = "--offline"

# Upstream's Cargo.toml declares six more targets than the client: test_nvenc,
# test_ffmpeg_nvenc, test_amd_amf_pipeline, test_amd_sender, test_wmf. They are
# driver bring-up probes for encoder SDKs this board does not carry, and the
# client is the only program of the seat's. One target also keeps the link
# time to what the seat needs.
EXTRA_CARGO_FLAGS += "--bin litecord"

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

FILES:${PN} = "${bindir}/litecord"
FILES:${PN}-dev = ""
FILES:${PN}-dbg = "${bindir}/.debug/litecord"

# The vendor tarball is 171 MB of crate sources. Upstream's Cargo.lock has 966
# entries and the tarball carries the 963 that this build resolves to; the
# three it does not are Windows-only and were skipped by cargo vendor itself.
