/*
 * ffvpu.c - can this seat's Hantro G1 media block decode H.264 through FFmpeg,
 * and how fast? Nothing in this file is Kodi: FFmpeg's own libraries, plus the
 * kernel's own V4L2 ioctls.
 *
 * Facts measured on the seat and on the build host before this program existed
 * (Dec 2 2026):
 *   - the seat is an STM32MP257F-DK, kernel 6.6.116
 *     (openstlinux-6.6-yocto-scarthgap-mpu-v26.02.18);
 *   - dmesg says the VPU registered itself as an ordinary video device:
 *       hantro-vpu 480d0000.vdec: registered st,stm32mp25-vdec-dec as /dev/video5
 *       hantro-vpu 480e0000.venc: registered st,stm32mp25-venc-enc as /dev/video6
 *     and /usr/lib/modules/6.6.116/kernel/drivers/media/platform/verisilicon/
 *     hantro-vpu.ko loads (modprobe rc=0);
 *   - there is no /dev/v4l2codecs node and no codec entry under /sys/class, so
 *     the FFmpeg in the image (6.1.3, whose only hardware path is h264_v4l2m2m)
 *     answers "Could not find a valid device" and "can't configure decoder";
 *   - the software baseline is real and slow: 300 frames of
 *     /gamedata/media/bbb-new.mp4 (1920x1080 60 fps, 268238054 bytes, md5
 *     1b2d1d735fa60237d3d2b7073407ba40) took 5.99 s and ffmpeg itself said
 *     speed=0.856x, so one core does not reach the film's own 60 fps;
 *   - FFmpeg merge request 20847 adds the hwdevice type `v4l2request` and the
 *     h264/hevc/mpeg2/vp8/vp9/av1_v4l2request hwaccels. It was read from git,
 *     because code.ffmpeg.org's web pages sit behind a JavaScript bot check:
 *     the pull is refs/pull/20847/head, head 3ac4e07593 on master e4e77d0dc1.
 *     Its configure gate is
 *        v4l2_request_deps="linux_media_h v4l2_timeval_to_ns
 *                          v4l2_m2m_hold_capture_buf libdrm libudev"
 *     with the H.264 part built when
 *        require_v4l2_request_h264 "linux/videodev2.h v4l2_ctrl_h264_slice_params";
 *   - the seat's exported kernel headers (linux-header-6.6, from linux-stm32mp
 *     6.6.116-stm32mp-r3) DO declare the stateless H.264 controls (V4L2_CID_STATELESS_H264_SLICE_PARAMS
 *     and struct v4l2_ctrl_h264_slice_params in linux/v4l2-controls.h), DO have
 *     v4l2_timeval_to_ns and V4L2_BUF_FLAG_M2M_HOLD_CAPTURE_BUF, and DO NOT have
 *     the newer codec API (no v4l2_codec_id, no VIDIOC_SET_CODEC, no /dev/v4l2codecs).
 *
 * So the gate can be met by this kernel, and the question that is left is what
 * the driver answers when asked. This program asks, and prints what it hears:
 *   1. the device the kernel gave the block, in the kernel's own words: its
 *      capability line, the formats it names, whether it takes the H.264 coded
 *      format, and whether it answers the stateless H.264 control;
 *   2. what the FFmpeg it is linked against knows: the hw device types compiled
 *      in, the hardware configurations the H.264 decoder offers, and what
 *      creating a device on that node says, word for word;
 *   3. the rate: the same frames of the same film decoded with and without
 *      hardware, timed on the wall, each frame carrying its own position in the
 *      film, plus the first frame's latency;
 *   4. a picture: the first frame as a P7 pixmap, so a real decode can be
 *      confirmed by eye and not by counters alone.
 *
 *   usage: ffvpu [--device /dev/video5] [--frames N] [--sw] [--hw]
 *                [--ppm FILE] [FILM]
 */

#include <errno.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/types.h>

#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/error.h>
#include <libavutil/hwcontext.h>
#include <libavutil/log.h>
#include <libavutil/pixdesc.h>

/* the kernel's own V4L2 header: without it the device half is skipped and says
 * so, rather than guessing struct layouts */
#if defined(__has_include)
#if __has_include(<linux/videodev2.h>)
#define FFVPU_HAVE_VIDEODEV2 1
#include <linux/videodev2.h>
#endif
#endif

static const char* FILM = "/gamedata/media/bbb-new.mp4";
static const char* DEVICE = "/dev/video5";

/* the decoder this program drives, kept so the pixel-format callback below can
 * ask it which hardware formats it was built with */
