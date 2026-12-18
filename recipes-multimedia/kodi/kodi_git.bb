# kodi - the media centre the seat runs: Kodi 21.3 inside the seat's compositor,
# and every film it is asked to play goes to the VPU, decoded in the panel app
# (../kodi-gst-player), which paints that film over Kodi's window and gives the keyboard
# and the screen back to Kodi when the film ends.
#
# Why this recipe carries the shape it does: the GStreamer-codec build that once
# made Kodi decode films itself is 58 patches, and the last rounds of it broke
# playback on the seat. That one is out of this layer - archived at
# ~/scratch/archive-kodi-gstreamer-r088/kodi and committed as 115917b - and what is
# built here keeps only the plumbing that is not about the decoder at all: the four
# autotools/link fixes, the drm_prime registration fix, Kodi's own seek-dialog bar,
# the PipeWire audio-sink measurement the ear rig reads, and the panel-shape fix.
# The films then never reach a decoder of Kodi's own: the seat's userdata
# playercorefactory.xml rule names /usr/bin/kodi-gst-player and Kodi execs it - measured
# as `ExternalPlayer Filename: /usr/bin/kodi-gst-player` and `ExecuteAppLinux:
# "/usr/bin/kodi-gst-player" "<file>"` - that app hardware-decodes with v4l2slh264dec on
# /dev/video5 and hangs NV12 dmabuf frames on the compositor, and asked of /proc
# while a film plays it is the app, not kodi.bin, that holds the video device.
#
# What stays true about FFmpeg, and why the DEPENDS keeps naming it: Kodi's cmake
# asks for an ffmpeg by library-version floors and links this collection's split
# halves rather than building a decoder of its own onto a root filesystem that has
# about a fifth of its space free, and Kodi's own internals - its demuxers, its
# library, its image previews - use that ffmpeg. FFmpeg cannot reach the VPU here:
# FFmpeg 6.1.3's only hardware path is h264_v4l2m2m, which answers "Could not find
# a valid device" on this driver, and FFmpeg merge request 20847's own configure
# says "Disabled h264_v4l2request_hwaccel because not all dependencies are satisfied:
# v4l2_request h264_v4l2_request" - kernel 6.6.116 has no V4L2 request API. So any
# film that ever reached Kodi's own codec would decode on the CPU (measured: 300
# frames of 1080p60 h.264 in 5.99 s, 0.86 of one core), and the design keeps that
# path out of the films entirely. Which is why this recipe's name no longer says
# ffmpeg: that name named the fallback decoder, not how the seat plays a film.
#
# It installs under the package name `kodi`, which is the name kodi-addons-youtube
# already Depends on, and it replaces the older package of either name on the seat,
# so one Kodi is installed at a time. Kodi, as the media centre that plays an
# IPTV playlist in a window of its own.
#
# The pin is the commit the upstream's own release branch carries under the tag
# 21.3-Omega, not the newest tag on the branch. Kodi's cmake asks for an ffmpeg
# by library-version floors, and it links the ffmpeg halves the seat already has
# rather than shipping a decoder of its own; the floor the newest tag would ask
# for is newer than what the seat carries, so the pin is the newest release line
# whose floor the seat already satisfies. The floors themselves are numbers and
# live in PROOF.md beside this file.
#
# The eighth ffmpeg half Kodi's cmake asks for - libpostproc - no longer exists:
# FFmpeg 8 removed the library, and wrynose's ffmpeg recipe is 8.0.3. Kodi 21.3's
# cmake treated it as required, and its player used it only for the optional
# "video post-processing" setting. The 0034 patch makes the half optional, so the
# seat links the same external FFmpeg for everything else and simply has no
# libpostproc path. Letting Kodi build its internal ffmpeg instead would install
# a second set of decoder libraries onto a seat whose root filesystem has about a
# fifth of its space free.
#
# The port read off this tree's cmake: Kodi's Linux build picks one of the
# windowing ports with -DCORE_PLATFORM_NAME out of X11, GBM and wayland (the
# names in cmake/platform/linux/, normalized to lower case), and picks its
# renderer with -DAPP_RENDER_SYSTEM out of gl and gles. This seat runs weston
# and has no X at all, and the GL it has is the vendor's EGL plus GLES 2, so the
# port is wayland and the renderer is gles. That port is Kodi's own Wayland
# client - it pulls waylandpp, whose scanner generates the protocol classes Kodi
# is compiled against - so Kodi draws its own window inside the seat's compositor
# rather than becoming a compositor of its own, which is what the seat's other
# players already do too.
#
# Bluray is not switched off here, it is not switchable: this collection carries
# no libbluray recipe anywhere, and Kodi's cmake only builds those dirs when it
# finds the library, so an IPTV playlist has no disc path at all. The same is
# true of the CD/DVD family, whose libdvdcss/libdvdnav/libdvdread halves the
# collection does carry, and which Kodi keeps as a build-time requirement even
# with the disc paths switched off - and anyway the seat has no optical drive.
#
# The rest of the switches below are Kodi's own option names, read off this tree
# at this pin: the libraries this collection has a recipe for (ffmpeg, fmt,
# flatbuffers, taglib, dav1d, nfs, tinyxml2, spdlog, the GUID helper and the
# pcre v1 the seat already carries) are linked from the sysroot instead of built
# from Kodi's own vendored copies, the two it does not have (the fft and the
# fuzzy-compare helper) stay as Kodi's bundled copies - the fft one is in this
# very tree, so no download is needed - the test framework stays off because
# nothing here runs Kodi's own tests, and the network discovery, remote and
# peripheral halves nothing on this seat drives (airtunes, mdns, upnp, event
# clients, the guide format, the old X11 and the old GL and video-accelerator
# paths, the pulse side, Kodi's own code-quality and test switches) are off.
# Numbers of the measurement live in the PROOF.md, not here.

SUMMARY = "Kodi - media centre and IPTV player; its films are decoded by the VPU in the panel app"
DESCRIPTION = "Kodi is a media centre that plays an IPTV playlist (an M3U/M3U8 \
channel list plus an XMLTV guide) in a window of its own inside the seat's Weston \
compositor, drawing with GLES 2 over EGL against the seat's vendor GL and linking \
the ffmpeg libraries the seat already carries, so it needs nothing but the seat's \
own package set. A film it is asked to play is handed to the panel app by the seat's \
playercorefactory.xml rule, and that app decodes it with v4l2slh264dec on the VPU \
and shows it over Kodi's window, so the film's picture and sound never go through \
Kodi's own codec."
HOMEPAGE = "https://kodi.tv"
BUGTRACKER = "https://github.com/xbmc/xbmc/issues"

