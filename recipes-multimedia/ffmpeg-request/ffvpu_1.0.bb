# the Hantro question, asked in C
#
# What this program measures, and why it exists: the seat is an STM32MP257F whose
# Hantro G1 block is live (dmesg: "hantro-vpu 480d0000.vdec: registered st,stm32mp25-vdec-dec
# as /dev/video5", and the module hantro-vpu.ko loads), but the FFmpeg in the image
# (6.1.3) has only h264_v4l2m2m and answers "Could not find a valid device" on this
# kernel, so /gamedata/media/bbb-new.mp4 (1920x1080, 60 fps) decodes on the CPU at
# 0.856x of one core - seat measurement: 300 frames in 5.99 s with the seat's own
# ffmpeg. That is why the film needs the panel pacing it in the first place.
#
# The program asks two things in the open. The kernel, with its own V4L2 ioctls
# (QUERYCAP, S_FMT H264, ENUM_FMT, QUERY_EXT_CTRL on V4L2_CID_STATELESS_H264_SLICE_PARAMS),
# and FFmpeg (which hw device types it was built with, which hardware configurations
# the H.264 decoder offers, and what creating a device on /dev/video5 says word for
# word). Then it decodes the same frames of the same film twice - software and
# hardware - on the wall clock, prints every frame's own position in the film so a
# seek cannot be mistaken for speed, and writes the first frame as a P7 pixmap so
# that a real picture can be seen and not only counted.
SUMMARY = "Probe program: Hantro G1 stateless H.264 decode through FFmpeg, timed"
DESCRIPTION = "Links the FFmpeg of this layer (master plus merge request 20847), \
    asks the seat's Hantro decoder node what it speaks, then decodes the same frames \
    in software and through the hardware path on the wall clock, so the Hantro VPU \
    question is answered with a number instead of a guess."

HOMEPAGE = "https://code.ffmpeg.org/FFmpeg/FFmpeg"

LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://ffvpu.c;md5=8a67df027657cd3cf9202387acef41b7"

# LICENSE: this file is our own probe program, written for this layer and offered
# under MIT so it can sit beside the layer's other seat instruments.
SRC_URI = "file://ffvpu.c"

# Measured: with only DEPENDS on ffmpeg-request, the compiler used the image FFmpeg
# headers (AVCodecContext had `threads`, not `n_threads`), so the probe measured the
# wrong FFmpeg. The private include and library directories come first now, and the
# rpath makes the seat load the same libraries the numbers were taken from.
TARGET_CFLAGS:prepend = "-isystem ${STAGING_DIR_TARGET}/usr/lib/ffmpeg-request/include "
TARGET_LDFLAGS:prepend = "-L${STAGING_DIR_TARGET}/usr/lib/ffmpeg-request -Wl,-rpath,/usr/lib/ffmpeg-request "

PV = "1.0"

S = "${WORKDIR}"
B = "${WORKDIR}/build"

DEPENDS = "ffmpeg-request udev"

do_configure[noexec] = "1"

do_compile() {
    mkdir -p ${B}
    # the libraries of the FFmpeg above live in their own directory, so they are
    # named here rather than left to the image's own FFmpeg 6.1.3
    $CC $CFLAGS ${LDFLAGS} ${S}/ffvpu.c -o ${B}/ffvpu \
        -I${STAGING_DIR_TARGET}${includedir} \
        -L${STAGING_DIR_TARGET}/usr/lib/ffmpeg-request \
        -lavformat -lavcodec -lavutil
}

do_install() {
    install -d ${D}${bindir}
    install -m 0755 ${B}/ffvpu ${D}${bindir}/ffvpu
}

FILES:${PN} = "${bindir}/ffvpu"
RDEPENDS:${PN} += "ffmpeg-request"
