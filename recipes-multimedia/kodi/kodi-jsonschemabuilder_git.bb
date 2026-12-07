# The schema expander Kodi runs against its own JSON-RPC service
# descriptions during its build.
#
# It is built here for the build host and for nothing else: when Kodi is
# cross-compiled, the JsonSchemaBuilder compiled for the seat cannot expand
# the service descriptions at build time, and Kodi's cmake says so - it keeps
# the tool as a required build tool and, exactly as it does for the packer
# beside this, wants an external one for the cross case named through
# WITH_JSONSCHEMABUILDER. The sources are that tool's own dir of the same
# pinned tree the player below is pinned to, unchanged: the tree carries
# autotools halves (a configure.ac/Makefile.am pair whose binary keeps the
# plain name that Kodi's finder searches for) and a cmake half whose install
# rule renames the tool after the app name, which is empty at this pin and
# would leave an unusable name - so this recipe builds the autotools halves.
# The tool links nothing beyond the C++ standard library, so no dependency
# has to be named here at all. Numbers of the measurement live in the
# PROOF.md beside this file.

SUMMARY = "Kodi's JsonSchemaBuilder built for the build host, expander of its own JSON-RPC service descriptions"
DESCRIPTION = "Kodi expands its own JSON-RPC service descriptions into a header during its build, with its own JsonSchemaBuilder. A cross-compiled Kodi cannot run the seat-architecture tool there, so this recipe builds the same pinned tree's tools/depends/native/JsonSchemaBuilder for the build host, and the Kodi recipe names it through -DWITH_JSONSCHEMABUILDER. Nothing from this package is installed on the seat."
HOMEPAGE = "https://kodi.tv"
BUGTRACKER = "https://github.com/xbmc/xbmc/issues"

SECTION = "multimedia"

LICENSE = "GPL-2.0+"
# the tool's own license note, GPL-2 with the usual "or any later version"
LIC_FILES_CHKSUM = "file://LICENSE.GPL;md5=a8119afbffe1b8b7cd2e751480b80ad8"

# the same pin as the player's and the packer's: one tree, one commit
# oe-core 6.0 sets BB_GIT_DEFAULT_DESTSUFFIX = "${BP}", so a bare git fetch
# lands in ${UNPACKDIR}/${BP} and the default S already follows it. These two
# recipes reach *into* the checkout (tools/depends/native/...), so the fetch
# keeps an explicit destsuffix to hold the ${UNPACKDIR}/git name they use.
SRC_URI = "git://github.com/xbmc/xbmc.git;protocol=https;branch=Omega;destsuffix=git"
SRCREV = "a3a448d26b8d560a65655dab2cd122994dc4e146"

PV = "21.3+git${SRCPV}"
S = "${UNPACKDIR}/git/tools/depends/native/JsonSchemaBuilder/src"

inherit autotools

# PKGR pinned as the rest of this layer pins.
PKGR = "r0.01"

# what this package owns: the tool itself, under the plain name its Makefile.am
# installs
FILES:${PN} += "${bindir}/JsonSchemaBuilder"

BBCLASSEXTEND = "native"