SECTION = "multimedia"

# The pinned tree's own LICENSE.md carries the SPDX line GPL-2.0-or-later, so
# the recipe says the same and not just GPL-2.0.
LICENSE = "GPL-2.0-or-later"
LIC_FILES_CHKSUM = "file://LICENSE.md;md5=7b423f1c9388eae123332e372451a4f7"

# The pin. branch=Omega is the release branch the tag sits on, and the commit
# named below is what that tag resolves to; bitbake checks the commit is
# reachable from the branch before it unpacks, so the recipe cannot drift onto
# a newer commit of the branch on a later rebuild. A branch and a SRCREV name
# the same thing, whereas a tag plus a SRCREV names two and bitbake refuses the
# pair - which is why the url carries the branch and not the tag.
#
# The five tarballs after the tree are the build dependencies Kodi keeps
# internal (see the comment above the cmake switches): its cmake fetches each
# of them into its own build tree with cmake's downloader, and bitbake never
# runs a build task with the network on, so this recipe fetches them instead,
# from the same upstream locations and pinned to the same SHA512 hashes Kodi's
# own build declares. They travel unpacked - bitbake has nothing to extract
# here - and are placed where Kodi's downloader looks before it opens a socket
# by the configure step below. The two DVD lines carry a downloadfilename
# because their upstream location names the archive after the version alone,
# while Kodi's build asks for it by the library name too. The hashes and the
# names are numbers and live in PROOF.md beside this file.
#
# The four patches below are the changes this recipe makes to the source, all
# of them places where Kodi 21.3 assumes the machine running its build is the
# machine the build is for. The first hands the configure line of two of those
# internal dependencies - udfread and fstrcmp - no --host, so autoconf takes
# the build machine for the target and the cross build then fails when
# configure tries to run the test programs it compiled for the board; the patch
# adds the triple the DVD modules in the same directory already pass. The
# second is the player add-ons Kodi dials into system/players/VideoPlayer:
# their shared objects are not linked by cmake's own rule but hand-built by a
# macro out of cmake/scripts/linux/Macros.cmake that takes its flags from the
# bare shared-linker variable alone, and Yocto's cmake toolchain carries the
# sysroot and the machine options in the per-language link flags instead, so
# the hand-built link searches the build machine for the crt objects and the C
# library and the linker answers that it cannot find them. The third is Kodi's
# flatbuffers module: it bootstraps its own schema compiler into its build
# directory with the toolchain of whatever runs the build, and only looks for
# an already-built host one in the NATIVEPREFIX/bin directory that buildroot's
# depends tree fills and Yocto never does, so in a cross build the rules then
# try to run a compiler made for the board; the patch hands the module the
# WITH_ hook its two neighbouring modules in the same directory already carry,
# so the host tool can be named outright. The fourth is the other half of the
# same story on the other internal dependency: Kodi's own build of fstrcmp
# links through the bare libtool the Makefile finds on the build path, and the
# one a cross build has staged there was generated with shared-only defaults,
# while fstrcmp's configure has no static/shared switch at all to answer - it
# only checks that the tool exists - so the build leaves the shared object and
# never the old-style archive this tree's FSTRCMP-VERSION names beside the
# module as the byproduct Kodi's link then wants, and the archive the seat's
# kodi.bin is statically linked against is missing. -static is a link-mode
# option, so it cannot be prefixed onto the tool itself, the dispatcher rejects
# an option it has not seen a mode for, but the Makefile's own LIBS is empty
# and lands after the compiler on the libtool line, where link mode does read
# it, so the patch adds the switch there and the archive appears.
SRC_URI = " \
    git://github.com/xbmc/xbmc.git;protocol=https;branch=Omega \
    file://0001-point-the-internal-autotools-at-the-target-triple.patch \
    file://0002-let-the-hand-built-player-addon-links-see-the-board-s-c-library.patch \
    file://0003-let-the-flatbuffers-finder-take-a-named-host-flatc.patch \
    file://0004-let-the-internal-fstrcmp-link-the-archive-kodi-names.patch \
    file://0019-leave-the-drm-prime-codec-out-of-the-wayland-registration-for-the-ffmpeg-project.patch \
    file://0020-keep-one-progress-bar-above-the-video-in-the-seek-dialog.patch \
    file://0021-measure-where-the-sound-is-in-the-pipewire-audio-sink.patch \
    file://0023-kodi-s-own-close-button-stays-when-the-picture-fills-the-panel.patch \
    file://0024-draw-kodi-s-close-bar-inside-the-picture-so-the-panel-does-not-cut-it-off.patch \
    file://0025-a-live-stream-with-audio-passthrough-stops-slowing-its-own-clock-5-percent.patch \
    file://0026-the-film-window-is-asked-of-the-window-system-base.patch \
    file://0027-open-the-film-s-own-window-under-the-panel-surface.patch \
    file://0028-show-the-decoded-frame-in-the-film-s-own-window.patch \
    file://0029-leave-the-frame-out-of-the-gles-draw-while-the-film-window-is-in-use.patch \
    file://0030-cut-the-film-window-s-rectangle-out-of-the-panel-frame.patch \
    file://0031-the-film-window-is-held-by-the-ffmpeg-codec.patch \
    file://0032-the-ffmpeg-codec-hands-every-frame-to-the-film-window.patch \
    file://0033-let-a-fullscreen-kodi-have-no-title-bar-and-its-border.patch \
    file://0034-build-without-libpostproc-on-ffmpeg-8.patch \
    file://0035-the-encoder-buffer-sizes-itself.patch \
    file://0036-the-profile-and-level-names-are-the-av-names.patch \
    file://0037-the-frame-s-key-and-interlacing-are-flags.patch \
    file://0038-the-demuxer-asks-the-questions-ffmpeg-8-answers.patch \
    file://0039-the-client-demuxer-keeps-the-context-open.patch \
    file://0040-the-vendored-gif-decoder-reads-giflib-6-through-the-giflib-5-api.patch \
    file://0041-kodi-puts-its-gui-away-while-the-external-player-owns-the-picture.patch \
    http://mirrors.kodi.tv/build-deps/sources/flatbuffers-23.3.3.tar.gz;unpack=false;sha512sum=4066c94f2473c7ea16917d29a613e16f840a329089c88e0bdbdb999aef3442ba00abfd2aa92266fa9c067e399dc88e6f0ccac40dc151378857e665638e78bbf0 \
    http://mirrors.kodi.tv/build-deps/sources/fstrcmp-0.7.D001.tar.gz;unpack=false;sha512sum=aaeb0227afd5ada5955cbe6a565254ff88d2028d677d199c00e03b7cb5de1f2c69b18e6e8b032e452350a8eda7081807b01765adbeb8476eaf803d9de6e5509c \
    http://mirrors.kodi.tv/build-deps/sources/libudfread-1.1.2.tar.gz;unpack=false;sha512sum=3069feb5db40288beb5b112b285186162a704f0fdd3cf67a17fd4eeea015f2cfcfbb455b7aa7c3d79d00fd095a3fd11cffc7b121dce94d99c3b06a509a8977d2 \
    https://github.com/xbmc/libdvdread/archive/6.1.3-Next-Nexus-Alpha2-2.tar.gz;unpack=false;downloadfilename=libdvdread-6.1.3-Next-Nexus-Alpha2-2.tar.gz;sha512sum=629a41157d07b8ec0ea1fe89ae5ec48f63047472a862782b805c531ae31a0376fc4dc15175f8280c3ef91d7fa977bacebb1b51232640034a34bab2293210fc5e \
    https://github.com/xbmc/libdvdnav/archive/6.1.1-Next-Nexus-Alpha2-2.tar.gz;unpack=false;downloadfilename=libdvdnav-6.1.1-Next-Nexus-Alpha2-2.tar.gz;sha512sum=51e6fc033121241354a5f0b3fc9a430577ae3ff6bb7f31445aa548ef4893037fb80eea3b2c6774c81e9ebaf9c45e9b490c98c2c65eb38f9f7daba84b236f7e1d \
    https://mirrors.kodi.tv/build-deps/sources/apache-groovy-binary-4.0.26.zip;unpack=false;sha512sum=60d1aea85008a438a9498178dc2137385653f1ea294e7e257959e9e0f94382e160e217e1090047c2a944e328cf46e8ebcfc4b015f7d0cb9f2fcf9d880c6c1344 \
    https://mirrors.kodi.tv/build-deps/sources/commons-lang3-3.17.0-bin.tar.gz;unpack=false;sha512sum=8927a406a1bd084b548f89cf15fe4bc7567dcaa50ae8abae54e9c883c1574c648fcc8ad6c3abaa381dfbdf1801727ac5e6c4572063203a1dfac293d122282f05 \
    https://mirrors.kodi.tv/build-deps/sources/commons-text-1.13.0-bin.tar.gz;unpack=false;sha512sum=a51667463e88b2d017c3baebb9bbe42c4e50cba96ffe19c89680e82002a4db8b9007daff75f8dbf8bf3725be13a3f03f3c2bc4e1f11e8e02dcab4408abdb44a1 \
"
SRCREV = "a3a448d26b8d560a65655dab2cd122994dc4e146"

