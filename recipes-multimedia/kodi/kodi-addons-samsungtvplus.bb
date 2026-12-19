SUMMARY = "Samsung TV Plus, the free channels of the SlyGuy repository"
DESCRIPTION = "slyguy.samsung.tv.plus 0.2.5 from the SlyGuy repository at slyguy.uk, \
carried together with the two add-ons it needs: script.module.slyguy 0.87.9, which \
is the common code, the settings and the local proxy every SlyGuy add-on runs on, \
and slyguy.dependencies 0.0.30, the Python modules that common code imports. Nothing \
here costs anything to watch: the add-on describes itself as Just free TV, its addon.xml \
asks for no account, and the channels it lists are plain HLS rather than the Widevine \
streams the rest of that repository leans on, so the seat needs no demuxer it does not \
already build and no credential of any kind. The channel list is read when the panel \
asks for it, from i.mjh.nz, and a channel is handed to the seat's board decoder as \
https://jmp2.uk/stvp-<id>, which answers with that station's master.m3u8. Two things \
are patched out below for one reason: both modules declare an import of repository.slyguy, \
which would have Kodi resolve these add-ons against a third-party repository the seat \
does not carry, and the common code's service loop calls check_repo(), which downloads \
that repository's addon.xml and replaces the files on the seat when its timer comes \
round. With the import and the call gone, the seat keeps exactly the versions this \
recipe fetched - general.addonupdates is 0 on the seat anyway, so nothing was updating \
itself, and the patched service simply never asks."

HOMEPAGE = "https://slyguy.uk"

# The three packages say nothing about licensing: their addon.xml carries an empty
# <license/> element, no zip holds a licence file, and slyguy.dependencies bundles a
# score of third-party modules (requests, urllib3, beautifulsoup4, arrow, js2py, pytz,
# ...) none of which ship their licence either. This recipe does not guess one: the
# LicenseRef below names what is actually there - no licence stated - and the
# checksum travels over the addon.xml holding that empty declaration, so the note
# itself rides with the package through do_populate_lic, exactly as the devilutionx
# engine beside this layer does for its own non-standard terms. README.md beside
# this file spells out what that means for a seat carrying these files.
LICENSE = "LicenseRef-SlyGuy-No-License"
NO_GENERIC_LICENSE[LicenseRef-SlyGuy-No-License] = "slyguy.samsung.tv.plus/addon.xml"
LIC_FILES_CHKSUM = " \
    file://slyguy.samsung.tv.plus/addon.xml;md5=ef75028d4ea19568c3a53e03e93efbba \
    file://script.module.slyguy/addon.xml;md5=9c09f22511110ee002ba5ede253a99b7 \
    file://slyguy.dependencies/addon.xml;md5=5081dd8a06c40b9289f2e570fca38913 \
"

SRC_URI = " \
    https://slyguy.uk/.repo/repository.slyguy/slyguy.samsung.tv.plus/slyguy.samsung.tv.plus-0.2.5.zip;name=samsungtvplus \
    https://slyguy.uk/.repo/repository.slyguy/script.module.slyguy/script.module.slyguy-0.87.9.zip;name=slyguycommon \
    https://slyguy.uk/.repo/repository.slyguy/slyguy.dependencies/slyguy.dependencies-0.0.30.zip;name=slyguydependencies \
    file://0001-keep-these-add-ons-at-the-versions-this-recipe-fetched.patch \
"
SRC_URI[samsungtvplus.sha256sum] = "6b366c97bc6679b156ca090332ebec3199adab353881dcba8c0d8c70a899ec1b"
SRC_URI[slyguycommon.sha256sum] = "34d576b2aef22cfab598b880c7ab9fda1aa5374f1ccbba511a4d802021d9e84c"
SRC_URI[slyguydependencies.sha256sum] = "ff651f4ca1a6afb963868dc0a962064236b5c9c726a04b9425e43916fb3cb7f2"

# Pinned, as the rest of this layer pins: the deb has to sort above the copy of
# these four add-ons this NAME already carries on the seat, which was put there
# by hand while the channel list was being read, so that dpkg -i there replaces
# that copy rather than refusing, and the files stop being unowned by dpkg.
PKGR = "r0.1"

S = "${UNPACKDIR}"

inherit allarch

RDEPENDS:${PN} = "kodi"

# Kodi will not enable an add-on whose declared dependencies are absent, so the
# plugin, the common code and the modules all travel in this one package, in the
# shape each zip already has: one directory under addons/ named after its id.
# repository.slyguy is deliberately not carried, and the import of it is what
# the patch above removes: the seat resolves these three add-ons from the
# package manager, not from a third-party repository it does not ship.
do_install() {
    install -d ${D}${nonarch_libdir}/kodi/addons
    for addon in slyguy.samsung.tv.plus \
                 script.module.slyguy slyguy.dependencies; do
        cp -a ${UNPACKDIR}/${addon} ${D}${nonarch_libdir}/kodi/addons/
    done
    # cp -a keeps the build host's own uid on every copied file, and nothing here
    # is compiled, so the whole tree would otherwise ship owned by the uid the
    # build ran under - the same host-contamination answer the YouTube recipe
    # beside this one makes.
    chown -R root:root ${D}${nonarch_libdir}/kodi/addons
}

FILES:${PN} = "${nonarch_libdir}/kodi/addons"
# Nothing here is compiled, so the -dev and -dbg split packages bitbake would
# otherwise offer are empty and are not made at all.
FILES:${PN}-dev = ""
FILES:${PN}-dbg = ""