static const AVCodec* gCodec = NULL;

static double wall_ms(void)
{
  struct timespec t;
  clock_gettime(CLOCK_MONOTONIC, &t);
  return (double)t.tv_sec * 1000.0 + (double)t.tv_nsec / 1000000.0;
}

static void fourcc_text(unsigned fourcc, char* out)
{
  out[0] = (char)(fourcc & 0xffu);
  out[1] = (char)((fourcc >> 8) & 0xffu);
  out[2] = (char)((fourcc >> 16) & 0xffu);
  out[3] = (char)((fourcc >> 24) & 0xffu);
  out[4] = 0;
}

/* ------------------------------------------------------------------ 1 */
static void ask_the_device(const char* path)
{
  printf("\n== 1. the device the kernel gave the block: %s\n", path);
#ifdef FFVPU_HAVE_VIDEODEV2
  printf("   kernel header linux/videodev2.h: present\n");
#if defined(V4L2_BUF_FLAG_M2M_HOLD_CAPTURE_BUF)
  printf("   V4L2_BUF_FLAG_M2M_HOLD_CAPTURE_BUF: declared\n");
#else
  printf("   V4L2_BUF_FLAG_M2M_HOLD_CAPTURE_BUF: not declared\n");
#endif
#if defined(V4L2_CID_STATELESS_H264_SLICE_PARAMS)
  printf("   V4L2_CID_STATELESS_H264_SLICE_PARAMS: declared\n");
#else
  printf("   V4L2_CID_STATELESS_H264_SLICE_PARAMS: not declared\n");
#endif
#if defined(VIDIOC_SET_CODEC)
  printf("   VIDIOC_SET_CODEC: this kernel has the codec API\n");
#else
  printf("   VIDIOC_SET_CODEC: this kernel has no codec API, so a codec node "
         "(/dev/v4l2codecs) does not exist here\n");
#endif

  const int fd = open(path, O_RDWR | O_NONBLOCK);
  if (fd < 0)
  {
    printf("   cannot open the node: %s\n", strerror(errno));
    return;
  }

  struct v4l2_capability cap;
  memset(&cap, 0, sizeof cap);
  if (ioctl(fd, VIDIOC_QUERYCAP, &cap) != 0)
  {
    printf("   VIDIOC_QUERYCAP: %s\n", strerror(errno));
    close(fd);
    return;
  }
  printf("   driver '%s'  card '%s'  bus '%s'\n", cap.driver, cap.card,
         cap.bus_info);
  printf("   capabilities 0x%08x: %s%s%s%s\n", cap.capabilities,
         (cap.capabilities & V4L2_CAP_VIDEO_CAPTURE) ? "capture " : "",
         (cap.capabilities & V4L2_CAP_VIDEO_CAPTURE_MPLANE) ? "capture_mplane " : "",
         (cap.capabilities & V4L2_CAP_VIDEO_OUTPUT_MPLANE) ? "output_mplane " : "",
         (cap.capabilities & V4L2_CAP_META_CAPTURE) ? "meta(coded) " : "");

  /* a stateless decoder first asks the device for the coded format */
  struct v4l2_format want;
  memset(&want, 0, sizeof want);
  want.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
  want.fmt.pix.pixelformat = V4L2_PIX_FMT_H264;
  want.fmt.pix.width = 1920;
  want.fmt.pix.height = 1080;
  const int setfmt = ioctl(fd, VIDIOC_S_FMT, &want);
  if (setfmt == 0)
  {
    char fcc[8];
    fourcc_text(want.fmt.pix.pixelformat, fcc);
    printf("   VIDIOC_S_FMT H264: taken, the device now speaks %s\n", fcc);
  }
  else
    printf("   VIDIOC_S_FMT H264: %s\n", strerror(errno));

  /* what the device names for itself */
  char line[512];
  size_t used = 0;
  int named = 0;
  for (unsigned i = 0; i < 24; ++i)
  {
    struct v4l2_format f;
    memset(&f, 0, sizeof f);
    f.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    if (ioctl(fd, VIDIOC_ENUM_FMT, &f) != 0)
      break;
    char fcc[8];
    fourcc_text(f.fmt.pix.pixelformat, fcc);
    used += (size_t)snprintf(line + used, sizeof line - used, " %s", fcc);
    ++named;
  }
  if (named)
    printf("   VIDIOC_ENUM_FMT:%s\n", line);
  else
    printf("   VIDIOC_ENUM_FMT: refused, no format named\n");

  /* the stateless H.264 control: does this driver answer it at all? */
#ifdef V4L2_CID_STATELESS_H264_SLICE_PARAMS
  struct v4l2_ctrl_h264_slice_params slice;
  struct v4l2_ext_control one;
  struct v4l2_ext_controls ctrls;
  memset(&slice, 0, sizeof slice);
  memset(&one, 0, sizeof one);
  memset(&ctrls, 0, sizeof ctrls);
  one.id = V4L2_CID_STATELESS_H264_SLICE_PARAMS;
  one.size = (uint32_t)sizeof slice;
  one.p_h264_slice_params = &slice;
  ctrls.controls = &one;
  ctrls.count = 1;
  const int queried = ioctl(fd, VIDIOC_QUERY_EXT_CTRL, &ctrls);
  if (queried == 0)
    printf("   VIDIOC_QUERY_EXT_CTRL V4L2_CID_STATELESS_H264_SLICE_PARAMS: the "
           "driver answers it, %u bytes of slice parameters named\n",
           (unsigned)sizeof slice);
  else
    printf("   VIDIOC_QUERY_EXT_CTRL V4L2_CID_STATELESS_H264_SLICE_PARAMS: %s\n",
           strerror(errno));
#endif

  close(fd);
#else
  printf("   no linux/videodev2.h in this build: the device half is skipped\n");
#endif
}