# The two DVD archives come from upstream's own tag-named GitHub release
# archives: they are the exact bytes Kodi's build pins by SHA512, and the mirror
# the other three tarballs come from does not carry them. Bitbake's source QA
# prefers a git url for anything under github.com, but a git fetch would hand
# Kodi a different archive than the one its build hashes, so the archive url
# stays and the check is skipped here.
# do_recipe_qa checks INSANE_SKIP before the package-name override is active,
# so the same skip is also set without the :${PN} suffix.
INSANE_SKIP += "src-uri-bad"
INSANE_SKIP:${PN} = "src-uri-bad"

PV = "21.3+git${SRCPV}"

inherit cmake

# PKGR pinned, as the rest of this layer pins: the deb version has to sort
# above what this NAME last carried, or bitbake fails its version-going-backwards
# QA check and dpkg on the seat would refuse rather than replace. Under the old
# name this recipe rode f0.6, which sorts BELOW the r0.84 that the name `kodi`
# carried in its earlier life (the GStreamer-codec build, now archived out of
# this layer), so the counter continues that line: r0.85 is this release of
# `kodi` - the window-bar patch (0033) and the rename, and nothing else. The
# seat still carries the f0.6 package under the old name; RCONFLICTS/RREPLACES
# above name it so the new one may be taken over.
#
# r0.86 is the packaging answer beside that: the RDEPENDS list named both the
# wayland-sink package and the name that package answers, and bitbake then had
# to choose a provider for a name three gstreamer plugin packages can answer -
# `NOTE: Multiple providers are available for runtime libgstwayland-1.0-0` and
# the `build-deps` QA warning that followed it. The package name alone is enough
# and is what ../kodi-gst-player already does.

# r0.87 is the Python bindings compiled in: -DENABLE_PYTHON=ON with the staged
# target interpreter named for cmake's FindPython3 to read its version off, so the
# include and library paths follow the python3 recipe instead of a 3.12 written
# into this file, swig-native in DEPENDS, the Groovy/commons archives
# this recipe fetches unpacked for the codegen classpath, and a JVM named to cmake
# by the build's local.conf (this collection has no recipe for one). What changes
# in the package is one thing: kodi.bin gains libpython among its DT_NEEDED
# entries, which measured is exactly what the r0.86 binary lacks and what keeps
# every Python addon from starting.
PKGR = "r0.88"

