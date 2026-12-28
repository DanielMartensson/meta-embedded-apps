# SPDX-License-Identifier: MIT

SUMMARY = "PdfCraft - a PDF desk suite in Rust: read, render, text, edit, sign"
DESCRIPTION = "PdfCraft is a whole PDF desk in one program: it opens a document and \
tells you what is in it, renders a page to a pixmap, lifts the text out, edits \
text and stamps and signatures into the page, flattens a form, combines and \
splits and extracts pages, checks a file for structural damage and audits what \
a document claims about itself. Two programs are built, as upstream's own \
packaging/linux/package.sh builds them (`cargo build --release --locked -p pdfcraft \
-p pdfcraft-cli`): `pdfcraft-cli`, whose subcommands are info, render, text, edit, \
combine, extract, split, check, audit, batch, tools, run, mcp and ui, and \
`pdfcraft`, the eframe/wgpu window - packaged apart, in `${PN}-gui`, because the \
window is the larger of the two and a seat may want only the desk. The window draws \
with wgpu and falls back to OpenGL (`glow`), which upstream's own comment records as \
the path for an old or unusual driver, chosen with PDFCRAFT_RENDERER=gl. The OCR \
commands want model files at `<binary dir>/../share/pdfcraft/models`; upstream \
fetches them with `cargo xtask models` - its own package.sh says "the network (the \
OCR models)" - and this recipe does not, so an OCR run on this board reports that \
no model is installed instead of inventing one."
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

# PKGR: pinned like every other recipe in this layer. r0.0 was the headless CLI
# alone; r0.1 adds the window program in its own package, and both the omission
# of the OCR models and the split are written down here rather than left to be
# rediscovered. r0.2 is the wrapper: /usr/bin/pdfcraft becomes a shell script that
# defaults the renderer, and the program itself lives at ${libexecdir}/pdfcraft.
PKGR = "r0.2"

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
# (Cargo.toml:188, and the comment above it says why: "Give LLVM room to compile
# in parallel without dropping ThinLTO"). This recipe used to override both keys
# from the environment to `lto = "true"`, `codegen-units = "1"` because that profile
# puts the smaller file on the seat: measured on the CLI binary, full LTO with one
# codegen unit installs 53 820 680 B where upstream's profile installs 63 673 544 B,
# and the deb follows the same ratio, 16 970 380 B against 18 296 912 B.
#
# The override is dropped, and the reason is this build's memory rather than taste.
# Full LTO with a single codegen unit asks one rustc to hold the whole program -
# every crate in a 500-crate graph - inside one LLVM unit, and this build host has
# 16 G of memory with 11 G available and 4 G of swap already nearly full at 14
# cores. Two deaths were measured, and both appear in the log only as a signal,
# because an OOM kill is not a compiler message:
#
#   with cargo's own default job count (14, the cores it can see, while this build
#   asks every task for two), the first crate a headless build never reaches died
#     error: could not compile `craft-ui-patterns` (lib)
#     process didn't exit successfully: `rustc ... craft_ui_patterns ...`
#         (signal: 9, SIGKILL: kill)
#   with cargo capped at one job, which leaves exactly one link running, the
#   window's own binary is still killed for want of memory - not a crate, the bin:
#     error: could not compile `pdfcraft` (bin "pdfcraft")
#     process didn't exit successfully: `rustc --crate-name pdfcraft
#         --edition=2024 apps/pdfcraft/src/main.rs ... -C lto -C codegen-units=1
#         ...` (signal: 9, SIGKILL: kill)
#
# so the profile goes back to what upstream asks for: `thin`, which merges inside
# a crate instead of across the whole program, and four codegen units, which keeps
# each unit small enough for one process. The cost is the size difference above
# multiplied by two binaries, and that is written down in PROOF.md with the rootfs
# free space before and after.
export CARGO_PROFILE_RELEASE_LTO = "thin"
export CARGO_PROFILE_RELEASE_CODEGEN_UNITS = "4"

# The Rust target triple. Written out rather than assembled from ${TARGET_ARCH}
# because the toolchain above carries rust-std for exactly this one name, and the
# check in do_configure then fails loudly instead of cargo quietly falling back
# to a host build - which would put x86_64 code on this seat.
RUST_TARGET = "aarch64-unknown-linux-gnu"