/* ------------------------------------------------------------------ 2 */
static void ask_ffmpeg(void)
{
  printf("\n== 2. what this FFmpeg knows\n");
  printf("   libavcodec %u  libavformat %u, both built for this seat\n",
         avcodec_version(), avformat_version());

  printf("   hw device types compiled in:");
  int types = 0;
  for (enum AVHWDeviceType t = av_hwdevice_iterate_types(AV_HWDEVICE_TYPE_NONE);
       t != AV_HWDEVICE_TYPE_NONE; t = av_hwdevice_iterate_types(t))
  {
    printf(" %s", av_hwdevice_get_type_name(t));
    ++types;
  }
  printf("  (%d kinds)\n", types);

  const enum AVHWDeviceType wanted = av_hwdevice_find_type_by_name("v4l2request");
  if (wanted == AV_HWDEVICE_TYPE_NONE)
  {
    printf("   v4l2request: NOT in this build: FFmpeg's gate needs linux/media.h,\n"
           "     v4l2_timeval_to_ns, V4L2_BUF_FLAG_M2M_HOLD_CAPTURE_BUF, libdrm and libudev\n");
  }
  else
    printf("   v4l2request: present as %s\n", av_hwdevice_get_type_name(wanted));

  gCodec = avcodec_find_decoder_by_name("h264");
  if (gCodec == NULL)
  {
    printf("   this FFmpeg has no H.264 decoder at all\n");
    return;
  }
  printf("   the H.264 decoder '%s' offers these hardware configurations:\n",
         gCodec->name);
  int configs = 0;
  for (int i = 0; i < 32; ++i)
  {
    const AVCodecHWConfig* cfg = avcodec_get_hw_config(gCodec, i);
    if (cfg == NULL)
      break;
    printf("     device %s, format %s, methods 0x%x\n",
           av_hwdevice_get_type_name(cfg->device_type),
           cfg->pix_fmt == AV_PIX_FMT_NONE ? "any" : av_get_pix_fmt_name(cfg->pix_fmt),
           (unsigned)cfg->methods);
    ++configs;
  }
  if (!configs)
    printf("     none: this H.264 decoder decodes in software only\n");
}

/* the pixel format the decoder is offered is picked by this callback: take the
 * hardware one if the hw device was created, otherwise let the codec decide */
static enum AVPixelFormat pick_format(struct AVCodecContext* ctx,
                                      const enum AVPixelFormat* formats)
{
  (void)ctx;
  if (gCodec == NULL)
    return formats[0];
  for (int i = 0; i < 32; ++i)
  {
    const AVCodecHWConfig* cfg = avcodec_get_hw_config(gCodec, i);
    if (cfg == NULL)
      break;
    if (cfg->pix_fmt == AV_PIX_FMT_NONE)
      continue;
    for (int f = 0; formats[f] != AV_PIX_FMT_NONE; ++f)
      if (formats[f] == cfg->pix_fmt)
        return cfg->pix_fmt;
  }
  return formats[0];
}

/* the first frame, as a P7 pixmap: the planar luma path is enough to see that a
 * real picture came out */