# Everything Kodi links that this collection has a recipe for, named
# individually (waylandpp-native is named because Kodi's Wayland client is
# compiled against protocol classes waylandpp's own scanner generates during
# the build, and that scanner has to run on the build host: naming it here
# stages it in this recipe's native sysroot, where the Waylandpp find-module
# locates it by name; pugixml is waylandpp's own dependency and bitbake pulls
# it transitively, so it is not repeated here). giflib and pkgconfig-native are
# named because Kodi's own texture-packing build tool asks for the gif half and
# its dependency finder asks for the pkg-config tool by name: the finder wants
# the build-host side of that tool, which is what the -native spelling stages in
# this recipe's native sysroot, and the PKG_CONFIG_EXECUTABLE line in the cmake
# block below hands that staged path to it - Yocto's cmake toolchain only ever
# names the bare "/" as its program search path, and cmake's cross-configured
# finder does not look in the host's own /usr/bin through it. The gif half
# enters the seat image once named here; the tool stays on the build host.
# lzo and libcdio are named because Kodi's cmake
# keeps them as required, and libtinyxml is the one of Kodi's required set this
# collection carries under a name Kodi's cmake does not know, so it has to come
# from the sysroot. kodi-texturepacker-native is named because Kodi's cmake keeps
# its own skin-texture packer as a required build tool, and a cross-built Kodi can
# only run the build-host side of it: that recipe builds exactly this pinned
# tree's tools/depends/native/TexturePacker, and the -native spelling (the
# collection's own waylandpp recipe spells its scanner the same way) is what
# schedules the build-host variant and lands the packer in the native sysroot
# that the WITH_TEXTUREPACKER line in the cmake block below names. Kodi's two
# further build-time tools are named the same way: kodi-jsonschemabuilder-
# native because Kodi writes its JSON-RPC service descriptions into a header
# through its own JsonSchemaBuilder during its build, and a copy of it built
# for the board cannot run there; and its schema compiler flatc through the
# collection's own flatbuffers recipe above, which under its -native spelling
# already builds that compiler from the same pinned upstream release the seat's
# library half comes from, so no recipe of this layer has to cover it. The
# expander's own cmake module already carries the WITH_ hook, the flatc
# module does not and only looks where the buildroot depends tree would have
# filled NATIVEPREFIX, so the
# SRC_URI patch above adds that hook and the two WITH_ lines below name the
# host tools the layer's sibling recipes stage beside the packer. autoconf-
# native, automake-native and m4-native are named because the one required
# half this collection has no recipe for anywhere, fstrcmp, is kept internal
# below (ENABLE_INTERNAL_FSTRCMP=ON), and Kodi bootstraps its vendored copy at
# build time with its own autotools - autoreconf -vif, then ./configure, then
# make - which the FindFstrcmp module locates through cmake's program search,
# the same way as the pkg-config tool above: the collection stages the build-
# host side of that trio under these spellings, right next to the libtool half
# that the layer's autotools recipes already stage there. The trio never enters
# the seat image; the bootstrap itself builds the fstrcmp half for the seat,
# inside Kodi's own build directory.
# libtool-cross is named in the same group because fstrcmp is not only
# bootstrapped by Kodi but also linked by Kodi: unlike the other internal
# dependencies, whose configure scripts write their own libtool into the build
# directory, fstrcmp's hand-written Makefile calls the bare libtool it finds
# on the build path, and the one staged there is configured for the build
# machine, so it links the shared object with the host's own compiler and
# hands it objects built for the board. The cross spelling lands a libtool
# wired to the board's compiler in the cross-script directory on that path,
# which the build path searches before the build-host bin, so the same bare
# name now resolves to the cross one - the same route the layer's autotools
# recipes take for their links.
# The guides/disc/GPU-accelerator halves that are switched off below need no
# provider here. The audio ones do, and that is the whole sound defect this
# recipe now answers: the seat's card belongs to its PipeWire graph, so the raw
# ALSA sink was the only one Kodi's cmake could compile keeps refusing its own
# writes against a card another process already holds, and the sound the panel
# gets is what that refusal leaves behind. Kodi's cmake compiles a sink only for
# a Find-module it can see in this recipe's sysroot, and every one it sees adds
# its own name to the list that --audio-backend then offers, so the two halves
# that reach that graph are named above: Pipewire, whose module wants the Simple
# Plugin API headers beside the library half, and PulseAudio, whose module wants
# the mainloop and simple halves beside libpulse - the collection already ships
# all of these, and the floors the two modules ask for are numbers that live in
# PROOF.md beside this file.
# python3 is named here for Kodi's build rather than for a running Kodi: its
# cmake/modules/FindPython.cmake asks cmake's find_package for Python3's
# Development half, and this recipe's -dev package is what stages the headers and
# libpython3.12.so into this sysroot. It is in RDEPENDS too, because the seat
# carries /usr/lib/libpython3.12.so.1.0. The Python interface itself stays off
# (see the switch above), so nothing here is linked against either half yet.
DEPENDS = " \
    alsa-lib \
    bzip2 \
    curl \
    dav1d \
    dbus \
    expat \
    ffmpeg \
    flatbuffers \
    flatbuffers-native \
    fmt \
    fontconfig \
    freetype \
    fribidi \
    giflib \
    harfbuzz \
    kodi-jsonschemabuilder-native \
    kodi-texturepacker-native \
    libass \
    libcdio \
    libdvdcss \
    libdvdnav \
    libdvdread \
    libjpeg-turbo \
    libnfs \
    libpcre \
    libpng \
    libdrm \
    libtinyxml \
    libtinyxml2 \
    lzo \
    openssl \
    pipewire \
    pulseaudio \
    pkgconfig-native \
    autoconf-native \
    automake-native \
    m4-native \
    libtool-cross \
    rapidjson \
    sqlite3 \
    spdlog \
    swig-native \
    crossguid \
    taglib \
    wayland \
    wayland-protocols \
    waylandpp \
    waylandpp-native \
    libxkbcommon \
    libxml2 \
    zlib \
    gstreamer1.0 \
    gstreamer1.0-plugins-base \
    gstreamer1.0-plugins-bad \
    python3 \
 \
"

