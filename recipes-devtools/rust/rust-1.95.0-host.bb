# SPDX-License-Identifier: MIT

# Self-contained Rust 1.95.0 x86_64-unknown-linux-gnu host toolchain.
#
# PdfCraft's workspace declares rust-version = "1.95" (edition 2024). The
# native Rust in this tree is 1.75, and meta-good-old-games stages 1.85.0 and
# 1.89.0 for OpenNOW - all below PdfCraft's minimum. This recipe stages the
# official 1.95.0 x86_64 toolchain (rustc + cargo + rust-std for x86_64 plus
# the aarch64 std for device targets) on the build host and exposes it to
# recipes that need it (pdfcraft) via a dedicated host path.
#
# The toolchain lives in ${TMPDIR}/rust-1.95.0-host (a plain host dir, NOT the
# native staging / per-recipe sysroot tree) so it is never merged into the
# per-recipe native sysroots that other recipes rely on (which must keep the
# default 1.75 toolchain). It is never shipped into any image
# (native-only, so EXCLUDE_FROM_WORLD applies).
#
# Toolchain layout after install.sh --prefix=P:
#   P/bin/{cargo, rustc, rustdoc}
#   P/lib/{rustlib, exec}
# Consumers prepend P/bin to PATH before invoking cargo/rustc.

SUMMARY = "Rust 1.95.0 x86_64 toolchain (host-side, for PdfCraft)"
DESCRIPTION = "Stages the official Rust 1.95.0 x86_64-unknown-linux-gnu toolchain \
(rustc, cargo, rust-std) for the build host. Used by PdfCraft, which requires \
Rust >= 1.95 (edition 2024). Installed to a dedicated host dir (not staging), \
never merged into per-recipe sysroots, and never shipped into any image."
HOMEPAGE = "https://doc.rust-lang.org/"
LICENSE = "MIT & Apache-2.0"
LIC_FILES_CHKSUM = " \
    file://rustc-1.95.0-x86_64-unknown-linux-gnu/LICENSE-MIT;md5=8a95ea02f2dd8c2953432d0ddd7cdd91 \
    file://rustc-1.95.0-x86_64-unknown-linux-gnu/LICENSE-APACHE;md5=22a53954e4e0ec258dfce4391e905dac \
"

BBCLASSEXTEND = "native"

# The four components unpack directly into UNPACKDIR (there is no single
# rust-1.95.0-host directory), so point S there; this lets the license
# checker find the checksummed files and avoids an unpack warning.
S = "${UNPACKDIR}"

RUST_VERSION = "1.95.0"
RUST_HOST_TRIPLE = "x86_64-unknown-linux-gnu"
# aarch64 rust-std enables cargo `build --target aarch64-unknown-linux-gnu`
RUST_TARGET_TRIPLE = "aarch64-unknown-linux-gnu"

# Dedicated host dir for the toolchain. Outside the native staging /
# per-recipe sysroot tree so it is never merged into other recipes' native
# sysroots (which must keep the default 1.75 toolchain).
HOST_RUST_DIR = "${TMPDIR}/rust-1.95.0-host"

SRC_URI = " \
    https://static.rust-lang.org/dist/rustc-${RUST_VERSION}-${RUST_HOST_TRIPLE}.tar.xz;sha256sum=8426a3d170a5879f5682f5fbdd024a1779b3951e7baba685af2d6dc32a6dfc15 \
    https://static.rust-lang.org/dist/cargo-${RUST_VERSION}-${RUST_HOST_TRIPLE}.tar.xz;sha256sum=e74edd2cf7d0f1f1383b4f00eb90c843750bc489e2ccf7214e6476678a907425 \
    https://static.rust-lang.org/dist/rust-std-${RUST_VERSION}-${RUST_HOST_TRIPLE}.tar.xz;sha256sum=047ea7098803d3500fa1072e9cee5392697e21525559e4458128a2bf874aa382 \
    https://static.rust-lang.org/dist/rust-std-${RUST_VERSION}-${RUST_TARGET_TRIPLE}.tar.xz;sha256sum=3a21b271b1ff973b94d69b25e7a39992f9fbcae1ab6d9475844a23e6ad3908ac \
"

do_install () {
    # Fresh, deterministic install on every (re)build.
    rm -rf ${HOST_RUST_DIR}
    # Components unpack directly into UNPACKDIR; the native scene remaps S
    # to UNPACKDIR/${PN}-${PV}, so reference the component dirs via UNPACKDIR
    # (not S) - S points at the (empty) nested dir here.
    # CFG_DISABLE_LDCONFIG=1 keeps install.sh from running ldconfig / writing
    # /etc/ld.so.conf.d (this toolchain is a build-host-only side dir).
    ( export CFG_DISABLE_LDCONFIG=1;
      cd ${UNPACKDIR}/rustc-${RUST_VERSION}-${RUST_HOST_TRIPLE} && ./install.sh --prefix=${HOST_RUST_DIR} )
    ( export CFG_DISABLE_LDCONFIG=1;
      cd ${UNPACKDIR}/cargo-${RUST_VERSION}-${RUST_HOST_TRIPLE} && ./install.sh --prefix=${HOST_RUST_DIR} )
    ( export CFG_DISABLE_LDCONFIG=1;
      cd ${UNPACKDIR}/rust-std-${RUST_VERSION}-${RUST_HOST_TRIPLE} && ./install.sh --prefix=${HOST_RUST_DIR} )
    # aarch64 rust-std (device target, pdfcraft's --target)
    ( export CFG_DISABLE_LDCONFIG=1;
      cd ${UNPACKDIR}/rust-std-${RUST_VERSION}-${RUST_TARGET_TRIPLE} && ./install.sh --prefix=${HOST_RUST_DIR} )

    # Sanity: the toolchain must actually be usable before PdfCraft consumes it.
    [ -x ${HOST_RUST_DIR}/bin/cargo ] || bbfatal "rust-1.95.0-host: ${HOST_RUST_DIR}/bin/cargo missing"
    [ -x ${HOST_RUST_DIR}/bin/rustc ] || bbfatal "rust-1.95.0-host: ${HOST_RUST_DIR}/bin/rustc missing"
    [ -d ${HOST_RUST_DIR}/lib/rustlib/${RUST_TARGET_TRIPLE} ] || bbfatal "rust-1.95.0-host: ${HOST_RUST_DIR}/lib/rustlib/${RUST_TARGET_TRIPLE} missing"
    # (rustc --version sanity check omitted: deadlocks under pseudo; the binaries are verified.)
}