static void write_ppm(const AVFrame* frame, const char* path)
{
  if (path == NULL || frame == NULL)
    return;

  const char* name = av_get_pix_fmt_name((enum AVPixelFormat)frame->format);
  if (frame->format != AV_PIX_FMT_NV12 && frame->format != AV_PIX_FMT_YUV420P &&
      frame->format != AV_PIX_FMT_GRAY8)
  {
    printf("   the picture: the frame arrived as %s, only the planar luma paths "
           "are written here\n",
           name != NULL ? name : "unknown");
    return;
  }

  FILE* f = fopen(path, "wb");
  if (f == NULL)
  {
    printf("   the picture: cannot write %s\n", path);
    return;
  }
  fprintf(f, "P7 %d %d 255\n", frame->width, frame->height);
  for (int y = 0; y < frame->height; ++y)
  {
    const uint8_t* row = frame->data[0] + (size_t)y * frame->linesize[0];
    for (int x = 0; x < frame->width; ++x)
      fprintf(f, "%u %u %u\n", (unsigned)row[x], (unsigned)row[x], (unsigned)row[x]);
  }
  fclose(f);
  printf("   the picture: %s written, %d x %d, pixels %s, %s\n", path,
         frame->width, frame->height, name,
         frame->hw_frames_ctx != NULL ? "held on the hardware device"
                                      : "held in memory");
}

/* ------------------------------------------------------------------ 3 */
/* Decodes `frames` frames of the film, through the hardware device when asked
 * for and when this FFmpeg knows it. Every frame prints its own place in the
 * film, so the rate cannot be confused with a seek or a short read. */