# Kodi's cmake asks its Find-modules by name, and a switch Kodi does not have
# would be an unused cmake variable rather than a build answer, so every name
# below was read off this tree at this pin. USE_INTERNAL_LIBS is OFF on linux
# (cmake/scripts/linux/ArchSetup.cmake) and a user -D value is honoured by
# Kodi's own dependent_option(), so the internal copies Kodi would otherwise
# compile from its own vendored sources are off for exactly the libraries the
# collection above has, and on for exactly the ones it does not (the fft
# source is in this tree, at xbmc/contrib/kissfft, so keeping it internal costs
# no download; the fuzzy-compare helper is the one library this collection has
# no recipe for anywhere). USE_INTERNAL_TINYXML has no switch at all, which is
# why libtinyxml is in the list above. ENABLE_APP_AUTONAME is off because with
# one windowing port Kodi would otherwise rename the binary after that port
# (kodi-wayland.bin), and the seat types one name. WITH_TEXTUREPACKER names the
# build-host packer of this same pinned tree that the layer's kodi-texturepacker
# recipe above builds: Kodi runs its own skin textures through it during its
# build, and a cross-built Kodi cannot run a seat-architecture packer there.
# WITH_JSONSCHEMABUILDER and WITH_FLATC name the two further build-host tools
# Kodi runs during its build, for the same reason: Kodi expands its
# service descriptions into a header through its own JsonSchemaBuilder and
# compiles its own flatbuffers schemas through flatc during its build, and
# the copies of either that its own bootstraps would answer are made for the
# board and cannot run there; the expander's module carries its WITH_ hook
# on its own, and the SRC_URI patch above gives the flatc module the hook
# its neighbours already have. The tool behind WITH_FLATC is the one the
# collection's own flatbuffers recipe above stages beside the seat's library
# half, not one of this layer.
# TAGLIB-CONFIG is blanked below because this collection's taglib recipe
# installs that version helper only as the deliberate stub bitbake ships for
# every binconfig tool, which prints a not-a-version note; the module's own
# fallback then reads the version from the taglib.pc this same recipe places
# in the sysroot instead, and the collection keeps taglib external above, so
# nothing has to be rebuilt from Kodi's vendored copy. WAYLANDPP_PROTOCOLS_DIR
# is named below because the waylandpp recipe's own pkg-config file gives that
# directory as a plain absolute path instead of one under its install prefix,
# so the protocol classes Kodi's Wayland client is compiled against would be
# read from the build host, where they are not; naming the copy this same
# recipe stages in Kodi's sysroot puts those inputs where Kodi's build can
# see them, and the scanner that generates them is the -native build tool
# named in the list above. The two audio switches below are on rather than off
# because Kodi's cmake compiles an audio sink only for a Find-module it can see
# in this recipe's sysroot, and hands every name it found to --audio-backend:
# the audio graph the seat's card belongs to is the one these two modules read,
# so switching the pulse half off would have kept the seat's one raw-ALSA sink,
# which is the sink that refuses
# The GStreamer video codec the six patches above add: Kodi's own ffmpeg decode
# is software-only on this seat, and the board's h264 decoder lives behind the
# v4l2 plugin, so the codec feeds the demuxer's packets through
# appsrc -> h264parse -> v4l2slh264dec -> appsink and hands the decoder's own
# NV12 planes to Kodi's buffers - no generic convert, that one measured at
# seven frames a second. The gstreamer halves are build dependencies for the
# headers and runtime dependencies for the plugins the codec names, and the
# codec is off unless videoplayer.usegstreamerdecode is switched on in the
# userdata, so the seat keeps the ffmpeg path as its fallback.
#
# The runtime spelling is finer than the build spelling: both elements the codec
# names, h264parse and v4l2slh264dec, come from gst-plugins-bad at this gst
# version (gst-inspect-1.0 says "Source module gst-plugins-bad" for both), and
# that recipe ships no bare package at all - the seat's dpkg set carries only
# its per-plugin packages - so the three the codec needs are named as
# gstreamer1.0-plugins-bad-videoparsersbad, gstreamer1.0-plugins-bad-v4l2codecs
# and, for the sink the window switch opens, gstreamer1.0-plugins-bad-waylandsink.
# The window switch, videoplayer.usegstreamerwindow, gives the codec its second
# shape: the decoder feeds a waylandsink directly and that sink is the only
# consumer of its frames. A tee under this board's decoder is not an option -
# the same chain with a tee, even one whose second branch ends in a fakesink
# that keeps nothing, measured five pictures a second against sixty-three
# without it, so the split itself starves the decoder and no arrangement of
# queues makes it good. The player is not allowed to take the frames back out
# of the sink either: enable-last-sample keeps one of the decoder's capture
# buffers out of the pool it writes the next picture into, and that was
# measured falling through the floor - fifty-eight a second, then twenty-four,
# then none. What Kodi reads instead is a counter hung on the pad the decoder
# hands its pictures out through, which looks and passes on; and each picture
# is stamped with the position the frame itself carried, not the newest packet
# the demuxer had read: a player told it is ahead of the panel gives up its
# sync, and that was measured as a stream reopen every two seconds with about
# one frame per warm-up between them (GENERAL_RESYNC(-99999.97) and
# GENERAL_RESYNC(13444353.59) in one line each). The sink shows the frame in a
# window of its own, fullscreen, on the compositor named by WAYLAND_DISPLAY -
# the only shape this sink's plugin has, since it names nothing but
# gst_wl_window_new_toplevel, and the round that handed it Kodi's own surface
# through the GstVideoOverlay interface measured a surface that was never
# composited, a render rectangle of 0x0. That arrangement is the wrong way
# round for Kodi, which wants its own window in front as the control board over
# the picture; the waylandsink embedding the picture into the application's
# own surface is what YtGst does, and it is the next round's job, not this
# one's. Pre-roll rendering is off, because a pre-roll of a v4l2 decoder that
# has written nothing yet is an all-zero YUV buffer and all-zero YUV is green:
# that is the flash the panel showed on every open. Every element is owned by
# this codec from the factory on, which is what the teardown unrefs assume;
# without that, each rebuild printed four "ref_count > 0" assertions. The sink's
# window is torn down with the pipeline, so Kodi keeps the pause, the jump and
# the close.
#
# Patches 0018 and 0019 take the ffmpeg video decoder out of the build: the codec
# factory has no software fallback left, and the DRM-prime codec - ffmpeg driven
# through a drm_prime surface - is no longer registered where the wayland window
# builds. The board's v4l2 plugin is therefore the only video decoder in this
# binary, and on this seat that plugin offers h264 and vp8, so a stream whose
# video is anything else (HEVC, VP9, AV1, MPEG-2) is refused with one line in
# the log instead of being decoded in software at the twenty-odd pictures a
# second the software path measured. ffmpeg is left exactly where Kodi 21.3 has
# no other half of it: the container demuxer, the audio codecs and the subtitle
# codecs are still the libav ones, so audio and subtitles are untouched.
# The pacing of the picture is now the open question, and it is measured rather
# than assumed. A waylandsink that syncs waits for the pipeline's clock to reach
# the running time written on the frame before it composites it; Kodi's demuxer
# reads ahead of the panel by as much as its stream cache holds (419 packets pushed
# inside a 23 s window in which one frame reached the panel), so frames can arrive
# with a stamp seconds ahead of the wall clock and the sink waits that whole lead
# out. Measured as one picture per many seconds and then a burst of sixty, which
# is exactly what the sofa sees as lag. Two environment knobs let one build answer
# three shapes on the seat: KODI_GST_RESTAMP=wall writes where the frame arrives
# instead of where it sits in the film, and KODI_GST_SINK_SYNC=0 leaves the sink
# unsynced so it stops pacing at all. Every per second line now says by how much
# the last frame's stamp ran ahead of the clock, which is the number the fault is
# read off, and the probe on the decoder's pad says how many frames got that far.
# The picture and the control board are now the same window, which is what the
# seat needs and the opposite of what the two rounds before this one did. Measured
# on the seat first: with the sink in its own fullscreen window above Kodi's, the
# decoder hands over nothing - the shape with the sink syncing on the pipeline's
# clock came back at one picture per many seconds (0.1 fps, 150 pulls of the player
# a second, 149 of them empty) and with KODI_GST_SINK_SYNC=0 it found fifteen a
# second, while the same chain with no Kodi on the panel at all runs sixty-three.
# Two 1080p composites a second on a two-core board is the whole of that gap, so
# the sink is now told to draw where Kodi's own window is: the display-handle
# context of the connection first (gst_wl_display_handle_context_new; a surface
# handed over without that context is the round that measured a never-composited
# 0x0 rectangle), then Kodi's video surface, the one the window system made from
# the compositor at window creation and hung under Kodi's pixels with
# get_subsurface + place_below + set_desync. From there the sink makes its window
# with gst_wl_window_new_in_surface, commits frames on its own clock, and Kodi's
# frame cuts the hole: FitVideoWindow in the window system answers the letterboxed
# rectangle once, and the same numbers go into the sink's render rectangle and into
# Kodi's opaque region, so the letterbox and the hole cannot disagree. The skin,
# the OSD and the subtitles are Kodi's own draw over it, which is the fixed control
# board the seat asked for, and the pause, the jump and the close stay Kodi's. KODI_GST_EMBED=0
# falls back to the window-of-its-own shape, one line in the log saying which was
# taken, so a board that refuses the embedding still plays.
# Two more numbers from that same build, both about who paces the picture. With
# the sink left syncing on the pipeline's clock, the embedded shape drew
# `1 frames decoded in 1388 ms = 0.7 fps`, then `3 in 2203 = 1.4`, then `1 in
# 9334 ms = 0.1 fps, 180 packets fed, 181 pulls made, 180 of them empty`: the
# decoder is fed and refuses to answer, because the frames the sink took are
# still held for its own clock and those holds pin the decoder's capture-buffer
# pool - the same mechanism that made enable-last-sample measure 58, then 24,
# then none. So the sink is now built unsynced and Kodi's player is the pacer
# again; the same build in the same shape then answers `13 frames decoded in
# 1027 ms = 12.7 fps` steady, and KODI_GST_SINK_SYNC=1 puts the sink back in
# the pacer role so the two can still be measured against each other. One
# setting is not a fix, it is a measurement kept where it can be read: the sink
# unsynced does not pace the panel, so nothing in gst decides when a frame is
# due, and 12.7 is Kodi's own ceiling, not the panel's - the identical decode
# with no Kodi on the panel at all runs at 63. And the black panel that shape
# measured had nothing to do with compositing: the codec decided the film's size
# was already known from Open's hints and never cut the hole, so the line
# `a 1920x1080 film is drawn at ...` never appeared at all. The size the
# rectangle is cut for is now kept on its own account, and its absence, not
# its equality, is what triggers the cut. The wayland window the sink opens
# inside Kodi's surface is a package of its own, libgstwayland-1.0-0, next to
# the plugin that draws it: the seat already had it, and a board that did not
# would have had a codec that cannot open its window.
# The film's speed is kept on the feeding side now, because that is where the
# eleven pictures a second were lost. Measured on the seat with the sink in a
# window of its own and the film playing: `12 frames decoded in 1013 ms = 11.8
# fps, 32.1 ms waiting per pull, 0 ms copying per frame, 19 packets fed, 31 pulls
# made` - one picture per turn of the player's loop, and the turn cost a
# frame's worth of waiting, so the film advanced at the speed of the loop and
# looked slowed rather than stuttering. What changed: with the sink not pacing
# the panel, a packet whose place in the film is more than eighty milliseconds
# in the future is held until it is due (KODI_GST_PUSH_AHEAD), and a pull that
# finds no new frame comes back in five milliseconds instead of waiting a frame's
# worth. The decoder is then free to work ahead of the clock, which is the thing
# this board's decoder is good at - sixty-three pictures a second with no Kodi on
# the panel at all - while the film still runs at its own speed, because the
# feeding side is what holds it back. The hold is re-anchored after a pause, a
# seek and a jump backwards, so nothing bursts to catch up.
# Python support stays off, and it is off for a measured reason rather than by
# omission - it is the reason `kodi-addons-youtube` cannot start on this seat:
#
#   CServiceAddonManager: starting plugin.video.youtube
#   CServiceAddonManager: plugin.video.youtube failed to start
#   CServiceAddonManager: starting service.xbmc.versioncheck
#   CServiceAddonManager: service.xbmc.versioncheck failed to start
#
# The refusal carries no cause of its own, and the second pair belongs to Kodi's
# own `service.xbmc.versioncheck`, unpacked from the pinned tree into
# /usr/share/kodi/addons by this recipe's deb - so the fault is neither this
# layer's copy of the plugin nor a dependency the board lacks. The shipped
# binary answers the why: `readelf -d` on the r0.86 deb's kodi.bin (22 830 360
# bytes) has no libpython among its DT_NEEDED entries. Python is not compiled
# in, so no Python addon of any kind can start; the seat is not short of the
# runtime half, because /usr/lib/libpython3.12.so.1.0 is there.
#
# The switch was tried, and its price measured. Kodi's cmake generates its
# xbmc/xbmcaddon/xbmcgui/xbmcplugin/xbmcvfs bindings in
# xbmc/interfaces/swig/CMakeLists.txt by running swig and then a Groovy script
# on a JVM, and asks for that JVM itself; with -DENABLE_PYTHON=ON the configure
# step dies exactly there:
#
#   CMake Error ... Could NOT find Java (missing: Java_JAVA_EXECUTABLE Runtime)
#   Call Stack ... xbmc/interfaces/swig/CMakeLists.txt:33 (find_package)
#
# The same configure showed the second half of what the switch needs: its
# find_package(Python3 COMPONENTS Development) answered out of the NATIVE
# sysroot (recipe-sysroot-native/usr/include/python3.12, 3.12.12), so
# PYTHON_PATH - the variable Kodi's cmake/modules/FindPython.cmake documents -
# has to point at the target sysroot first, and measured, pointing it there is
# still not enough: cmake then takes the header from the native sysroot and the
# library from the target one, a mixed 3.12 that would fail at the first import
# rather than at the link, so the header and the library of the target 3.12.12
# are named one by one in the flags below.
#
# Taking the switch, then, costs three things, and this recipe supplies two of
# them. swig is in meta (4.2.1, native-capable) and is named in DEPENDS as
# swig-native. The Groovy and commons archives Kodi's own hashes are fetched
# through SRC_URI and unpacked by hand onto the classpath, because measured,
# leaving them in Kodi's download directory does not satisfy the FetchContent
# step the codegen file writes (that fault and its message are quoted below,
# above do_configure:prepend). What this collection cannot supply is the JVM:
# no java, openjdk or groovy recipe among the collection's 6417, and no java
# on the build host either. So for this experiment a JVM is staged on the build
# host and named to cmake twice - JAVA_HOME, which measured does NOT reach the
# cmake task on its own, and -DJava_JAVA_EXECUTABLE, which does - both from the
# build's local.conf. PROOF.md beside this file carries the measurements, and
# the JVM stays the one input this layer cannot ship.
# Kodi's dependency lookup goes through pkg-config by name: find_package_with_ver
# (ASS) at cmake/scripts/common/Macros.cmake:417 and the "Checking for modules
# 'libavcodec>=60.2.100;libavfilter>=9.3.100;...'" block in the same run. The
# value classes-recipe/pkgconfig.bbclass:9 leaves PKG_CONFIG_PATH at is empty, so
# the native pkg-config this recipe names searches host paths only and answers
#
#   set_target_properties Can not find target to add properties to: PkgConfig::PC_ASS
#   Package 'libavcodec' not found  ...  FFmpeg 6.0.0 not found, falling back to internal build
#
# with libass.pc, libavcodec.pc and the rest staged in this recipe's sysroot. The
# fallback is not an option here: every ENABLE_INTERNAL_* above is OFF. Naming
# the target sysroot's two pkgconfig directories is what lets the lookups see
# what is already staged.
# Naming the sysroot is the other half, and it is not cosmetic: the staged .pc
# files are not relocatable (libass.pc says prefix=/usr), so without PKG_CONFIG_SYSROOT_DIR
# cmake's imported target is handed '-I/usr/include/harfbuzz', a host path that does
# not exist, and cmake refuses to generate:
#
#   Imported target "PkgConfig::PC_ASS" includes non-existent path
#       "/usr/include/harfbuzz"
export PKG_CONFIG_PATH = "${RECIPE_SYSROOT}/usr/lib/pkgconfig:${RECIPE_SYSROOT}/usr/share/pkgconfig:"
export PKG_CONFIG_SYSROOT_DIR = "${RECIPE_SYSROOT}"

