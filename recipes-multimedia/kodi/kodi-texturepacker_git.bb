# The packer Kodi runs against its own skin textures while it is being built.
#
# It is built here for the build host and for nothing else: when Kodi is
# cross-compiled, the packer compiled for the seat cannot run over the skins at
# build time, and Kodi's own cmake says so - it keeps the packer as a required
# build tool and, for the cross case, wants an external one named by
# WITH_TEXTUREPACKER. This collection's own tools/depends/native tree carries
# the same rule: upstream cross builds pre-build this packer for the host
# against the gif/png/jpeg/lzo halves - all of which this collection has a
# recipe for on the host side. The sources are that tool's own dir of the same
# tree the player below is pinned to, unchanged; the tool's cmake reaches the
# rest of that tree (the XBT texture writer it compiles lives in the tree's
# xbmc/guilib), which is why KODI_SOURCE_DIR is passed to it. Numbers of the
# measurement live in the PROOF.md beside this file.

SUMMARY = "Kodi's TexturePacker built for the build host, as the packer of its own skin textures"
DESCRIPTION = "Kodi packs its skin textures with its own TexturePacker during its build. A cross-compiled Kodi cannot run the seat-architecture packer at build time, so this recipe builds the same pinned tree's tools/depends/native/TexturePacker for the build host, and the Kodi recipe names it through -DWITH_TEXTUREPACKER. Nothing from this package is installed on the seat."
HOMEPAGE = "https://kodi.tv"
BUGTRACKER = "https://github.com/xbmc/xbmc/issues"

SECTION = "multimedia"

LICENSE = "GPL-2.0+"
# checked against the tool's own source file, whose first block is the GPL-2.0+
# header; the tree's LICENSE.md says the same for the whole tree
LIC_FILES_CHKSUM = "file://TexturePacker.cpp;md5=9269948639be26a8ab692a287663297b"

# the same pin as the player's: one tree, one commit
# oe-core 6.0 sets BB_GIT_DEFAULT_DESTSUFFIX = "${BP}", so a bare git fetch
# lands in ${UNPACKDIR}/${BP} and the default S already follows it. These two
# recipes reach *into* the checkout (tools/depends/native/...), so the fetch
# keeps an explicit destsuffix to hold the ${UNPACKDIR}/git name they use.
SRC_URI = "git://github.com/xbmc/xbmc.git;protocol=https;branch=Omega;destsuffix=git \
           file://0001-gifhelper-accept-giflib-6.patch \
          "
SRCREV = "a3a448d26b8d560a65655dab2cd122994dc4e146"

PV = "21.3+git${SRCPV}"
S = "${UNPACKDIR}/git/tools/depends/native/TexturePacker/src"

inherit cmake

# PKGR pinned as the rest of this layer pins.
PKGR = "r0.01"

# the halves the packer links, on the host side (their -native variants are what
# land in the native sysroot the tool's cmake searches)
DEPENDS = "giflib libjpeg-turbo libpng lzo zlib"

# the tool's upstream cmake reaches the tree it lives in: its source list names
# xbmc/guilib/XBTF.cpp and its include flags name xbmc/, so KODI_SOURCE_DIR
# points at the unpacked root of the same pinned tree. ARCH_DEFINES carries the
# TARGET_POSIX switch this tool's posix side needs: its cmdlineargs.h takes a
# windows.h include unless TARGET_POSIX is defined, and its own autotools side
# (Makefile.am: AM_CFLAGS = -DTARGET_POSIX) is exactly what upstream passes on
# posix - Kodi's own cmake feeds the same define to native tools through the
# ARCH_DEFINES its ArchSetup sets, which a standalone tool build never runs
EXTRA_OECMAKE = " -DKODI_SOURCE_DIR=${UNPACKDIR}/git -DARCH_DEFINES=-DTARGET_POSIX"

# what this package owns: the packer itself, under the tool's own cmake install
# rule (RUNTIME DESTINATION bin)
FILES:${PN} += "${bindir}/TexturePacker"

BBCLASSEXTEND = "native"
