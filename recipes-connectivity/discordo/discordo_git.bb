SUMMARY = "Discordo - a Discord client that runs in a terminal"
DESCRIPTION = "Discordo is a lightweight, secure and feature-rich Discord terminal \
(TUI) client written in Go: it keeps its own account state on top of arikawa's \
gateway and REST clients, draws with tview/tcell, and signs in with a token, a \
password or a QR code. This recipe builds the cross-compiled binary \
(GOOS=linux GOARCH=arm64, CGO_ENABLED=1 for the miniaudio-backed voice path, \
which loads libpulse or libasound at run time) and installs it at \
/usr/bin/discordo."
HOMEPAGE = "https://github.com/ayn2op/discordo"
BUGTRACKER = "https://github.com/ayn2op/discordo/issues"

LICENSE = "GPL-3.0-only"
LIC_FILES_CHKSUM = "file://LICENSE;md5=1ebbd3e34237af26da5dc08a4e440464"

# Upstream publishes no tags (git ls-remote refs/tags answers nothing) and no
# releases, so the pin is the tip of main at the time of writing: commit
# 8d7e754 "memberstree: dim the names of members shown as offline", 29 Dec 2026.
SRC_URI = "git://github.com/ayn2op/discordo.git;protocol=https;branch=main"
SRCREV = "8d7e75456df9d161b681e415a005e08de28b6f28"
PV = "0.1+git${SRCPV}"

# PKGR: pinned, like every other recipe in this layer, so the deb version
# stays comparable across rebuilds.
PKGR = "r0.01"

# go.mod asks for `go 1.27.0`; the Go this tree carries is 1.26.8
# (openembedded-core/meta/recipes-devtools/go/go_1.26.8.bb), and a Go older
# than the go.mod line refuses the module before compiling anything:
#     go: go.mod requires go >= 1.27.0 (running go 1.26.8; GOTOOLCHAIN=local)
# The host toolchain comes from this layer's go-1.27.5-host recipe, which
# installs the official release under TMPDIR and stages nothing into a
# sysroot. Go cross-compiles with GOOS/GOARCH, using the stack's target C
# compiler for the cgo voice path, so no per-target Go toolchain is needed. As
# with rust-1.95.0-host in pdfcraft_git.bb
# the dependency names do_install: a plain DEPENDS only orders do_configure.
DEPENDS += "go-1.27.5-host-native"
GO_HOST = "${TMPDIR}/go-1.27.5-host"
do_configure[depends] += "go-1.27.5-host-native:do_install"
do_compile[depends] += "go-1.27.5-host-native:do_install"

# Discordo is a console program: what it wants at run time is a terminal, and
# over HTTPS it wants CA roots to check Discord's certificate against. Its
# voice path needs a C compiler at build time and one of libpulse or libasound
# at run time; malgo (miniaudio) loads them with dlopen. alsa-lib is the one
# this recipe names so an image always has a backend; the seat carries both
# libasound2 and libpulse0.
RDEPENDS:${PN} += "ca-certificates alsa-lib"

export GOROOT = "${GO_HOST}"
export PATH .= ":${GO_HOST}/bin"
export GOMODCACHE = "${WORKDIR}/gomodcache"
export GOCACHE = "${WORKDIR}/gocache"
export GOENV = "off"
export GOTOOLCHAIN = "local"
export GOTMPDIR = "${WORKDIR}/tmp-go-build"
export GOOS = "linux"
export GOARCH = "arm64"
# Voice (malgo/miniaudio) is cgo; go-opus is pure Go. The cgo flags mirror
# oe-core's go.bbclass so the C half gets the target compiler, sysroot and
# hardening flags the tree sets for every other recipe.
export CGO_ENABLED = "1"
export CGO_CFLAGS = "${CFLAGS}"
export CGO_CPPFLAGS = "${CPPFLAGS}"
export CGO_CXXFLAGS = "${CXXFLAGS}"
export CGO_LDFLAGS = "${LDFLAGS}"

# The go.sum modules are fetched where this layer's other network-needing
# recipes fetch (litecord, pdfcraft): in do_configure, which is the only task
# of this recipe allowed to reach the network. It lands in GOMODCACHE, one
# directory of this recipe's own, which do_compile then reads with the proxy
# off - so a module missing from the cache fails at do_compile at once.
do_configure() {
    [ -x "${GO_HOST}/bin/go" ] || bbfatal "discordo: ${GO_HOST}/bin/go missing: go-1.27.5-host did not install"
    mkdir -p "${GOMODCACHE}" "${GOCACHE}" "${GOTMPDIR}"
    cd ${S}
    go version
    go mod download
    go mod verify
}

do_configure[network] = "1"

# -trimpath keeps build-host paths out of the binary; -buildvcs=false keeps the
# binary independent of the unpacked git tree's state; -buildmode=pie keeps the
# cgo-linked executable PIE, as oe-core's go.bbclass does for the target; and
# voice is compiled in - the earlier build carried upstream's `no_voice` tag
# and stubbed voice out (a join answered "built without voice (build tag:
# no_voice)"), so that tag is not passed. The binary is left unstripped on
# purpose: the first build passed -ldflags "-s -w" and failed do_package with
#     QA Issue: File '/usr/bin/discordo' from discordo was already stripped,
#     this will prevent future debugging! [already-stripped]
# so stripping and the DWARF split belong to do_package, as for every other
# recipe here.
do_compile() {
    export GOPROXY="off"
    export GOFLAGS="-mod=readonly"
    mkdir -p "${GOTMPDIR}"
    cd ${S}
    go build -trimpath -buildvcs=false -buildmode=pie -o ${B}/discordo .
    # Go's module cache is read-only by design (module directories 0555, files
    # 0444). do_rm_work's plain rm -rf cannot delete it and fails the build:
    #     rm: cannot remove 'gomodcache/...': Permission denied
    # Make the cache writable again before leaving do_compile so rm_work can
    # clean the work directory like any other recipe's.
    chmod -R u+w "${GOMODCACHE}" || bbfatal "discordo: could not make GOMODCACHE writable"
    [ -s ${B}/discordo ] || bbfatal "discordo: go build produced no binary"
}

do_install() {
    install -d ${D}${bindir}
    install -m 0755 ${B}/discordo ${D}${bindir}/discordo
}