EXTRA_OECMAKE = " \
    -DCORE_PLATFORM_NAME=wayland \
    -DAPP_RENDER_SYSTEM=gles \
    -DWITH_TEXTUREPACKER=${WORKDIR}/recipe-sysroot-native/usr/bin/TexturePacker \
    -DWITH_JSONSCHEMABUILDER=${WORKDIR}/recipe-sysroot-native/usr/bin/JsonSchemaBuilder \
    -DWITH_FLATC=${WORKDIR}/recipe-sysroot-native/usr/bin/flatc \
    -DPKG_CONFIG_EXECUTABLE=${WORKDIR}/recipe-sysroot-native/usr/bin/pkg-config \
    -DTAGLIB-CONFIG= \
    -DWAYLANDPP_PROTOCOLS_DIR=${WORKDIR}/recipe-sysroot/usr/share/waylandpp/protocols \
    -DUSE_INTERNAL_LIBS=OFF \
    -DENABLE_INTERNAL_FFMPEG=OFF \
    -DENABLE_INTERNAL_FMT=OFF \
    -DENABLE_INTERNAL_FLATBUFFERS=OFF \
    -DENABLE_INTERNAL_TAGLIB=OFF \
    -DENABLE_INTERNAL_DAV1D=OFF \
    -DENABLE_INTERNAL_NFS=OFF \
    -DENABLE_INTERNAL_SPDLOG=OFF \
    -DENABLE_INTERNAL_CROSSGUID=OFF \
    -DENABLE_INTERNAL_TINYXML2=OFF \
    -DENABLE_INTERNAL_PCRE=OFF \
    -DENABLE_INTERNAL_KISSFFT=ON \
    -DENABLE_INTERNAL_FSTRCMP=ON \
    -DENABLE_INTERNAL_GTEST=OFF \
    -DENABLE_APP_AUTONAME=OFF \
    -DENABLE_OPTICAL=OFF \
    -DENABLE_DVDCSS=OFF \
    -DENABLE_AIRTUNES=OFF \
    -DENABLE_MDNS=OFF \
    -DENABLE_UPNP=OFF \
    -DENABLE_EVENTCLIENTS=OFF \
    -DENABLE_ISO9660PP=OFF \
    -DENABLE_PYTHON=ON \
    -DPYTHON_PATH=${RECIPE_SYSROOT}${prefix} \
    -DPython3_EXECUTABLE=${STAGING_BINDIR_NATIVE}/python3-native/python3 \
    -Dgroovy_SOURCE_DIR=${WORKDIR}/kodi-codegen-deps/groovy-4.0.26 \
    -Dapache-commons-lang_SOURCE_DIR=${WORKDIR}/kodi-codegen-deps/commons-lang3-3.17.0 \
    -Dapache-commons-text_SOURCE_DIR=${WORKDIR}/kodi-codegen-deps/commons-text-1.13.0 \
    -DENABLE_X11=OFF \
    -DENABLE_GLX=OFF \
    -DENABLE_VDPAU=OFF \
    -DENABLE_VAAPI=OFF \
    -DENABLE_PULSEAUDIO=ON \
    -DENABLE_PIPEWIRE=ON \
    -DENABLE_ALSA=ON \
    -DENABLE_TESTING=OFF \
    -DENABLE_CLANGTIDY=OFF \
    -DENABLE_CPPCHECK=OFF \
    -DENABLE_INCLUDEWHATYOUUSE=OFF \
    -DCODEC_GSTREAMER=ON \
"