# Cargo's default job count is the number of cores it can see on the machine
# building this - 14 here - while this build asks every task for two
# (PARALLEL_MAKE = "-j2", BB_NUMBER_THREADS = "2"), and this is the profile where
# every rustc holds a whole module in memory: full LTO, one codegen unit. Both
# numbers were learned from the OOM killer rather than guessed, and the log says
# only the signal, because a kill is not a compiler message:
#
#   with cargo's own default, the first crate the headless build never reached died
#     error: could not compile `craft-ui-patterns` (lib)
#     process didn't exit successfully: `rustc ... craft_ui_patterns ...`
#         (signal: 9, SIGKILL: kill)
#   with two jobs, the link of the CLI - one fat-LTO link per binary, and there are
#   two binaries now - died the same way, alongside its own window's link:
#     error: could not compile `pdfcraft-cli` (bin "pdfcraft-cli")
#     ... -C lto -C codegen-units=1 ... (signal: 9, SIGKILL: kill)
#
# so this recipe gives cargo exactly one job at a time. On a machine with more
# memory than this one's 16 G, with 4 G of swap already full at the time, the cost
# is wall-clock only; the alternative is a task that dies in the middle of a
# 500-crate graph.
CARGO_JOBS = "1"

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

    # Both desktop programs, in the order upstream's own package.sh names them
    # (`cargo build --release --locked -p pdfcraft -p pdfcraft-cli`, line 74 there).
    # What stays out is the rest of the workspace: apps/pdfcraft-web is a WASM
    # browser build, apps/pdfcraft-ocr-worker is the worker process the models
    # feed, and xtask is upstream's build tooling - none of them is a program this
    # seat runs. That the CLI needs no window library at all is read off the
    # result rather than assumed: its NEEDED list came out as libgcc_s, libm and
    # libc, nothing else.
    cargo build --release --locked --offline \
        -j "${CARGO_JOBS}" \
        --target "${RUST_TARGET}" \
        --manifest-path "${S}/Cargo.toml" \
        -p pdfcraft -p pdfcraft-cli
}

