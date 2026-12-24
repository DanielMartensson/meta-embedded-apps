# SPDX-License-Identifier: MIT

SUMMARY = "PdfCraft - a PDF desk suite in Rust: read, render, text, edit, sign"
DESCRIPTION = "PdfCraft is a whole PDF desk in one program: it opens a document and \
tells you what is in it, renders a page to a pixmap, lifts the text out, edits \
text and stamps and signatures into the page, flattens a form, combines and \
splits and extracts pages, checks a file for structural damage and audits what \
a document claims about itself. This recipe builds the headless half of it, \
`pdfcraft-cli`, whose subcommands are info, render, text, edit, combine, extract, \
split, check, audit, batch, tools, run, mcp and ui. The workspace's other half, \
`apps/pdfcraft`, is an eframe/wgpu window with its own wayland client and its own \
font and colour management, and that is not built here: see the notes under DEPENDS \
below. The OCR commands want model files at `<binary dir>/../share/pdfcraft/models`; \
upstream fetches them with `cargo xtask models` - its own package.sh says "the \
network (the OCR models)" - and this recipe does not, so an OCR run on this board \
reports that no model is installed instead of inventing one."
HOMEPAGE = "https://github.com/storytold/pdfcraft"
BUGTRACKER = "https://github.com/storytold/pdfcraft/issues"
SECTION = "apps"

# The workspace's Cargo.toml says `license = "MIT OR Apache-2.0"`, so either text
# on its own is enough to use the code; this tree's LICENSE syntax writes that
# choice as `|` (its parser says: "license names must be separated by the
# following characters to indicate the license selection: &|()"). The repository
# carries both licence texts plus a NOTICE for the third-party notices it collects,
# and all three are checksummed here, as in the layer's other Rust recipe.
LICENSE = "MIT | Apache-2.0"
LIC_FILES_CHKSUM = "file://LICENSE-MIT;md5=f741c3dfcac54f17761f58838844e1bd \
    file://LICENSE-APACHE;md5=2ee41112a44fe7014dce33e26468ba93 \
    file://NOTICE;md5=0e172b38d04d915519e3ffc1bb5ea70b"

# Pinned to the tip of main at the time of writing, whose [workspace.package]
# version is 0.23.1; PV names that version so the deb's version stays comparable
# with upstream's own linux packages.
SRC_URI = "git://github.com/storytold/pdfcraft.git;protocol=https;branch=main"
SRCREV = "63e484838dbfcf5af5aee11b5d12344f4d859684"
PV = "0.23.1"

# One patch, and it is here because of a measured QA failure rather than taste.
# crates/ocr/src/ocrs.rs ends its model search list with
# `Path::new(env!("CARGO_MANIFEST_DIR")).join("../../assets/models")`, so the
# directory this build host unpacked the source into is compiled into the
# program: after every --remap-path-prefix and -ffile-prefix-map was in place
# (which took the 1152 build-host paths of a plain build down to one) that
# single string was left, and the packaging test called it:
#
#     QA Issue: File /usr/bin/pdfcraft-cli in package pdfcraft contains
#     reference to TMPDIR [buildpaths]
#
# Dropping the entry costs nothing on an installed system, because dirs_beside_exe
# above it already asks for `<exe dir>/../share/pdfcraft/models` - the place
# upstream's own packaging/linux/package.sh stages the models into, and what
# `/usr/bin/pdfcraft-cli` resolves to - and `$PDFCRAFT_MODELS` above that still
# covers any other place a user keeps the models.
SRC_URI += "file://0001-leave-the-build-tree-out-of-the-model-search-path.patch"

# PKGR: pinned like every other recipe in this layer. r0.0 is the headless CLI
# alone on purpose: the GUI workspace member and the OCR models are left out,
# and both are written down here rather than left to be rediscovered.
PKGR = "r0.0"

# No S here: in this release bitbake.conf already points S at the unpacked
# source, and writing `S = "${UNPACKDIR}/git"` by hand is now an error at do_unpack
# ("Recipes that set S = ...should remove that assignment, as S set by bitbake.conf
# in oe-core now works"), which is why this recipe says nothing about it.

# Out of tree, the way the layer's other Rust recipe does it: CARGO_TARGET_DIR
# points here, so the crate tree and the compiled target directory are both
# this recipe's own and nothing is written into the source.
B = "${UNPACKDIR}/target"