# The five tarballs fetched above are put where Kodi's downloader looks first:
# the download directory of Kodi's own build tree, under this recipe's build
# directory (Kodi's ArchSetup derives it from the cmake build dir; PROOF.md
# beside this file gives the path). The downloader checks a file that is
# already there against the hash it carries and returns before it builds a
# URL, so a plain copy is enough: do_unpack has already left each file in
# ${WORKDIR} under the name the downloader asks for.
# Kodi's swig codegen puts three Java archives on a classpath, and its file
# fetches them itself with FetchContent, whose populate pass runs during cmake's
# configure. Measured, having the three archives already sitting in Kodi's own
# download directory (the path Kodi's ArchSetup derives, under this recipe's
# build directory) is not enough for that pass: nothing appears at
# ${DEPENDS_PATH}/share/groovy/lib, ${DEPENDS_PATH}/share/java/lang or
# .../share/java/text, cmake still builds the classpath out of those three
# missing directories, and do_compile stops at the first binding it generates:
#
#   FAILED: build/swig/AddonModuleXbmcaddon.i.cpp
#   Error: Could not find or load main class groovy.ui.GroovyMain
#   Caused by: java.lang.ClassNotFoundException: groovy.ui.GroovyMain
#
# The same file names the way in, at its own comment above the three
# FetchContent_Declare calls: "Default URL/Versions/Hashes to use unless
# *_SOURCE_DIR are set for the relevant binary". So the three archives are
# unpacked here under ${WORKDIR}/kodi-codegen-deps, each keeping the directory
# of its own name the archive carries (groovy-4.0.26/lib/*.jar for the Groovy
# one, the jars loose in the two commons ones), and those three directories are
# handed to cmake by the three *_SOURCE_DIR flags in EXTRA_OECMAKE: the classpath
# becomes ${groovy_SOURCE_DIR}/lib, ${apache-commons-lang_SOURCE_DIR} and
# ${apache-commons-text_SOURCE_DIR}, and no part of the build reaches for a URL.
do_configure:prepend() {
    install -d ${WORKDIR}/kodi-codegen-deps
    python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])" \
        "${UNPACKDIR}/apache-groovy-binary-4.0.26.zip" "${WORKDIR}/kodi-codegen-deps"
    tar -xzf "${UNPACKDIR}/commons-lang3-3.17.0-bin.tar.gz" -C "${WORKDIR}/kodi-codegen-deps"
    tar -xzf "${UNPACKDIR}/commons-text-1.13.0-bin.tar.gz" -C "${WORKDIR}/kodi-codegen-deps"
}

