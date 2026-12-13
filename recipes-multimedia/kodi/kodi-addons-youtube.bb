SUMMARY = "Kodi's YouTube plugin, with the Python modules it imports"
DESCRIPTION = "plugin.video.youtube 7.4.4 from the Kodi omega repository, together \
with the requests chain it imports (requests, certifi, chardet, idna, urllib3). \
The plugin plays a progressive mp4 stream by default, which is what the seat's \
board decoder handles; its adaptive path needs inputstream.adaptive, which this \
layer does not build, so the addon.xml dependency on it is dropped here (see the \
patch) - with the dependency in place Kodi refuses to enable the plugin at all, \
and the plugin's own default for that path (kodion.video.quality.isa) is off, so \
nothing reaches for the missing demuxer."

# The interpreter question belongs to the Kodi recipe beside this file, and on
# this branch it is answered the other way round: kodi_git.bb:228 states that r0.87
# is "the Python bindings compiled in", built with -DENABLE_PYTHON=ON and the staged
# target interpreter named for cmake's FindPython3, and the deb's own Depends read
# `libpython3.14-1.0 (>= 3.14.7)` and `python3`. A Python plugin therefore has an
# interpreter to run on here. What this comment records is the scarthgap-era
# measurement, kept because PROOF.md beside this file carries it: that build's
# kodi.bin was not linked to libpython at all, and Kodi answered `plugin.video.youtube
# failed to start` for this plugin and for its own bundled service.xbmc.versioncheck
# while every import in addon.xml resolved. The seat-side half still owed on this
# branch is the plugin playing a video - which needs the user's own API key in the
# add-on's settings, never in a commit, log or README.
HOMEPAGE = "https://github.com/anxdpanic/plugin.video.youtube"
LICENSE = "GPL-2.0-only & Apache-2.0 & MPL-2.0 & LGPL-2.1-only & BSD-3-Clause & MIT"
LIC_FILES_CHKSUM = " \
    file://plugin.video.youtube/LICENSES/GPL-2.0-only;md5=e8c1458438ead3c34974bc0be3a03ed6 \
    file://script.module.requests/LICENSE.txt;md5=34400b68072d710fecd0a2940a0d1658 \
    file://script.module.certifi/LICENSE.txt;md5=3c2b7404369c587c3559afb604fce2f2 \
    file://script.module.chardet/LICENSE.txt;md5=a6f89e2100d9b6cdffcea4f398e37343 \
    file://script.module.idna/LICENSE.txt;md5=204c0612e40a4dd46012a78d02c80fb1 \
    file://script.module.urllib3/LICENSE.txt;md5=52d273a3054ced561275d4d15260ecda \
"

SRC_URI = " \
    https://mirrors.kodi.tv/addons/omega/plugin.video.youtube/plugin.video.youtube-7.4.4.zip;name=youtube \
    https://mirrors.kodi.tv/addons/omega/script.module.requests/script.module.requests-2.31.0.zip;name=requests \
    https://mirrors.kodi.tv/addons/omega/script.module.certifi/script.module.certifi-2023.5.7.zip;name=certifi \
    https://mirrors.kodi.tv/addons/omega/script.module.chardet/script.module.chardet-5.1.0.zip;name=chardet \
    https://mirrors.kodi.tv/addons/omega/script.module.idna/script.module.idna-3.10.0.zip;name=idna \
    https://mirrors.kodi.tv/addons/omega/script.module.urllib3/script.module.urllib3-2.2.3.zip;name=urllib3 \
    https://mirrors.kodi.tv/addons/omega/script.module.inputstreamhelper/script.module.inputstreamhelper-0.8.6.zip;name=inputstreamhelper \
    https://mirrors.kodi.tv/addons/omega/script.module.pysocks/script.module.pysocks-1.7.0+matrix.1.zip;name=pysocks \
    file://0001-drop-the-adaptive-demuxer-dependency-the-plugin-does-not-need.patch \
"
SRC_URI[youtube.sha256sum] = "d744e5ba2d2b50924a9fa5624f4d209c2be95b97ef1ad1682cafbed160fb428f"
SRC_URI[requests.sha256sum] = "a5704f0fd7afb4154e1beea9b5f05a002bcd75fa581a1e5fd15ece39bf2bd38a"
SRC_URI[certifi.sha256sum] = "c16d4cd2efe6e57dbb5e8d71a9beb3af213b1e3d717e8b0b24f0cbdc4c645070"
SRC_URI[chardet.sha256sum] = "d5010fc55a9523d86a306ae9e6a8dea0e3248fe079b9ed37280fe86110cd766a"
SRC_URI[idna.sha256sum] = "c4ff34dbfab2736e9214a374d331bd6f558d8b3fea8eb7902e210749509242b3"
SRC_URI[urllib3.sha256sum] = "740b2d63bb50eee9fb35f01c567ec8d3588c5bbd548e2b8d280932be30d82f53"
SRC_URI[inputstreamhelper.sha256sum] = "326ff6182802c7fc3967df254823c84ba39eedacae03b1349eb4acafcb231801"
SRC_URI[pysocks.sha256sum] = "fd043d04eecbd3f34e85a9ff35c4cdab57af8a6d6e6b90317806a0f72685c03b"

# PKGR pinned, as the rest of this layer pins: the deb has to sort above what
# this NAME already carries on the seat, or bitbake fails its version-going-
# backwards QA check and dpkg -i there would refuse rather than replace. The
# recipe rode the implicit r0 until this round, which changes what the package
# contains rather than what it fetches: the copied addon trees are chowned to
# root, so the seat reads root-owned addon files like every other package
# instead of the build host's own uid.
# r0.2 adds the two modules plugin.video.youtube 7.4.4 declares in its own
# addon.xml but this recipe did not carry: script.module.inputstreamhelper and
# script.module.pysocks. Kodi disables an add-on whose dependencies are absent,
# which is why the seat found YouTube installed and disabled. Neither compiles;
# both are copied into addons/ exactly like the rest of the tree.
PKGR = "r0.2"

S = "${UNPACKDIR}"

inherit allarch

RDEPENDS:${PN} = "kodi"

# Every zip holds one addon directory named after its id, which is exactly the
# shape Kodi wants under addons/; nothing here compiles.
do_install() {
    install -d ${D}${nonarch_libdir}/kodi/addons
    for addon in plugin.video.youtube \
                 script.module.requests script.module.certifi script.module.chardet \
                 script.module.idna script.module.urllib3 \
                 script.module.inputstreamhelper script.module.pysocks; do
        cp -a ${UNPACKDIR}/${addon} ${D}${nonarch_libdir}/kodi/addons/
    done
    # cp -a keeps the build host's own uid on every copied file, and nothing here
    # is compiled, so the whole tree would otherwise ship owned by the uid the
    # build ran under: the QA checker says so for each addon.xml it looks at -
    # "is owned by uid 1000, which is not a known uid (host contamination)".
    chown -R root:root ${D}${nonarch_libdir}/kodi/addons
}

FILES:${PN} = "${nonarch_libdir}/kodi/addons"
# Nothing here is compiled, so the -dev and -dbg split packages bitbake would
# otherwise offer are empty and are not made at all.
FILES:${PN}-dev = ""
FILES:${PN}-dbg = ""
