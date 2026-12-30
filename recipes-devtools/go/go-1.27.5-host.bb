# SPDX-License-Identifier: MIT

# Self-contained Go 1.27.5 x86_64 host toolchain.
#
# Discordo's go.mod asks for `go 1.27.0`. The Go this tree carries is 1.26.8
# (openembedded-core/meta/recipes-devtools/go/go_1.26.8.bb), and a Go older
# than the go.mod line does not compile the module at all. This recipe stages
# the official go1.27.5 linux-amd64 release for the build host and exposes it
# to recipes that need it (discordo) through a dedicated host path. Go
# cross-compiles with GOOS and GOARCH, and the cgo voice path uses the target
# C compiler the stack already provides, so no per-target Go toolchain is
# built or installed here.
#
# The toolchain lives in ${TMPDIR}/go-1.27.5-host (a plain host dir, NOT the
# native staging / per-recipe sysroot tree) so it is never merged into the
# per-recipe native sysroots that other recipes rely on (which must keep the
# tree's own 1.26.8 Go). It is never shipped into any image (native-only, so
# EXCLUDE_FROM_WORLD applies).
#
# Layout after unpack: bin/go, pkg/tool, src, ... Consumers put
# ${TMPDIR}/go-1.27.5-host/bin on PATH and point GOROOT at it.

SUMMARY = "Go 1.27.5 x86_64 toolchain (host-side, for Discordo)"
DESCRIPTION = "Stages the official Go 1.27.5 linux-amd64 release for the build \
host. Used by Discordo, whose go.mod requires Go >= 1.27. Installed to a \
dedicated host dir (not staging), never merged into per-recipe sysroots, and \
never shipped into any image."
HOMEPAGE = "https://go.dev/"
LICENSE = "BSD-3-Clause"
LIC_FILES_CHKSUM = "file://LICENSE;md5=7998cb338f82d15c0eff93b7004d272a"

BBCLASSEXTEND = "native"

# The tarball unpacks to a single go/ directory.
S = "${UNPACKDIR}/go"

GO_VERSION = "1.27.5"
# Official checksum from https://go.dev/dl/?mode=json
SRC_URI = "https://dl.google.com/go/go${GO_VERSION}.linux-amd64.tar.gz;sha256sum=174b28eaedab04ef98bf14ee72d24122d14f66fcde618c76028b61d9f88fff91;downloadfilename=go${GO_VERSION}.linux-amd64.tar.gz"

# Dedicated host dir for the toolchain. Outside the native staging /
# per-recipe sysroot tree so it is never merged into other recipes' native
# sysroots (which must keep the tree's default 1.26.8 Go).
HOST_GO_DIR = "${TMPDIR}/go-1.27.5-host"

# The binary release carries no Makefile of its own; there is nothing to build.
do_compile() {
    :
}

do_install() {
    # Fresh, deterministic install on every (re)build.
    rm -rf ${HOST_GO_DIR}
    mkdir -p ${HOST_GO_DIR}
    cp -a ${UNPACKDIR}/go/. ${HOST_GO_DIR}/
    # Sanity: the toolchain must actually be usable before Discordo consumes it.
    [ -x ${HOST_GO_DIR}/bin/go ] || bbfatal "go-1.27.5-host: ${HOST_GO_DIR}/bin/go missing"
    [ -x ${HOST_GO_DIR}/bin/gofmt ] || bbfatal "go-1.27.5-host: ${HOST_GO_DIR}/bin/gofmt missing"
    [ -x ${HOST_GO_DIR}/pkg/tool/linux_amd64/compile ] || bbfatal "go-1.27.5-host: pkg/tool/linux_amd64/compile missing"
}
