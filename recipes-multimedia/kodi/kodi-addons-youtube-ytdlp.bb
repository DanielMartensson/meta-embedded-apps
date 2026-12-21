SUMMARY = "A lightweight Kodi YouTube add-on: the list is yt-dlp, the film plays on the VPU"
DESCRIPTION = "plugin.video.ytdlp 0.1.0, written in this recipe's files/ directory: a \
small Kodi video plugin that searches YouTube with yt-dlp (--flat-playlist: titles, ids, \
thumbnails; no format extraction) and hands Kodi the watch page of the chosen film as a \
plain internet stream. The seat's playercorefactory rule already gives internet streams \
to /usr/bin/kodi-gst-player, and that app names a YouTube film in a watch address \
(youtubeIdFromAddress in player.cpp), resolves it with yt-dlp - 1080p60 H.264 HLS on the \
reference film - and decodes it with v4l2slh264dec on the VPU, sound included. So this \
add-on does no resolving for playback, asks for no sign-in and no API key, never touches \
YouTube's own API (which answers LOGIN_REQUIRED to the installed plugin.video.youtube \
without an account), and needs no InputStream.Adaptive - the demuxer this layer does not \
build and the only path YouTube offers at 1080p through that plugin (VP9/AV1 or avc1 DASH) \
which the board has no hardware decoder for. The reference film's HLS avc1 1080p60 stream \
is the one the external player was already measured with."
HOMEPAGE = "https://github.com/DanielMartensson/Watermelon-Wine"

LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=19b5c44dd600b05d43b5bb78ad0bd491"

# Plain Python in files/: the add-on is a list of what yt-dlp finds and a hand-off to
# Kodi, not a fetched zip. UNPACKDIR on wrynose, WORKDIR on scarthgap, as the player
# recipe beside this one explains.
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI = "file://plugin.video.ytdlp/"
S = "${UNPACKDIR}/plugin.video.ytdlp"

inherit allarch

# kodi runs it; yt-dlp answers the search list and, inside kodi-gst-player, the film.
RDEPENDS:${PN} = "kodi yt-dlp"

do_install() {
    install -d ${D}${nonarch_libdir}/kodi/addons
    cp -a ${S} ${D}${nonarch_libdir}/kodi/addons/plugin.video.ytdlp
    # cp -a keeps the build user's uid on every copied file; nothing here is
    # compiled, so hand the tree to root or the package carries the host uid.
    chown -R root:root ${D}${nonarch_libdir}/kodi/addons/plugin.video.ytdlp
}

FILES:${PN} = "${nonarch_libdir}/kodi/addons"
# Nothing here is compiled, so the -dev and -dbg split packages bitbake would
# otherwise offer are empty and are not made at all.
FILES:${PN}-dev = ""
FILES:${PN}-dbg = ""