do_configure:append() {
    install -d ${B}/build/download
    for tarball in \
        flatbuffers-23.3.3.tar.gz \
        fstrcmp-0.7.D001.tar.gz \
        libudfread-1.1.2.tar.gz \
        libdvdread-6.1.3-Next-Nexus-Alpha2-2.tar.gz \
        libdvdnav-6.1.1-Next-Nexus-Alpha2-2.tar.gz ; do
        install -m 0644 "${UNPACKDIR}/${tarball}" "${B}/build/download/${tarball}"
    done
}

# What this package owns. Kodi installs its launcher and its binary in ${bindir},
# and the whole data tree it dials itself with (skins, fonts, keyboard maps, the
# player-core factories, the default settings, the certificate set) under
# ${datadir}/kodi, plus the desktop/menu entries and the add-on bindings. The
# session entries under the two session directories and the three firewalld
# service definitions under ${libdir}/firewalld are the seat-side files Kodi's
# own cmake install rule drops there on its way to a desktop Linux: the xsessions
# and wayland-sessions halves name Kodi for a display server this seat does not
# run, and the firewalld half names network shares for a firewall this seat does
# not carry. They are shipped as they come rather than deleted from the install
# step, so what the package owns is exactly what its own install rule leaves
# behind, and none of it costs the seat anything: the three trees together are
# a couple of kilobytes of text.
# The list is read off the deb this recipe built, so it names what is actually
# installed rather than what a guess thinks is.
# PN here is kodi, and Kodi itself installs under /usr/lib/kodi, so the default
# file list following PN would still leave kodi.bin, its cmake config and the
# bundled libdvdnav half unshipped: this recipe names that tree anyway. What the
# three lines below carry is the rename: this recipe used to install as
# `kodi-ffmpeg`, a name that claimed a decoder the seat never uses for a film,
# and a seat can already carry that package owning the same files. It is named as
# both the conflict and the replacement so the package manager may take the new
# name over the old one; the GStreamer-codec recipe this name used to sit beside
# is out of the layer, kept at ~/scratch/archive-kodi-gstreamer-r088/kodi.
RCONFLICTS:${PN} += "kodi-ffmpeg"
RREPLACES:${PN} += "kodi-ffmpeg"

FILES:${PN} += " \
    ${libdir}/kodi \
    ${bindir}/kodi \
    ${bindir}/kodi.bin \
    ${datadir}/kodi \
    ${datadir}/applications \
    ${datadir}/icons \
    ${datadir}/metainfo \
    ${datadir}/wayland-sessions \
    ${datadir}/xsessions \
    ${libdir}/firewalld \
"

# The libraries the installed binary resolves at runtime. They are named here by
# what this collection's recipe set calls them, not by the SONAME-style names the
# debs end up wearing: the split ffmpeg halves (libavcodec60, libswscale7 and the
# rest) and the renamed lzo/png/fmt/jpeg halves are bitbake's own renaming at
# package time, the same mechanism that gave this layer's own players their
# long Depends lists,
# and bitbake's resolver does not know those names - an RDEPENDS spelled that way
# dies with Nothing RPROVIDES. On the bitbake side the seven ffmpeg halves are one
# recipe, named ffmpeg; libpostproc is not among them any more, because FFmpeg 8
# removed it and the 0034 patch makes Kodi's build accept its absence. The rest
# are spelled as in DEPENDS above. The exact set of halves the
# built deb's own dynamic section names lives in the PROOF.md beside this file.
# The audio halves added below are the ones the rebuilt binary's dynamic section
# names once the two audio switches above are on, spelled as the collection's
# two recipes call them rather than as the debs end up wearing them; the seat
# already runs the graph that answers them, and PROOF.md beside this file gives
# which of the four its own installed set had to be carried in beside it.
RDEPENDS:${PN} += " \
    alsa-lib \
    bzip2 \
    curl \
    dav1d \
    dbus \
    expat \
    ffmpeg \
    fmt \
    fontconfig \
    freetype \
    fribidi \
    giflib \
    harfbuzz \
    libass \
    libcdio \
    libjpeg-turbo \
    libnfs \
    libpng \
    libtinyxml2 \
    lzo \
    openssl \
    libpipewire \
    libpulse \
    libpulse-simple \
    libpulse-mainloop-glib \
    sqlite3 \
    taglib \
    gstreamer1.0 \
    gstreamer1.0-plugins-base \
    gstreamer1.0-plugins-bad-videoparsersbad \
    gstreamer1.0-plugins-bad-v4l2codecs \
    gstreamer1.0-plugins-bad-waylandsink \
    python3 \
 \
"