do_install() {
    install -d "${D}${bindir}"
    install -m 0755 "${B}/${RUST_TARGET}/release/pdfcraft-cli" "${D}${bindir}/pdfcraft-cli"

    # The window program goes under ${libexecdir}, where the packaging convention
    # puts a binary that is not meant to be typed by hand, and the name people
    # actually type becomes a three-line promise about the renderer (see the
    # desktop-entry block further down for what both halves do on this board).
    install -d "${D}${libexecdir}/pdfcraft"
    install -m 0755 "${B}/${RUST_TARGET}/release/pdfcraft" "${D}${libexecdir}/pdfcraft/pdfcraft"

    # /usr/bin/pdfcraft is a shell wrapper, so that "run pdfcraft" on this seat
    # means "run the half of it that comes back alive", without a human or a
    # launcher having to remember the variable. Everything it sets is only filled
    # in when the caller left it alone, so PDFCRAFT_RENDERER=wgpu still gets the
    # wgpu half, and a real desktop session keeps its own compositor environment.
    cat > "${WORKDIR}/pdfcraft-wrapper" <<'WRAPPER'
#!/bin/sh
# PdfCraft on the Watermelon Wine seat. Upstream starts the window with wgpu, and
# on this board that path reaches its first UI pass and then dies in the Vivante
# Vulkan driver (exit 139, a core kept for every attempt), so the default here is
# the other half - the one upstream's own comment says can be chosen with
# PDFCRAFT_RENDERER=gl. Set PDFCRAFT_RENDERER=wgpu to have the wgpu half anyway.
if [ -z "$PDFCRAFT_RENDERER" ]; then
    PDFCRAFT_RENDERER=gl
    export PDFCRAFT_RENDERER
fi
# A shell reached over ssh knows nothing about the compositor drawing on the panel:
# measured, it carries no XDG_RUNTIME_DIR and no WAYLAND_DISPLAY, and the window
# then says it cannot find a compositor at all. Nothing here overwrites a name the
# caller already set. weston's own environment is readable only by the user it runs
# as, which on this seat is the same user the window belongs to.
weston=$(pgrep -x weston 2>/dev/null | head -1)
if [ -n "$weston" ] && [ -r "/proc/$weston/environ" ]; then
    compositor_env=$(tr '\0' '\n' < "/proc/$weston/environ")
    if [ -z "$XDG_RUNTIME_DIR" ]; then
        value=$(printf '%s\n' "$compositor_env" | sed -n 's/^XDG_RUNTIME_DIR=//p' | head -1)
        if [ -n "$value" ]; then
            XDG_RUNTIME_DIR=$value
            export XDG_RUNTIME_DIR
        fi
    fi
    if [ -z "$DBUS_SESSION_BUS_ADDRESS" ]; then
        value=$(printf '%s\n' "$compositor_env" | sed -n 's/^DBUS_SESSION_BUS_ADDRESS=//p' | head -1)
        if [ -n "$value" ]; then
            DBUS_SESSION_BUS_ADDRESS=$value
            export DBUS_SESSION_BUS_ADDRESS
        fi
    fi
fi
# WESTON's own environment carries no WAYLAND_DISPLAY either - it hands that name
# to its children rather than holding it - so the honest source is the socket itself
# sitting in the runtime directory (/home/weston/wayland-1 on this seat, and wayland-
# 1.lock beside it, which the pattern below refuses).
if [ -z "$WAYLAND_DISPLAY" ] && [ -n "$XDG_RUNTIME_DIR" ]; then
    value=$(ls "$XDG_RUNTIME_DIR" 2>/dev/null | sed -n 's/^wayland-//p' | grep -E '^[0-9]+$' | sort -n | tail -1)
    if [ -n "$value" ]; then
        WAYLAND_DISPLAY=wayland-$value
        export WAYLAND_DISPLAY
    fi
fi
exec "@LIBEXEC@/pdfcraft/pdfcraft" "$@"
WRAPPER
    sed -e "s|@LIBEXEC@|${libexecdir}|" "${WORKDIR}/pdfcraft-wrapper" \
        > "${D}${bindir}/pdfcraft"
    chmod 0755 "${D}${bindir}/pdfcraft"

    # The desktop entry, its AppStream record and the icons, staged where upstream's
    # own package.sh puts them (its lines 84-97). The metainfo file is upstream's
    # template with the two placeholders filled the way package.sh fills them:
    # @VERSION@ from Cargo.toml - which is PV here - and @DATE@ from the build date,
    # which under bitbake is SOURCE_DATE_EPOCH's date rather than this host's clock.
    install -d "${D}${datadir}/applications" "${D}${datadir}/metainfo"
    install -m 0644 "${S}/packaging/linux/ai.storyteller.pdfcraft.desktop" \
        "${D}${datadir}/applications/ai.storyteller.pdfcraft.desktop"

    # The entry names one thing upstream left to the launcher: which renderer
    # the window draws with. Both halves of that choice were run on the seat,
    # and only one of them comes back alive.
    #
    # Left as upstream writes it - wgpu, whose Vulkan adapter this board does
    # have - the window starts, prints
    #   pdfcraft: renderer: wgpu; adapter: VeriSilicon  (IntegratedGpu, Vulkan)
    # and reaches "+2989 ms: first UI pass finished", about three seconds in. A
    # second and a half later it is gone: "Segmentation fault", shell exit 139,
    # and systemd keeps a ~7 M core for it in /var/lib/systemd/coredump on every
    # attempt. Nothing in the program's own log explains the death: it is not a
    # Rust panic (RUST_BACKTRACE=full prints nothing), and gdb on the core from
    # the build host resolves no frame, so what dies is inside the driver.
    #
    # With PDFCRAFT_RENDERER=gl - upstream's own fallback, the one its comment
    # in apps/pdfcraft/src/main.rs reserves for an old or unusual driver - the
    # same window stays up, answers its control channel with real state
    # ("doc": 1, "page": 1, "layout": "TwoUp"), opens the form we asked it for
    # ("opened": "/home/weston/proof/form.pdf"), and quits on request with exit
    # 0 and no core at all. It does report the one thing this stack cannot give
    # it, once, and honestly:
    #   eframe::native::glow_integration: Failed to create context using
    #   context attributes ... raw_window_handle: Some(Wayland(...)) ...
    #   due to error: [300c] one or more argument values are invalid
    # which is the Vivante EGL refusing a desktop-GL context (the board advertises
    # EGL_CLIENT_APIS OpenGL_ES only). What the compositor's own screenshot shows
    # of that window is real: measured against the bare desktop, a 1440x920 area
    # appears whose colours are 42.60% pure white and 36.20% the light panel colour
    # egui draws pages on, so a window and a page-sized block do reach the screen.
    # No page's ink has been proven in that block yet, and `ui screenshot` returns
    # no image at all.
    #
    # Two places say the same thing, because a launcher is not the only way this
    # seat's window gets started. The desktop entry says it in its own field:
    sed -i -e "/^Exec=pdfcraft/s|\$|\nEnvironment=PDFCRAFT_RENDERER=gl|" \
        "${D}${datadir}/applications/ai.storyteller.pdfcraft.desktop"
    build_date="$(date -u -d "@${SOURCE_DATE_EPOCH}" +%Y-%m-%d 2>/dev/null || date -u +%Y-%m-%d)"
    sed -e "s/@VERSION@/${PV}/g" -e "s/@DATE@/${build_date}/g" \
        "${S}/packaging/linux/ai.storyteller.pdfcraft.metainfo.xml.in" \
        > "${D}${datadir}/metainfo/ai.storyteller.pdfcraft.metainfo.xml"

    # Nine icons, 689 457 bytes in the source tree, and the desktop entry's
    # `Icon=ai.storyteller.pdfcraft` resolves against exactly this hicolor tree,
    # so the tree has to arrive named: `cp -R src dst/` renames src to dst when
    # dst does not exist, which put these files at /usr/share/icons/64x64/... with
    # no `hicolor` level at all, and FILES looking for ${datadir}/icons/hicolor
    # then matched nothing - do_package called that a fatal QA error,
    # `28 installed and not shipped files. [installed-vs-shipped]`.
    #
    # The next attempt added `-a` to that copy and died in the same task for the
    # opposite reason: `-a` preserves ownership, so it preserved the uid the
    # sources were unpacked under - 1000, the user bitbake runs as on the build
    # host, which has no entry in the build environment's passwd database:
    #   Exception: KeyError: 'getpwuid(): uid not found: 1000'
    #   Path %s is owned by uid %d, gid %d, which doesn't match ...
    # raised in process() in meta/lib/oe/sstatesig.py:660, reached from
    # sstate_report_unihash -> OEOuthashBasic, which walks the packaged tree.
    #
    # So: plain `cp -R` of the source directory's *contents* into a level created
    # by `install -d`, which is how the two lines above it already stage their
    # files - the packaging user, and therefore the ownership on the seat, is
    # root's either way, and only the mode has to be said.
    install -d "${D}${datadir}/icons/hicolor"
    cp -R "${S}/assets/app-icon/hicolor/." "${D}${datadir}/icons/hicolor/"
    chmod -R a=rX,u+w "${D}${datadir}/icons/hicolor"

    # No mime file: package.sh installs packaging/linux/ai.storyteller.pdfcraft.mime.xml
    # into /usr/share/mime/packages, and that file as it sits in the repository is
    # three lines - the xml declaration, an empty <mime-info> and its close tag -
    # so it declares nothing to declare. The MIME type the app opens is already
    # stated in the desktop entry's own MimeType= line.
}