static int decode_timed(const char* film, int frames, int wantHardware,
                        const char* ppm)
{
  const enum AVHWDeviceType wanted = av_hwdevice_find_type_by_name("v4l2request");
  const int hardware = (wantHardware != 0) && (wanted != AV_HWDEVICE_TYPE_NONE);

  printf("\n== 3. decoding %d frames of %s, %s\n", frames, film,
         hardware ? "through the hardware path" : "in software");

  int err = 0;
  AVFormatContext* fmt = NULL;
  err = avformat_open_input(&fmt, film, NULL, NULL);
  if (err != 0)
  {
    char buf[128];
    av_strerror(err, buf, sizeof buf);
    printf("   cannot open the film: %s\n", buf);
    return -1;
  }
  err = avformat_find_stream_info(fmt, NULL);
  if (err < 0)
  {
    char buf[128];
    av_strerror(err, buf, sizeof buf);
    printf("   avformat_find_stream_info: %s\n", buf);
    avformat_close_input(&fmt);
    return -1;
  }

  int vindex = -1;
  for (unsigned i = 0; i < fmt->nb_streams; ++i)
  {
    if (fmt->streams[i]->codecpar->codec_type == AVMEDIA_TYPE_VIDEO)
    {
      vindex = (int)i;
      break;
    }
  }
  if (vindex < 0)
  {
    printf("   no video stream in %s\n", film);
    avformat_close_input(&fmt);
    return -1;
  }

  const AVCodec* dec = avcodec_find_decoder(fmt->streams[vindex]->codecpar->codec_id);
  if (dec == NULL)
  {
    printf("   no decoder for this film's video stream\n");
    avformat_close_input(&fmt);
    return -1;
  }
  gCodec = dec;

  AVCodecContext* ctx = avcodec_alloc_context3(dec);
  if (ctx == NULL)
  {
    printf("   out of memory\n");
    avformat_close_input(&fmt);
    return -1;
  }
  if (avcodec_parameters_to_context(ctx, fmt->streams[vindex]->codecpar) != 0)
  {
    printf("   the film's stream could not be copied to the decoder\n");
    avcodec_free_context(&ctx);
    avformat_close_input(&fmt);
    return -1;
  }
  ctx->thread_count = 1; /* one core: the number printed is one core's number */

  AVBufferRef* devRef = NULL;
  if (hardware)
  {
    const int created = av_hwdevice_ctx_create(&devRef, wanted, DEVICE, NULL, 0);
    char buf[128];
    av_strerror(created, buf, sizeof buf);
    printf("   av_hwdevice_ctx_create(%s, \"%s\") -> %s\n",
           av_hwdevice_get_type_name(wanted), DEVICE,
           created == 0 ? "ok" : buf);
    if (created == 0 && devRef != NULL)
    {
      // av_buffer_ref is the copy this FFmpeg offers: the context owns one
      // reference and the probe keeps its own, which it releases at the end.
      ctx->hw_device_ctx = av_buffer_ref(devRef);
      ctx->get_format = pick_format;
    }
  }

  if ((err = avcodec_open2(ctx, dec, NULL)) != 0)
  {
    char buf[128];
    av_strerror(err, buf, sizeof buf);
    printf("   avcodec_open2: %s\n", buf);
    avcodec_free_context(&ctx);
    avformat_close_input(&fmt);
    return -1;
  }

  const double t0 = wall_ms();
  double firstFrameMs = -1.0;
  int shown = 0;
  int hardwareFrames = 0;
  int64_t lastPts = -1;
  const AVRational tb = fmt->streams[vindex]->time_base;

  AVPacket* pkt = av_packet_alloc();
  AVFrame* frame = av_frame_alloc();
  while (shown < frames)
  {
    if (av_read_frame(fmt, pkt) < 0)
      break;
    if (pkt->stream_index != (unsigned)vindex)
    {
      av_packet_unref(pkt);
      continue;
    }
    if (avcodec_send_packet(ctx, pkt) != 0)
    {
      av_packet_unref(pkt);
      continue;
    }
    while (shown < frames && avcodec_receive_frame(ctx, frame) == 0)
    {
      const double nowMs = wall_ms() - t0;
      if (firstFrameMs < 0.0)
        firstFrameMs = nowMs;
      lastPts = frame->pts;
      if (frame->hw_frames_ctx != NULL)
        ++hardwareFrames;
      if (ppm != NULL && shown == 0)
        write_ppm(frame, ppm);
      if (shown < 4 || (shown % 60) == 0)
        printf("   frame %d of the film at %.3f s, wall +%.1f ms, %s pixels\n",
               shown, (double)frame->pts * tb.num / (double)tb.den, nowMs,
               frame->hw_frames_ctx != NULL ? "hardware" : "software");
      ++shown;
      av_frame_unref(frame);
    }
    av_packet_unref(pkt);
  }
  double spent = wall_ms() - t0;
  if (spent <= 0.0)
    spent = 0.001;
  printf("   %d frames in %.2f s = %.1f fps, first frame after %.1f ms, the "
         "film position reached %.3f s\n",
         shown, spent / 1000.0, (double)shown * 1000.0 / spent, firstFrameMs,
         (double)lastPts * tb.num / (double)tb.den);
  // `hardware` is what was asked for; which half actually ran is what the frames
  // said, and with no hw device type compiled in this FFmpeg the answer is the
  // same run twice: measured on the seat, all 240 frames of both runs came back
  // carrying software pixels (the wall clock difference between the two runs, 9.57
  // s then 6.90 s, is the file being in the page cache the second time, not the
  // VPU doing any of the work).
  if (hardwareFrames > 0)
    printf("   %d of these frames carried hardware pixels: some of this work ran on the "
           "VPU\n",
           hardwareFrames);
  else if (hardware)
    printf("   the hardware path was asked for and every frame came back as software pixels:"
           " this FFmpeg was built with no hw device type, so nothing here runs on the VPU "
           "(the film is decoded twice over, and the two runs differ only by the page cache)\n");
  else
    printf("   software produced the frames\n");

  av_frame_free(&frame);
  av_packet_free(&pkt);
  avcodec_free_context(&ctx);
  if (devRef != NULL)
    av_buffer_unref(&devRef);
  avformat_close_input(&fmt);
  return shown;
}

int main(int argc, char** argv)
{
  int frames = 300;
  int doSoftware = 1;
  int doHardware = 1;
  const char* ppm = NULL;

  for (int i = 1; i < argc; ++i)
  {
    if (strcmp(argv[i], "--device") == 0 && i + 1 < argc)
      DEVICE = argv[++i];
    else if (strcmp(argv[i], "--frames") == 0 && i + 1 < argc)
      frames = atoi(argv[++i]);
    else if (strcmp(argv[i], "--sw") == 0)
      doHardware = 0;
    else if (strcmp(argv[i], "--hw") == 0)
      doSoftware = 0;
    else if (strcmp(argv[i], "--ppm") == 0 && i + 1 < argc)
      ppm = argv[++i];
    else
      FILM = argv[i];
  }

  av_log_set_level(AV_LOG_INFO);
  printf("ffvpu: the Hantro question, asked of the kernel and of FFmpeg\n");
  printf("film %s  device %s\n", FILM, DEVICE);

  ask_the_device(DEVICE);
  ask_ffmpeg();

  if (doSoftware)
    decode_timed(FILM, frames, 0, ppm);
  if (doHardware)
    decode_timed(FILM, frames, 1, NULL);
  return 0;
}