# The Rust this app needs and the Rust this tree offers do not meet, measured
# and not assumed: the workspace declares `rust-version = "1.95"`, this tree's
# own native cargo is 1.75 (it answers "this cargo version cannot compile edition
# 2024" on the first crate), and meta-rust-bin's pre-built toolchain - what this
# layer's cargo_bin class would install - resolves to cargo-bin-cross 1.98.1,
# whose matching rust-bin-cross_1.98.0 download answers HTTP 404 at the archive
# date that recipe pins. So the toolchain comes from this layer's
# rust-1.95.0-host recipe, which installs the official 1.95.0 rustc, cargo and
# rust-std images into one directory under TMPDIR. It stages nothing into a
# sysroot on purpose, so no other recipe's toolchain moves; that is also why the
# dependency below names do_install: a plain DEPENDS would only order do_configure,
# which unpacks the archives but has not installed them yet.
DEPENDS += "rust-1.95.0-host-native cmake-native pkgconfig-native"
RUST_HOST = "${TMPDIR}/rust-1.95.0-host"
do_configure[depends] += "rust-1.95.0-host-native:do_install"
do_compile[depends] += "rust-1.95.0-host-native:do_install"

# cmake-native is not decoration: the crypto crates in this graph build their C
# through CMake (aws-lc-sys, which the S3-backed share path reaches), and without
# cmake on PATH that crate's build script fails; pkgconfig-native is here for the
# crates that find system libraries through pkg-config-rs, as in litecord's recipe.
#
# cmake, ar and the rest of the cross binutils arrive through PATH the way they
# do for the layer's other Rust recipe, from the toolchain components this
# machine's dependencies stage; nothing below invents a toolchain path of its own.
CARGO_HOME = "${UNPACKDIR}/cargo_home"
export CARGO_HOME = "${UNPACKDIR}/cargo_home"
export CARGO_TARGET_DIR = "${B}"
export RUST_BACKTRACE = "1"

# Upstream's `[profile.release]` is `lto = "thin"`, `codegen-units = 4`
# (Cargo.toml:188, chosen so LLVM keeps compiling in parallel), and that leaves
# this one binary at 63 673 544 B installed - 972 M was left free on a 4.2 G
# rootfs after it was unpacked, which is worth knowing before the next app is
# added. Full LTO with a single codegen unit is the cheaper-on-the-seat half of
# that trade, and it is what a seat pays for once rather than a developer's
# build loop, so the two profile keys are overridden from the environment here
# instead of in the manifest: cargo reads them the way it reads its own config.
export CARGO_PROFILE_RELEASE_LTO = "true"
export CARGO_PROFILE_RELEASE_CODEGEN_UNITS = "1"

# The Rust target triple. Written out rather than assembled from ${TARGET_ARCH}
# because the toolchain above carries rust-std for exactly this one name, and the
# check in do_configure then fails loudly instead of cargo quietly falling back
# to a host build - which would put x86_64 code on this seat.
RUST_TARGET = "aarch64-unknown-linux-gnu"

# Cargo's cc wrapper wants a single compiler binary, while ${CC} here is a
# compiler plus its flags, so the flags live in wrapper scripts beside the build
# tree - the same trick meta-rust-bin's cargo_bin class uses, for the same reason:
# the target half has to link through the cross compiler with ${LDFLAGS}, while
# the host half (proc macros and build scripts) has to link with the host's
# compiler and its flags instead of the cross one's.
WRAPPER_DIR = "${UNPACKDIR}/wrappers"

do_configure() {
    mkdir -p "${B}" "${CARGO_HOME}" "${WRAPPER_DIR}"

    [ -x "${RUST_HOST}/bin/cargo" ] || bbfatal "pdfcraft: ${RUST_HOST}/bin/cargo missing: rust-1.95.0-host did not install"
    [ -d "${RUST_HOST}/lib/rustlib/${RUST_TARGET}" ] || bbfatal "pdfcraft: ${RUST_HOST}/lib/rustlib/${RUST_TARGET} missing: rust-1.95.0-host carries no standard library for this target"

    for name in cc cxx cc-native cxx-native linker linker-native; do
        case "$name" in
            cc) body="${CC}" ;;
            cxx) body="${CXX}" ;;
            cc-native) body="${BUILD_CC}" ;;
            cxx-native) body="${BUILD_CXX}" ;;
            linker) body="${CC} ${LDFLAGS}" ;;
            linker-native) body="${BUILD_CC} ${BUILD_LDFLAGS}" ;;
        esac
        printf '#!/bin/sh\n%s "$@"\n' "$body" > "${WRAPPER_DIR}/${name}-wrapper.sh"
        chmod +x "${WRAPPER_DIR}/${name}-wrapper.sh"
    done

    # One more under a name a tool can find on PATH: rustc links what it builds
    # for the build host (the proc macros and build scripts of this graph) with
    # the linker literally named `cc`, and this task's PATH ends at tmp/hosttools,
    # which carries gcc but no cc - measured, the first attempt died with
    # "error: linker `cc` not found" on thiserror's build script. Here it is, as
    # the native compiler with the native link flags, on PATH below.
    printf '#!/bin/sh\n%s ${BUILD_LDFLAGS} "$@"\n' "${BUILD_CC}" > "${WRAPPER_DIR}/cc"
    chmod +x "${WRAPPER_DIR}/cc"

    # The one place in this recipe that may reach the network, and the only
    # reason it may: the crates.io registry and the git sources these manifests
    # pin - most of the PDF engine is storytold/craft-libs at one revision, plus
    # a few other git crates - have to be on disk before do_compile, which bitbake
    # runs with no network at all. They land under CARGO_HOME, one directory of
    # this recipe, which is what the compile below then reads.
    PATH="${RUST_HOST}/bin:${PATH}" cargo fetch --locked \
        --manifest-path "${S}/Cargo.toml"
    bbnote "crate manifests fetched: $(find "${CARGO_HOME}" -name Cargo.toml 2>/dev/null | wc -l)"

    # The offline proof of the same lock. --locked rather than a fresh resolution
    # on purpose: a fresh one moves every version, while this Cargo.lock is what
    # upstream ships and tests, and the compile runs --offline against it.
    PATH="${RUST_HOST}/bin:${PATH}" cargo fetch --offline --locked \
        --manifest-path "${S}/Cargo.toml"
}