# The desk and the window apart: the CLI's NEEDED list is libgcc_s, libm and libc
# (measured), while the window drags the wgpu/OpenGL path behind it, and these
# two are the largest things on this rootfs - so the seat can take one without
# the other. FILES below is written against the same two names.
# mime-xdg is not decoration: do_package_qa rejects the desktop entry without it -
#   QA Issue: pdfcraft-gui: contains desktop file with key 'MimeType' but does
#   not inhert mime-xdg: /usr/share/applications/ai.storyteller.pdfcraft.desktop
#   [mime-xdg]
# (the misspelling is bitbake's own) - and that entry really does carry
# `MimeType=application/pdf`. The class this tree keeps at
# openembedded-core/meta/classes-recipe/mime-xdg.bbclass reads the key out of every
# packaged .desktop file, appends `update-desktop-database` to that package's
# postinst and postrm and adds the run-time dependency on desktop-file-utils, which
# is why the seat's association is created on install and refreshed on removal
# instead of being left to whatever GUI notices it first. This recipe has no other
# inherit line: its cargo tasks are written by hand, so this one class is named
# here, next to the packaging of the file that needed it.
inherit mime-xdg

PACKAGES:append = " ${PN}-gui"
FILES:${PN} = "${bindir}/pdfcraft-cli"
FILES:${PN}-gui = "${bindir}/pdfcraft \
    ${libexecdir}/pdfcraft \
    ${datadir}/applications/ai.storyteller.pdfcraft.desktop \
    ${datadir}/metainfo/ai.storyteller.pdfcraft.metainfo.xml \
    ${datadir}/icons/hicolor"
# The 179 417 616-byte window program moved from ${bindir} to ${libexecdir}/pdfcraft
# when the wrapper took its name, so the debugger package has to be told the same
# thing. Without this line the .debug directory the split creates beside it is an
# installed file no package ships, and do_package_qa answers that with its
# installed-vs-shipped error - the same failure this recipe already met over the
# icon tree, where FILES looked in a directory the install had not created.
FILES:${PN}-dbg += "${libexecdir}/pdfcraft/.debug"

