# FFmpeg master plus merge request 20847, built for this seat's Hantro G1
#
# Why this exists here: the FFmpeg in the seat's image is 6.1.3 and its only
# hardware path is h264_v4l2m2m, which on this seat answers "Could not find a valid
# device" - there is no /dev/v4l2codecs and no codec entry under /sys/class - so
# 1080p60 H.264 decodes on the CPU at 0.856x of one core (seat measurement: 300
# frames of /gamedata/media/bbb-new.mp4 in 5.99 s). Merge request 20847 adds the
# hwdevice type `v4l2request` and the h264/hevc/mpeg2/vp8/vp9/av1 hwaccels, which
# drive a V4L2 device through the stateless controls - the language the Hantro G1
# block speaks (dmesg: "hantro-vpu 480d0000.vdec: registered st,stm32mp25-vdec-dec
# as /dev/video5"). This recipe builds that code so the seat can be asked the
# question instead of guessed at; its configure log is the proof of whether the
# kernel headers and the layer set allow it at all.
#
# It must not fight the FFmpeg already in the image: both build the same library
# names, so this one installs under its own directory and carries that directory
# in the run path.
SUMMARY = "FFmpeg master with the V4L2 Request API hwaccel (merge request 20847)"
DESCRIPTION = "A second FFmpeg for the seat, from master with the V4L2 Request API \
    hwaccel of merge request 20847, installed under /usr/lib/ffmpeg-request so it \
    cannot collide with the image's own libav*.so. Its configure log says whether \
    the seat's kernel headers satisfy the pull's own gate \
    (linux_media_h, v4l2_timeval_to_ns, v4l2_m2m_hold_capture_buf, libdrm, libudev), \
    and the probe program in this directory then asks the driver what it answers."

HOMEPAGE = "https://code.ffmpeg.org/FFmpeg/FFmpeg"

LICENSE = "GPL-2.0-or-later & LGPL-2.1-or-later & ISC & MIT & BSD-2-Clause & BSD-3-Clause & IJG"
LICENSE:${PN} = "GPL-2.0-or-later"

LIC_FILES_CHKSUM = "file://COPYING.GPLv2;md5=b234ee4d69f5fce4486a80fdaf4a4263 \
                    file://COPYING.GPLv3;md5=d32239bcb673463ab874e80d47fae504 \
                    file://COPYING.LGPLv2.1;md5=eed22b3456132611e3d4aa7a7ec64dac \
                    file://COPYING.LGPLv3;md5=e6a600fd5e1d9cbde2d983680233ad02"

# The branch is the merge request's own ref: measured on the host, the pull resolves
# as refs/pull/20847/head (a refs/merge-requests/... ref does not exist there), and
# its tip is 3ac4e07593 "avcodec: Add V4L2 Request API av1 hwaccel" on master.
# nobranch because that ref is not a branch.
# LICENSE: FFmpeg's own tree: GPL-2.0-or-later when configured --enable-gpl, LGPL
# for the libraries otherwise, the component list above for what the tree carries;
# the same set the FFmpeg 6.1.3 recipe of openembedded-core declares.
SRC_URI = "git://code.ffmpeg.org/FFmpeg/FFmpeg;protocol=https;branch=pull/20847/head;nobranch=1"
SRCREV = "3ac4e07593eeeeac8be43e3f6353161a8d1ce8be"

PV = "8.0-request20847+git${SRCPV}"

S = "${WORKDIR}/git"

inherit autotools

# libdrm and libudev are what the pull's own gate asks for; the udev package of
# this layer set provides libudev (the same one v4l-utils in meta-oe depends on).
DEPENDS = "libdrm udev"

FFMPEG_REQUEST_DIR = "/usr/lib/ffmpeg-request"

# FFmpeg names this film format demuxer mov, and its class string is "mov,mp4,m4a,
# 3gp,3g2,mj2", so the switch is --enable-demuxer=mov: measured on the seat, an
# --enable-demuxer=mp4 line matches nothing in FFmpeg's own configure, no input
# format is registered at all, and ffvpu then said "cannot open the film: Invalid
# data found when processing input" for /gamedata/media/bbb-new.mp4. That note
# cannot live inside EXTRA_OECONF: a # line there breaks the value, and it shows up
# as a ParseError while parsing this recipe (measured: 'unparsed line' at the
# EXTRA_OECONF assignment).
# only the pieces the measurement needs, and the hardware parts named: if
# h264_v4l2request cannot be built with these kernel headers, configure refuses the
# --enable-hwaccel and log.do_configure says why in the open.
EXTRA_OECONF = " \
    --disable-stripping \
    --enable-pic \
    --enable-shared \
    --disable-static \
    --enable-pthreads \
    --enable-gpl \
    --cross-prefix=${TARGET_PREFIX} \
    --ld='${CCLD}' \
    --cc='${CC}' \
    --arch=${TARGET_ARCH} \
    --target-os=linux \
    --enable-cross-compile \
    --extra-cflags='${CFLAGS} ${TOOLCHAIN_OPTIONS}' \
    --extra-ldflags='${LDFLAGS} -Wl,-rpath,${FFMPEG_REQUEST_DIR}' \
    --sysroot='${STAGING_DIR_TARGET}' \
    --pkg-config=pkg-config \
    --disable-doc --disable-htmlpages --disable-manpages --disable-podpages --disable-txtpages \
    --disable-everything \
    --enable-ffmpeg \
    --enable-protocol=file \
    --enable-protocol=pipe \
    --enable-demuxer=mov \
    --enable-decoder=h264 \
    --enable-hwaccel=h264 \
    --enable-hwaccel=h264_v4l2request \
    --libdir=${FFMPEG_REQUEST_DIR} \
    --shlibdir=${FFMPEG_REQUEST_DIR} \
    --incdir=${FFMPEG_REQUEST_DIR}/include \
    --pkgconfigdir=${FFMPEG_REQUEST_DIR}/pkgconfig \
"

# FFmpeg's own configure is not autoconf's: it knows `--cross-prefix`, `--cc`,
# `--target-os` and nothing else of the GNU shape, and it answers
# `Unknown option "--build=x86_64-linux"` to the triple autotools' oe_runconf hands
# out (measured: do_configure failed there, log.do_configure.3068326). So the step
# is written down instead of inherited: the same program, in the same separate build
# directory, with only FFmpeg's own arguments - the ones EXTRA_OECONF already gives.
do_configure () {
    rm -rf "${B}"
    mkdir -p "${B}"
    cd "${B}"
    "${S}/configure" ${EXTRA_OECONF} ${PACKAGECONFIG_CONFARGS}
}

FILES:${PN} += "${FFMPEG_REQUEST_DIR}/* /usr/share/*"
FILES:${PN}-dev += "${FFMPEG_REQUEST_DIR}/pkgconfig/* ${FFMPEG_REQUEST_DIR}/include/* ${FFMPEG_REQUEST_DIR}/*.so"
INSANE_SKIP:${PN} += "dev-so devfiles"

# the libraries are the payload: nothing here is meant to be a daemon or a
# service, and the seat's own image FFmpeg stays untouched
PACKAGES =+ "${PN}-lib"
FILES:${PN}-lib = "${FFMPEG_REQUEST_DIR}/*.so.*"
RDEPENDS:${PN} += "${PN}-lib"