# Only do_configure above is allowed the network. Without this flag bitbake runs
# the task in a namespace where the registry does not resolve and the log fills
# with "spurious network error ... Could not resolve host".
do_configure[network] = "1"

do_compile() {
    # The pinned toolchain, ahead of everything else on PATH: this tree's cargo
    # is 1.75 and refuses this edition. The wrapper directory comes next so the
    # linker rustc wants by name for build-host output is the one written above.
    export PATH="${RUST_HOST}/bin:${WRAPPER_DIR}:${PATH}"

    export CC="${WRAPPER_DIR}/cc-wrapper.sh"
    export CXX="${WRAPPER_DIR}/cxx-wrapper.sh"
    export BUILD_CC="${WRAPPER_DIR}/cc-native-wrapper.sh"
    export BUILD_CXX="${WRAPPER_DIR}/cxx-native-wrapper.sh"
    # The names cc-rust asks for on each side of the build: TARGET_* for the
    # code that goes to the seat, HOST_* for what runs on the build host.
    export TARGET_CC="${CC}"
    export TARGET_CXX="${CXX}"
    export TARGET_LD="${WRAPPER_DIR}/linker-wrapper.sh"
    export HOST_CC="${WRAPPER_DIR}/cc"
    export HOST_CXX="${BUILD_CXX}"
    # The linker rustc uses for this target. Without it, a cross build links
    # with the build host's default compiler, which is the quiet wrong-architecture
    # failure this recipe must not produce. CARGO_TARGET_APPLIES_TO_HOST keeps
    # that target setting away from the build-host half, which links through the
    # `cc` on PATH instead.
    export CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER="${WRAPPER_DIR}/linker-wrapper.sh"
    export CARGO_TARGET_APPLIES_TO_HOST="false"
    export PKG_CONFIG_ALLOW_CROSS="1"
    export PKG_CONFIG_PATH="${RECIPE_SYSROOT}/usr/lib/pkgconfig:${RECIPE_SYSROOT}/usr/share/pkgconfig:"
    export PKG_CONFIG_SYSROOT_DIR="${RECIPE_SYSROOT}"

    # cc-rust builds the crates' C with its own flag list, which never sees the
    # -ffile-prefix-map the standard classes pass through CFLAGS, so the maps
    # are put in CFLAGS and CXXFLAGS here. RUSTFLAGS does the same for the Rust
    # half, which writes source paths into strings and debug info. Measured rather
    # than defensive: without these the finished binary carries this build host's
    # path 1152 times, and the alternative - an INSANE_SKIP buildpaths entry,
    # which litecord needs - is the thing this recipe would rather not do.
    export CFLAGS="${TARGET_CFLAGS} ${DEBUG_PREFIX_MAP}"
    export CXXFLAGS="${TARGET_CXXFLAGS} ${DEBUG_PREFIX_MAP}"
    export RUSTFLAGS="--remap-path-prefix=${S}=/usr/src/pdfcraft \
        --remap-path-prefix=${CARGO_HOME}=/usr/src/pdfcraft-crates \
        --remap-path-prefix=${RECIPE_SYSROOT}=/ \
        --remap-path-prefix=${TMPDIR}=/opt/pdfcraft-build"

    # One package, not the workspace: apps/pdfcraft (the window), apps/pdfcraft-web
    # (a browser build), apps/pdfcraft-ocr-worker and xtask are members of the
    # same workspace and none of them belongs on this seat yet. That the CLI's
    # own graph needs no window library at all is read off the result: its NEEDED
    # list came out as libgcc_s, libm and libc, nothing else.
    cargo build --release --locked --offline \
        --target "${RUST_TARGET}" \
        --manifest-path "${S}/Cargo.toml" \
        -p pdfcraft-cli
}

do_install() {
    install -d "${D}${bindir}"
    install -m 0755 "${B}/${RUST_TARGET}/release/pdfcraft-cli" "${D}${bindir}/pdfcraft-cli"
}

FILES:${PN} = "${bindir}/pdfcraft-cli"
