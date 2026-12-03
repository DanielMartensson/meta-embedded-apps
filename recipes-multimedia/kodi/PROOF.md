# Kodi — the record behind the recipe

Detail file for `recipes-multimedia/kodi/kodi_git.bb`. The recipe's own comments
keep what is switched and why; this file keeps the pins, the sizes, the
checksums, the measured rounds and the failure modes, plus everything a human
on the seat needs beyond [README.md](README.md).

## The pin, and why it is not the newest tag

| | |
| --- | --- |
| upstream | [xbmc/xbmc](https://github.com/xbmc/xbmc) |
| branch | `Omega` |
| `SRCREV` | `a3a448d26b8d560a65655dab2cd122994dc4e146` |
| what that commit is | the commit the upstream's own release tag `21.3-Omega` resolves to |
| `LICENSE` | `GPL-2.0-or-later`, the SPDX line the pinned tree's own `LICENSE.md` carries |
| `LIC_FILES_CHKSUM` | `file://LICENSE.md;md5=7b423f1c9388eae123332e372451a4f7` |
| `PV` / `PKGR` | `21.3+git${SRCPV}` / `r0.04` — the `r0.0x` counts this layer's rounds on the pin, one deb at a time: `r0.01` the ffmpeg build, `r0.02` the ffmpeg-only fallback after the port ran out of memory, `r0.03` the GStreamer codec, `r0.04` the video window |

The pin is a **release line, not the newest tag**. Kodi's cmake requires an
ffmpeg by library-version floors, and Kodi links the ffmpeg halves this seat
already carries rather than building a decoder of its own onto a root
filesystem that has about a fifth of its space free. The newest tag on the
branch — `22.0rc2-Piers` — asks for floors above what this collection's ffmpeg
(`6.1.3`, split halves at `libavcodec60`, `libavformat60`, `libavutil58`,
`libavfilter9`, `libswscale7`, `libswresample4`, `libavdevice60`) can answer,
and Kodi's cmake fails at the requirement rather than at a compile error. `21.3-Omega`
is the newest release line whose floors the seat already satisfies, so the pin
is that tag's commit, and `branch=Omega` plus `SRCREV` is what keeps a later
rebuild from drifting onto a newer commit of that branch. A branch and a
`SRCREV` name one thing; a tag plus a `SRCREV` names two and bitbake refuses
the pair, which is why the url carries the branch.

The reference layer the user handed over — `koenkooi/meta-kodi`, whose `master`
branch was the promising one — is not used here: its pins are its own, its
recipes assume its own distribution layout and its own `kodi-addon.bbclass`, and
what was worth taking from it is recorded as notes rather than copied
(fstrcmp as a package of its own, and the PVR add-on as the next item).

## The five build-dependency tarballs

Kodi keeps five libraries internal and fetches them itself, with cmake's
downloader, inside its build tree; bitbake never runs a build task with the
network on, so this recipe fetches the same five from the same upstream
locations and pins them with the SHA512 hashes Kodi's own build declares:

| Tarball | Upstream | Unpacked? |
| --- | --- | --- |
| `flatbuffers-23.3.3.tar.gz` | `mirrors.kodi.tv/build-deps/sources` | no — placed, not extracted |
| `fstrcmp-0.7.D001.tar.gz` | same | no |
| `libudfread-1.1.2.tar.gz` | same | no |
| `libdvdread-6.1.3-Next-Nexus-Alpha2-2.tar.gz` | `github.com/xbmc/libdvdread/archive/…` | no |
| `libdvdnav-6.1.1-Next-Nexus-Alpha2-2.tar.gz` | `github.com/xbmc/libdvdnav/archive/…` | no |

`do_configure:append` installs all five into `${B}/build/download/`, which is
where Kodi's own downloader looks first: the download directory of Kodi's build
tree, derived by `cmake/scripts/*/ArchSetup.cmake` from the cmake build
directory. The downloader checks a file that is already there against the hash
it carries and returns before it builds a URL, so a plain copy is enough and
no build task ever needs a socket. The two DVD archives need a
`downloadfilename` because their upstream location names the archive after the
version alone while Kodi's build asks for it by the library name too, and the
mirror the other three come from does not carry them. Because those two come
from GitHub's tag-named release archives rather than from a git url, bitbake's
source QA prefers the git form — and a git fetch would hand Kodi a *different*
archive from the one its build hashes — so `INSANE_SKIP:${PN} = "src-uri-bad"`
stays and is the accepted WARNING below.

## The four build patches, and what each one's mechanism was

All four are places where Kodi 21.3 assumes the machine running its build is
the machine the build is for. All four applied to the pinned tree, and all four
are in `files/` beside this file. The eleven patches the video rounds added
(`0005` to `0015`) sit beside them and are explained in their own chapter
further down.

| Patch | What it changes | Where the mechanism is proved |
| --- | --- | --- |
| `0001-point-the-internal-autotools-at-the-target-triple` | hands the configure line of the two internal dependencies whose vendored copy carries its own `configure.in` — `libudfread` and `fstrcmp` — no `--host`, so autoconf takes the *build* machine for the target, and adds the triple the DVD modules in the same directory already pass | the cross build fails when configure tries to *run* the test programs it compiled for the board; with the triple it does not |
| `0002-let-the-hand-built-player-addon-links-see-the-board-s-c-library` | the player add-ons under `system/players/VideoPlayer` are not linked by cmake's own rule but hand-built by a macro out of `cmake/scripts/linux/Macros.cmake` that takes its flags from the bare shared-linker variable alone; Yocto's cmake toolchain carries the sysroot and the machine options in the per-language link flags instead, so the hand-built link searches the build machine for the crt objects and the C library | the link answers that it cannot find them; with the flags the addon objects are built for the board and link against the board's C library |
| `0003-let-the-flatbuffers-finder-take-a-named-host-flatc` | Kodi's flatbuffers module bootstraps its own schema compiler into its build directory with the toolchain of whatever runs the build, and only looks for an already-built host one in the `NATIVEPREFIX/bin` directory buildroot's depends tree fills and Yocto never does; the patch hands the module the `WITH_` hook its two neighbouring modules in the same directory already carry, so the host tool can be named outright | `flatc version 24.3.25`, the pinned release's own version, answers from `recipe-sysroot-native/usr/bin/flatc` in this recipe's native sysroot |
| `0004-let-the-internal-fstrcmp-link-the-archive-kodi-names` | `set(BUILD_COMMAND make lib/libfstrcmp.la LIBS=-static)` in `cmake/modules/FindFstrcmp.cmake`: Kodi's own build of fstrcmp links through the bare libtool the Makefile finds on the build path, and the one a cross build has staged there was generated with shared-only defaults, while fstrcmp's configure has no static/shared switch at all to answer — it only checks that the tool exists — so the build leaves the shared object and never the old-style archive this tree's `FSTRCMP-VERSION` names beside the module as the byproduct Kodi's link then wants | the compile log of the green round, quoted below |

The fstrcmp one, read off the green round's own compile log
(`temp/log.do_compile.927562` in the `kodi` work dir under
`tmp-glibc/work/cortexa35-ostl-linux/kodi/21.3+git`): the patched line is in
the tree, the log then answers

```
make lib/libfstrcmp.la LIBS=-static
libtool: link: aarch64-ostl-linux-gcc-ar cr lib/.libs/libfstrcmp.a
install: … -> build/build/lib/libfstrcmp.a
```

and the compile carries **0** occurrences of
`undefined reference to 'fstrcmp'`. `-static` is a link-mode option, so it
cannot be prefixed onto the tool itself and the libtool dispatcher rejects an
option it has not seen a mode for; `fstrcmp`'s Makefile has an *empty* `LIBS`
that lands after the compiler on the libtool line, where link mode does read
it — which is why the switch goes there. The archive never lands in `${D}`, so
there is nothing unshipped about it and no `do_install:append` was added for
it. The reference layer's alternative — `fstrcmp_0.7` as its own package — was
left as a note rather than taken, since keeping the helper internal is what the
pinned tree's own `ENABLE_INTERNAL_FSTRCMP` default asks for.

## The three build-host tools Kodi runs during its build

| Tool | Where it comes from | Proof it is where Kodi's cmake is pointed |
| --- | --- | --- |
| `TexturePacker` | the layer's own `recipes-multimedia/kodi-texturepacker/kodi-texturepacker_git.bb`, the same pinned tree | staged at `recipe-sysroot-native/usr/bin/TexturePacker`, named by `-DWITH_TEXTUREPACKER` |
| `JsonSchemaBuilder` | the layer's own `recipes-multimedia/kodi-jsonschemabuilder/kodi-jsonschemabuilder_git.bb`, the same pinned tree | staged at `recipe-sysroot-native/usr/bin/JsonSchemaBuilder`, named by `-DWITH_JSONSCHEMABUILDER` |
| `flatc` | the collection's own `flatbuffers` recipe under its `-native` spelling — **not** a recipe of this layer | `recipe-sysroot-native/usr/bin/flatc` answers `flatc version 24.3.25`; `meta-oe`'s `flatbuffers.bb`/`flatbuffers.inc` is pinned at the identical `24.3.25` / `595bf0007ab1929570c7671f091313c8fc20644e` as the library half Kodi links, and already builds `flatc` under its `-native` spelling |

The layer's own `kodi-flatc_git.bb` was therefore dropped rather than kept:
nothing in the layer references `kodi-flatc` any more, and its pin
(`git://github.com/google/flatbuffers.git`, `595bf0007ab1929570c7671f091313c8fc20644e`,
`PV = "24.3.25"`) is byte-identical to the collection's library pin, so the
`-native` spelling of that recipe is the same tool from the same release.
`DEPENDS` now names `flatbuffers` (the seat's library half) and
`flatbuffers-native` (the build-host compiler), and `-DWITH_FLATC` names
`${WORKDIR}/recipe-sysroot-native/usr/bin/flatc` unchanged.

## The build rounds

Both rounds are the same tree with the same switches; what differs is the OS
layer's ffmpeg underneath them.

| round | what was in the tree | tasks | wall | log | WARNING / ERROR |
| --- | --- | --- | --- | --- | --- |
| 3 | ffmpeg at `r0.1` (`gpl` only) | `Attempted 3858 tasks of which 3836 didn't need to be rerun and all succeeded` | 989 s | `/home/ubuntu/scratch/k-full3.log` | 2 WARNINGs, both `do_recipe_qa … SRC_URI uses unstable GitHub/GitLab archives … [src-uri-bad]` on this recipe, the accepted pair |
| 4 | ffmpeg at `r0.2` (`gpl openssl`), as committed in `layers/meta-watermelon-wine` | `Attempted 3858 tasks of which 3839 didn't need to be rerun and all succeeded` | 853 s | `/home/ubuntu/scratch/k-full4.log` | none: `Parsing of 3266 .bb files complete (3265 cached, 1 parsed). 5297 targets, 622 skipped, 0 masked, 0 errors`, 0 ERROR and 0 WARNING, because the recipe was cached in this round and its `src-uri-bad` note did not have to be re-emitted |

The ffmpeg round on its own, `bitbake ffmpeg` against the same bbappend,
`/home/ubuntu/scratch/k-ffmpeg.log`: `Attempted 1798 tasks of which 1780
didn't need to be rerun and all succeeded`, 287 s of wall time, no WARNING,
no ERROR.

## The ffmpeg halves this board carries at `r0.2`

The bbappend lives at `layers/meta-watermelon-wine/recipes-multimedia/ffmpeg/ffmpeg_%.bbappend`
and appends `PACKAGECONFIG` twice, not once: `gpl` for the postprocessing
library Kodi's cmake names among its ffmpeg requirements — ffmpeg's own
configure keeps `postproc` behind the GPL switch, which is why the seat had
every other ffmpeg half and no `libpostproc` at all — and `openssl` for the
https transport an IPTV list needs. `PACKAGECONFIG[openssl]` in the collection's
own `ffmpeg_6.1.3.bb` is `--enable-openssl,--disable-openssl,openssl`, so the
bbappend only points ffmpeg at the openssl halves the board already carries.
`PKGR = "r0.2"` so the rebuilt halves sort above the `r0.0` ones dpkg would
otherwise refuse.

| deb (all `_arm64`, `6.1.3-r0.2`) | bytes | md5 |
| --- | --- | --- |
| `ffmpeg` | 179,876 | `d3c92ee6ee39ee32c80faafcd0bc196a` |
| `libavcodec60` | 4,567,944 | `d9bf3c27aa5b81ec7ba186d5d26b494d` |
| `libavdevice60` | 23,288 | `7cb2b9586e57b6cc2434d363326dd742` |
| `libavfilter9` | 1,251,824 | `f3700423f058c9d8a70d2d7e8116979d` |
| `libavformat60` | 930,744 | `988e76c18d948112a9e8b066ba1a407a` |
| `libavutil58` | 245,800 | `faa4bb71f71f7fe94d7c0efef668e2e9` |
| `libpostproc57` | 21,136 | `25442998df5c5b25a7d7ac45293059c1` |
| `libswresample4` | 34,188 | `9489742fd2c074466abeca946aaaf2a2` |
| `libswscale7` | 120,380 | `745c2db33654dd69f1feb0bbaa4484e9` |

The TLS half is proved out of the rebuilt package rather than out of the
switch: `readelf -d` on the deb's `usr/lib/libavformat.so.60` now NEEDS
`libssl.so.3` and `libcrypto.so.3`, and that deb's own control `Depends` gained
`libssl3 (>= 3.2.6)` and `libcrypto3 (>= 3.2.6)`. The seat already carries
`libssl3` and `libcrypto3` at `3.2.6-r0.0` (`/usr/lib/libssl.so.3` 939,456 B,
`/usr/lib/libcrypto.so.3` 5,058,128 B), so the switch costs the seat nothing
new. `libavcodec60`'s and `ffmpeg`'s own `Depends` name no ssl entry — the
transport is `libavformat`'s, which is exactly where Kodi's hls demuxer lives.

The seat's own `ffmpeg -version` line then answers exactly one
`--enable-openssl` and one `--enable-gpl`, and `ffprobe` on
`https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8` answers
`Input #0, hls, from 'https…'` with a 1280×720 h264 stream — where the
`r0.1` build answered `https protocol not found, recompile FFmpeg with
openssl, gnutls or securetransport enabled`.

## The kodi deb family

The base deb differs between the two rounds by exactly the runtime
`Depends` it has to name, since the ffmpeg halves under it moved.

| deb (all `_arm64`, `21.3+git0+a3a448d26b-r0.01`) | round 3 | round 4 |
| --- | --- | --- |
| `kodi` | 22,810,580 B, md5 `2cb0fda4775e834208fc7ee432481974` | **22,810,484 B, md5 `a52736d7c8b91ba8b02605556b264a3d`** |
| `kodi-dbg` | — | 130,912,424 B, md5 `792465cc3656a4521106fc044a237505` |
| `kodi-dev` | — | 214,424 B, md5 `37bf6c1262e2d7b46bc16a1a7c9635cf` |
| `kodi-doc` | — | 6,780 B, md5 `578bace9aa24c4d16790bb66d97e57c1` |
| `kodi-src` | — | 3,031,120 B, md5 `dcccecd7324544688cea34fa4b7ce7c1` |

The package's own shape, read off the round-4 base deb:

| count | value |
| --- | --- |
| entries | 3,263 |
| regular bytes inside | 58,986,173 |
| `/usr/lib/kodi/kodi.bin` | 22,632,520 B |
| control `Depends` names | 49 |

The 49 `Depends` names, as the deb wears them: `bzip2`, `curl`, `dav1d`,
`dbus`, `expat`, `ffmpeg`, `fontconfig`, `libasound2`, `libass9`,
`libavcodec60`, `libavfilter9`, `libavformat60`, `libavutil58`, `libc6`,
`libcap`, `libcdio`, `libcrypto3`, `libcurl4`, `libdbus-1-3`, `libdrm2`,
`libegl-gcnano`, `libfmt10`, `libfreetype6`, `libfribidi0`, `libgcc1`,
`libgif7`, `libgles2-gcnano`, `libharfbuzz0`, `libjpeg62`, `liblzo2-2`,
`libnfs11.2.0`, `libpcre1`, `libpng16-16`, `libpostproc57`, `libspdlog1.13`,
`libsqlite3-0`, `libstdc++6`, `libswresample4`, `libswscale7`, `libtag2`,
`libtinyxml2-10`, `libtinyxml2.6.2`, `libudev1`, `libuuid1`, `libxkbcommon0`,
`libz1`, `openssl`, `sqlite3`, `waylandpp`. That is bitbake's own renaming at
package time — the split ffmpeg halves, the renamed `lzo`/`png`/`fmt`/`jpeg`
halves, the `openssl`/`sqlite3`/`waylandpp` recipe names kept beside the
soname names — the same mechanism that gave the seat's vlc deb its 38 `Depends`.
This layer's `RDEPENDS` therefore stays spelled with **bitbake's names**, never
with these: an `RDEPENDS` spelled `libavcodec60` dies with `Nothing RPROVIDES`.

## On the seat

The debs are relayed build host → local machine → seat: this board's build host
cannot ssh to the seat. Seat dpkg is `1.22.0-dirty`.

The install closed like this, and the reason is the two soname findings named
in the README above:

```
Unpacking libcdio19 (2.1.0-r0.0) ...
Setting up libcdio19 (2.1.0-r0.0) ...
Setting up kodi (21.3+git0+a3a448d26b-r0.01) ...
rc=0
```

`kodi`'s own `Depends` names the bare, version-less `libcdio`; the seat carries
that half as `libcdio19` (`libcdio19_2.1.0-r0.0_arm64.deb`, 51,436 B), and once
it is installed dpkg's soname-prefix rule matches the version-less name to the
soname-named package and `dpkg --configure kodi` finishes at rc 0. `waylandpp`
needs the same treatment: the seat's `waylandpp` half's own `Depends` names
`libpugixml1`, which was not installed. `dpkg -C` on the seat also reports a
pre-existing half-configured `ydotool` — that is not this round's.

After the install, `dpkg -s kodi` answers `Status: install ok installed` at
`21.3+git0+a3a448d26b-r0.01`, `PackageArch: cortexa35`, and `dpkg -L kodi`
answers 3,263 entries.

The seat can then resolve the binary's whole dynamic section. `readelf -d
/usr/lib/kodi/kodi.bin` names **39 `NEEDED` entries**, and all 39 resolve in the
seat's `/usr/lib` — the seat has no `readelf` and no `ldd`, so the list was read
off the identical deb on the build host and resolved against the seat's own
`/usr/lib`:

```
libcurl.so.4     libfribidi.so.0  liblzo2.so.2   libcrypto.so.3   libtinyxml.so.2.6.2
libz.so.1        libwayland-client++.so.1  libwayland-cursor++.so.1  libwayland-egl++.so.1
libasound.so.2   libcap.so.2      libdbus-1.so.3 libnfs.so.11.2.0 libudev.so.1
libass.so.9      libuuid.so.1     libavcodec.so.60  libavfilter.so.9  libavformat.so.60
libavutil.so.58  libswscale.so.7  libswresample.so.4  libpostproc.so.57
libfmt.so.10     libfreetype.so.6 libharfbuzz.so.0  libpcre.so.1    libspdlog.so.1.13
libsqlite3.so.0  libtag.so.2      libtinyxml2.so.10 libdrm.so.2     libxkbcommon.so.0
libGLESv2.so.2   libEGL.so.1      libstdc++.so.6      libm.so.6     libgcc_s.so.1
libc.so.6
```

`libpostproc.so.57` is in that set and the seat only has it from the rebuilt
ffmpeg — that is the OS-layer's half, doing its job. So Kodi's link needs no
curl-side or TLS-side half of its own beyond `libcurl.so.4` and
`libcrypto.so.3`, and the https transport it actually uses is
`libavformat.so.60`'s.

Root filesystem free space, in the order the installs happened: 205 M before
anything Kodi-related, 133 M after the kodi deb, 130 M before the `r0.2`
ffmpeg halves, 110 M after them. The seat's `/` is 4.2 G total; `/tmp` is an
885 M tmpfs; `/gamedata` is `/dev/mmcblk0p11`, ext4, with 2.7 G free.

## The run, read off Kodi's own log

The invocation that starts, and what Kodi answers to it:

```
Kodi compiled 2025-10-31 by GCC 13.4.0 for Linux ARM 64-bit version 6.6.0 (394752)
Running on jep106:0020 … STMicroelectronics STM32MP257F-DK … openstlinux-6.6-yocto-scarthgap-mpu-v26.02.18
ARM Features: Neon enabled
FFmpeg version/source: 6.1.3
```

`FFmpeg version/source: 6.1.3` is the seat's ffmpeg and not an internal one —
the point of the OS-layer switch. `--windowing=wayland` initialises, EGL comes
from `Vivante Corporation` at `EGL_VERSION 1.5`, VSYNC is enabled through GLES,
the surface is 1920×1080 and the audio device selected is the seat's own ALSA
card `STM32MP25DK / 400b0000.audio-controller-i2s-hifi i2s-hifi-0`.

Kodi's own special-path table, from the same log:

| path | mapped to |
| --- | --- |
| `special://xbmc/` | `/usr/share/kodi` |
| `special://xbmcbin/` | `/usr/lib/kodi` |
| `special://xbmcbinaddons/` | `/usr/lib/kodi/addons` |
| `special://masterprofile/` | `/tmp/kodi-u/userdata` |
| `special://envhome/` | `/home/root` |
| `special://home/` | `/tmp/kodi-u` |
| `special://temp/`, `special://logpath/` | `/tmp/kodi-u/temp` |
| `special://profile/` | `special://masterprofile/` |

The binary's own usage, read at this pin: the Linux section answers
`--windowing=wayland`, `--logging=console`, `--audio-backend=alsa` and
`--gl-interface=<interface>`, with **one** window system available — the port
switch is not a guess. There is no `-u` and no `-t`; `-p` is `--portable` and
takes no path, which is why an earlier round's `-u /tmp/kodi-u -t /tmp/kodi-t`
run read its cmdline and ignored it. `KODI_DATA` is the supported way to point
at a writable home, and the `strings` table in the binary names it.

Kodi's playlist provider runs at startup —
`CDirectoryProvider[special://videoplaylists/]: refreshing..` and
`Getting Directory (special://profile/playlists/video)` — so the IPTV list is
read from the player's own home, not from a path handed to it.

## The settings question, and the control channel

The deb installs the *definition* of every setting at
`special://xbmc/system/settings/settings.xml`, 175,354 bytes, and grepping the
web-server block out of it answers:

```
2152:  <setting id="services.webserver" type="boolean" label="263" help="36328">
2153:    <level>1</level>
2154:    <default>false</default>
2157:  <setting id="services.webserverport" … parent="services.webserver">
2159:    <default>8080</default>
```

so Kodi 21/Omega does not turn its own control server on, and the `guisettings.xml`
the player wrote after a clean run keeps `services.webserver` at its default.
Nothing binds on 8080 — `curl -m 10 … http://127.0.0.1:8080/jsonrpc` answers
`Failed to connect … Couldn't connect to server` and `/proc/net/tcp` carries no
`:1f90` entry at all. What does bind, with no switch touched, is Kodi's raw-TCP
JSON-RPC: `/proc/net/tcp6` answers `00000000000000000000000000000000:0100007F:2382`,
which is `127.0.0.1:9090`. The seat's busybox `nc` takes
`nc [IPADDR PORT]`, and the channel answers:

| method over `nc 127.0.0.1 9090` | answer |
| --- | --- |
| `Player.Open` (item = a URL) | `{"result":"OK"}` — and Kodi's log then names the whole play |
| `Player.Open` with `options.repeat` as a boolean | `Invalid params` naming `options.repeat` and the types it accepts — the validator, not a missing method |
| `Player.GetActivePlayers` | `[{"playerid":1,"playertype":"internal","type":"video"}]` |
| `Playlist.OnClear` | written to the socket by Kodi itself at the playlist hand-over |
| `GetVersion`, `GetSystemInfo`, `GetCapabilities`, `GetMethodNames`, `File.GetDirectory`, `Player.GetProgress`, `VideoCache.GetStatus` | `{"error":{"code":-32601,"message":"Method not found."}}` |

The `Player.*` half answering is what makes the TCP port a measurement channel
at all: `Player.Open` starts the play, the log carries the demuxer's whole
reading. The `GetVersion`/`GetSystemInfo` half being absent there is stated
rather than worked around — this build serves part of the namespace over that
port, and the HTTP half is what those methods belong to.

The override attempts, all measured, in the order the binary's own answers
decided them:

| attempt | what Kodi answered | what it proved |
| --- | --- | --- |
| `sed` the player's own `guisettings.xml` to `services.webserver` true | nothing bound; the setting is written back at its default | `guisettings.xml` is what Kodi *writes*, not what it reads for a service switch |
| `special://masterprofile/userdata/settings.xml` written in that same form | `CSettings: loaded settings definition from special://xbmc/system/settings/settings.xml` … nothing bound | the file the binary names is `special://xbmc/system/settings/settings.xml`; a `userdata/settings.xml` of this layer's shape is not read for it |
| `--settings=/usr/share/kodi/system/settings/iptv.xml` carrying a plain `<settings version="2">` document | `Error loading /usr/share/kodi/system/settings/iptv.xml, no <advancedsettings> node` | the `--settings` file goes through the **advancedsettings** loader |
| the same argument against an `<advancedsettings xmlns="">` document carrying `<services><webserver>true</webserver>` | `Loaded settings file from /usr/share/kodi/system/settings/iptv.xml` and its contents echoed, and the player's own `guisettings.xml` then writes `<setting id="services.webserver">true</setting>` without its `default` attribute | the grouping follows the setting id: `services.webserver` is the `<services>` node's `<webserver>` child |
| the same file with dotted `<setting id="services.webserver">` entries inside `<advancedsettings>` | loads, and nothing bound | the dotted form is the settings-document spelling, not the advancedsettings one |
| the same file with the tree form | the setting takes effect; the player's `services.webserver` is non-default true; its TCP JSON-RPC keeps answering | this is the spelling that works |

`/usr/share/kodi/system/settings/iptv.xml` is a file written into the installed
tree at measurement time, **not** a drop-in this recipe ships: the seat's media
path is driven through the TCP port and the log, and a web-server drop-in
belongs to `layers/meta-watermelon-wine` if it is ever shipped.

## The IPTV measurement

Two legs on the seat, over the `r0.2` ffmpeg, in Kodi's own log
`/tmp/kodi-run9.log`, `--debug --logging=console`. The list is Kodi's own
`special://profile/playlists/video/iptv.m3u`, 665 bytes: `#EXTM3U` plus four
`#EXTINF` items carrying `tvg-id`, `tvg-name` and `group-title="IPTV"` —
`pts_shift` and `tos_ismc` and `x36xhzz` over plain http, and `x36xhzz` again
over https.

**Leg 1 — one https HLS item on its own.** Kodi hands it to its own player, the
player asks ffmpeg, and the log walks the master:

```
15:09:06.302  VideoPlayer::OpenFile: https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8
15:09:08.574  ffmpeg[…]: Input #0, hls, from 'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8':
             … 10 variants listed, up to Stream #0:9: Video: h264 (High), yuv420p, 1920x1080 [SAR 1:1 DAR 16:9], 60 fps, 60 tbr, 90k tbn
             Opening stream: 9 source: 256
```

Over the run that item costs **22** `[hls] Opening 'https…` segment fetches and
**9** `[https]` lines — the variant Kodi opened is the master's top rung, and
the segments came through ffmpeg's own https handler, which is what the `openssl`
switch bought. `Player.Open` answered `OK`, `Player.GetActivePlayers` answered
`playerid 1, playertype internal, type video`.

**Leg 2 — the whole list, walked in order.**

```
15:09:26.648  VideoPlayer::OpenFile: special://profile/playlists/video/iptv.m3u
15:09:30.656  ffmpeg[…]: Input #0, hls, from 'http://test-streams.mux.dev/pts_shift/master.m3u8'
                        1280x720, 25 fps, plus a Data: timed_id3 (ID3 / 0x20334449) stream
              played 2:44 of that item
15:12:14.661  CVideoPlayer::OnExit() / thread end: CVideoPlayerAudio::OnExit()
15:12:14.912  VideoPlayer::OpenFile: special://profile/playlists/video/iptv.m3u   (the list reopened)
15:12:15.743  Input #0, hls, from 'http://test-streams.mux.dev/tos_ismc/main.m3u8'
              still fetching [http] Opening '…/tos_ismc/tos_1080p/54.m4s' at 15:34:50
```

So the list is parsed (the `#EXTINF` names and groups are what it carries), the
items are opened in order, one item plays to its end and the next is opened, and
every segment fetch is named with its scheme. Across the run the tally is
**70** `[hls] Opening 'http…` lines and **67** `[http] Opening` lines against
the https pair above, and three distinct demuxed masters —
`pts_shift/master.m3u8`, `tos_ismc/main.m3u8`, and the https `x36xhzz/x36xhzz.m3u8`
from leg 1. What the playlist leg did *not* reach at 15:34 is its third and
fourth items, the http and the https `x36xhzz` masters, because item 1 was still
walking at 19 minutes — recorded as still open rather than counted, so the
`https` item *inside* a playlist is proved only by leg 1, not by the walk.

Cost of that run, read out of the kernel rather than guessed. At 23:24 of
elapsed play: `utime=68063 stime=6570` ticks at 100/s — 680.63 s of user time
and 65.70 s of system time, about 53 % of one core — with
`VmPeak 1624300 kB`, `VmRSS 273664 kB`, `RssAnon 219516 kB` and 19 threads.
The audio half is not a success story: the log carries **1,992** `CAESinkALSA`
lines of which **1,920** are `CAESinkALSA - snd_pcm_writei(-5) Input/output
error - trying to recover`, so the seat's i2s-hifi card is being written and
refused through the whole play while the picture leg runs clean. Kodi selects
that card and keeps its ALSA sink; the recovery is the player's own, and the
sound leg is stated as refused rather than assumed heard.

## The same legs before the OS-layer switch, which is why the switch is needed

Over the `r0.1` ffmpeg (`gpl` only, no TLS), `/tmp/kodi-run8.log`:

```
Playlist Player: skipping unplayable item: 0, path [special://profile/playlists/video/iptv.m3u]
Playlist Player: no more playable items... aborting playback
Error, could not open file https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8
ffmpeg[…]: https protocol not found, recompile FFmpeg with openssl, gnutls or securetransport enabled
OpenDemuxStream - Error creating demuxer
```

so an https item in a playlist is *skipped*, and a list of nothing-but-https
items answers `no more playable items… aborting playback` — an IPTV client on
this seat would have played nothing at all. The same list over plain http did
play then, which is what separates the transport from the demuxer: the very
same item over http read `Input #0, hls` with the same 10-variant table and its
`.ts` segments. That http leg, mid-run, cost `utime=17980 stime=1123` ticks at
`VmRSS 202180 kB` over 20 threads.

## The test items, and what answers and what does not

Read off the seat with its own `curl`, over the https and http forms:

| item | answer |
| --- | --- |
| `https`/`http://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8` | 200, 752 B — 10 variants to 1920×1080 |
| `http://test-streams.mux.dev/pts_shift/master.m3u8` | 200, 1,239 B |
| `http://test-streams.mux.dev/tos_ismc/main.m3u8` | 200, 918 B |
| `https://test-streams.mux.dev/x36xhzz/x36xhzz_0.m3u8` | 404 |
| `http://test-streams.mux.dev/tears_of_steel_1080p/master.m3u8` | 404 |
| `http://test-streams.mux.dev/x36xhzz/url_0/193039199_mp4_h264_aac_hd_7.ts` | 404 — a segment's name is not a stable URL, only the master's |
| `http://commondatastorage.googleapis.com/gtv-videos-bucket/sample/…mp4` | 403 |
| `https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_320x180.mp4` | 404 |
| `http://demostream.tv/1080p` | no answer at all in 7.8 s |

The `mux.dev` test stream is what the whole measurement runs against because it
is the only IPTV-shaped master this seat can reach over **both** schemes; the
403/404 set is here so nobody reads a silent player as a working channel.

## Failure modes, as the seat answered them

| attempt | what the seat answered | what answers it |
| --- | --- | --- |
| `-u /tmp/kodi-u -t /tmp/kodi-t -l 2 --quiet -b` handed to `kodi.bin` | the process starts and its `/proc/<pid>/cmdline` carries exactly those arguments, and its own log says nothing about them | Kodi 21/Omega's usage has no `-u`, no `-t` and no `-l`; `-p` is `--portable`. The writable home comes from `KODI_DATA`, the log from `--logging=console` plus `special://temp/` |
| a bare `kodi.bin` under the seat's weston, no `KODI_DATA` | it writes under `special://envhome/` `/home/root` on a read-only-ish home | `KODI_DATA=/tmp/kodi-u` plus `HOME=/home/root`, with `XDG_RUNTIME_DIR=/run/user/1000` and `WAYLAND_DISPLAY=wayland-0` from the seat's own weston pid 1306 |
| `curl` to `http://127.0.0.1:8080/jsonrpc`, with and without `-u kodi:` | `Failed to connect … Couldn't connect to server` in both, in every settings-flavour tried | `services.webserver` defaults to false in the deb's own definition file; the HTTP server is off and authentication is not the question |
| a settings override in `guisettings.xml`, in `userdata/settings.xml`, or in the dotted form | the setting is or is not written back, and nothing ever binds | only the `<advancedsettings>` tree form through `--settings=` takes effect |
| `nc -N 127.0.0.1 9090` | `BusyBox v1.36.1 … Usage: nc [IPADDR PORT]` | busybox's `nc` takes `nc [IPADDR PORT]` and has no `-N`; `printf … \| nc 127.0.0.1 9090` is the form that drives the channel |
| `GetSystemInfo` / `GetVersion` / `File.GetDirectory` over the TCP port | `Method not found.` | the TCP server serves the `Player.*` and `Playlist.*` halves only at this pin; the playlist's own provider read and the log stand in for the `File.*` half |
| an https item with the seat at `r0.1` ffmpeg | `https protocol not found, recompile FFmpeg with openssl, gnutls or securetransport enabled`, `OpenDemuxStream - Error creating demuxer`, the item skipped | the OS layer's `PACKAGECONFIG:append = " gpl openssl"` at `r0.2`, and the seat's own `libssl3`/`libcrypto3` at `3.2.6-r0.0` |
| `readelf`/`ldd` on the seat | `readelf: command not found`, no `ldd`; BusyBox `find` has no `-printf` and no `-newermt` | the NEEDED set is read on the build host off the *same* deb and resolved against the seat's own `/usr/lib`; the seat's `ldconfig -p` cache carries 493 entries and is not what proves the set |
| the kodi deb through `dpkg -i` with the seat's package set as it was | `kodi` stays `install ok installed` only once its version-less `libcdio` name resolves, and the install needs `dpkg --configure kodi` after `libcdio19` goes in | install `libcdio19_2.1.0-r0.0_arm64.deb` first (dpkg's soname-prefix rule matches the bare `libcdio` to it) and the seat's `libpugixml1` half for `waylandpp` |
| the accepted WARNING | round 3's log carries 2 × `SRC_URI uses unstable GitHub/GitLab archives … [src-uri-bad]` on this recipe | `INSANE_SKIP:${PN} = "src-uri-bad"` is deliberate: the two DVD archives are the exact bytes Kodi's own build hashes, and a git url would hand it a different archive |
| Kodi's own audio sink | 1,920 × `snd_pcm_writei(-5) Input/output error — trying to recover` | the player keeps its ALSA sink and recovers; the card is the seat's `i2s-hifi-0`, and whether the sound is heard is stated as refused here rather than assumed |

## The video rounds: the GStreamer codec, the frame rate, and the video window

The three rounds `r0.02` to `r0.04` are one question: what does an IPTV
1080p60 stream cost on this board, and where does it cost it. `r0.01` already
played one, with Kodi's own ffmpeg decoder, and nobody at the panel had
called that smooth. These rounds put the seat's own VPU inside Kodi and
measure both halves, the decoder and Kodi's presentation, separately.

### The port switch, and the round that paid for it

| round | switch set | tasks | wall | what it answered |
| --- | --- | --- | --- | --- |
| `r0.01` | full options, no `CORE_PLATFORM_NAME` | `Attempted 3858 tasks … all succeeded` | 989 s / 853 s | the debs, the IPTV legs |
| `r0.02` | full options **plus** the codec sources | died in `kodi:do_compile`, no compiler error at all | 210 s | the compile's own `virtual memory exhausted: Cannot allocate memory` and `internal linker error`, in `libretrocoinjector.so` and then in `kodi.bin`. That is the build host's headroom: the earlier round's peak was 3,310 MB by `Usage:`, and `libretrocoinjector.cpp` is **504 KB of source** — 590 object files for the retro player, whose video path is a GL of its own this seat does not have |
| `r0.03` | `-DCORE_PLATFORM_NAME=wayland -DAPP_RENDER_SYSTEM=gles`, plus the GStreamer codec | `Attempted 2524 tasks of which 2521 didn't need to be rerun and all succeeded`, 0 WARNING, 0 ERROR | 1294 s cold, 755 s warm | 651 `.o` instead of 1,168; 114 undefined-reference lines in the log, **0** of them matched by `error:`; `kodi.bin` links |
| `r0.04` | the same, plus the video window | pending, see the note below | — | — |

The port is not cosmetic on this board. With it, Kodi stops compiling the
retro player, the desktop/Win32/GBM/X11 window systems, the FFmpeg, VAAI and
DRMPRIME GL interfaces, the OpenGLES-2/OpenGL/Metal renderers and every
cross-compile side they carry. Read off the seat's own GL after the port:

```
GL_RENDERER  Vivante GCNANOULTRA31_VIP2   GL VERSION  3.10
```

and that driver answers only `EGL_GLES2_OVERRIDE_DEVICE_SPECIFIC`: the
`GLvivid` vendor lib is in the image and the Vivante `libgbm` is not, which
is why the seat's other players run GLES too and why Kodi's GBM interface
could not be the port here. The seat's `libgbm` absence was checked by
`apt` as well as by eye: `apt list libgbm-dev` answers "Unable to find",
while `waylandpp-dev`, `libglean-dev`, `libegl-dev` and `libgles2-3.0-dev`
are all there — the same set this layer's own games recipes use.

The one thing the port could not buy is the wayland protocol classes Kodi's
own client is generated from: the `scanner`/`wayland-scanner` build step in
`xbmc/windowing/wayland/CMakeLists.txt` runs during the build, and the
collection's wayland does not stage a scanner binary, so the recipe passes
the classes `-DWITH_WAYLAND_SCANNER` names into that generated tree — which
is what makes them match the seat's `libwayland-client.so.0.22.0` exactly
instead of a newer protocol's idea of it.

Kodi's own codec choice also had to be forced, and the reason is a
`grep`, not a guess. `xbmc/cores/VideoPlayer/DVDCodecs/DVDCodecs.cpp:12`:

```
bool CDVDCodecInterface::Supports(CDCODEC_INTERFACE interface) { return true; }
```

The interface probe answers yes to everything, so a build that has a VAAI
or DRMPRIME codec in it picks one — and the wayland port has no GL interface
at all, so the codec chosen could not get a GL context. `0009` registers
the new codec in `WinSystemWaylandEGLContextGLES.cpp:49`, the one place in
the port where Kodi's EGL context is alive; Kodi's own
`CDVDVideoCodecDRMPRIME::Register()` sits at the same line of its own
GBM context file, so the codec lands where its window system's EGL is.
`0010` adds the codec's two sources to the `lib Kodi_VideoCodecs` target's
sources — Kodi 21.3 has no glob and no `DVDVideoCodec` list in its cmake at
this pin; the sources are named one by one.

The GStreamer package name had to be fixed on the way, too: the collection's
own `gst-devel` is a `PACKAGECONFIG` of the **build** image only, so it is
not in `IMAGE_FEATURES` at app-recipe parse time, and the first round's
`--use=gst-devel` line answered nothing at all. The collection's
`filesystem` recipes spell the same dependency
`package_gstreamer-1.0-dev` (`collection_permissions/filesystem/recipes/graphics/gstreamer.bb:
gstreamer-1.0-dev: ["package_gstreamer-1.0-dev"]`), and the seat confirms
the half is installed: `apt list gstreamer-1.0-dev` answers
`gstreamer-1.0-dev 1.22.0` — so this recipe's `DEPENDS` names the dev half
and the cmake line takes `--use=gstreamer-1.0-dev`, next to
`--use=GL_ES-2.0 --use=EGL-1.0`, the two the collection already passes for
Kodi's window system.

### The codec, and what each part of it is for

`CDVDVideoCodecGStreamer`, 333 header lines and 800 source lines:

| part | why it is there |
| --- | --- |
| `h264parse ! v4l2slh264dec ! applicationsrc -> gstappsink` | the decoder is the seat's VPU, `v4l2slh264dec`, `/dev/video5`, `hantro-vpu` — the same one the seat's own YtGst path uses for 1080p60 |
| the source caps set with `gst_base_src_set_caps` | `h264parse` refuses a stream it was not told the shape of; feeding it an Annex-B bitstream without announcing it is what made it abort |
| the whole pipeline added at once, one `gst_element_set_state(PLAYING)` | adding elements to a pipeline that is already started is what crashed it — see the crash below |
| `GstBuffer` copied into Kodi's `CVideoBuffer` | a `GstBuffer` cannot outlive the sample it was mapped from, and Kodi holds a picture for several frames. Measured: waiting for the picture 1.0–3.1 ms, the copy 3.0–4.7 ms, about 4–5 pictures' worth of CPU at 60 fps |
| a `BitstreamConverter` in front, like `CDVDVideoCodecFFmpeg` | the same Annex-B/AVC decision Kodi's ffmpeg codec makes |
| `DrainSink()` on end of stream | the VPU holds pictures for the frame beyond the last packet; without it the last 2–3 pictures of a file are dropped and the frame rate reads low |
| `Reset()` ends, drains and rebuilds | a seek reuses the codec object, like Kodi's other codecs |

### The crash it took a round to fix

`Segmentation fault:11`, core in `h264parse`, the same for the sample file
and for an IPTV stream, first frame of the first play:

```
#2  0x… in gst_h264_parse_change_streaming_type (…)
#3  gst_element_set_state (GST_PIPELINE PLAYING)
#4  CDVDVideoCodecGStreamer::BuildPipeline()
```

`h264parse` was being added to the pipeline **after** `h264parse`, `dec` and
the sink were each individually set to `PLAYING`: the parser is re-entered
with a new streaming type while it is already running. The fix is the shape
a GStreamer pipeline is built with at all — `gst_bin_add_many`, one
`gst_element_set_state`, then the bounded `gst_element_get_state` wait —
and the caps announced before the parser is added. After the fix,
`/gamedata/media/gst-repeat.sh` opens a 1080p60 file **eight times in a
row** in one Kodi, the pid does not change, `opens` and `sinks` climb to
`8/8`, and no `Segmentation fault` and no new core appears; the 74 cores
in `/var/lib/systemd/coredump` before and after are the same set, all from
earlier dates.

### The leak, and the fact that makes Kodi's own reference codecs leak here

With the codec switch on and one 1080p file playing, the process grows:

| t | RSS |
| --- | --- |
| 6 s | 174 MB |
| 14 s | 375 MB |
| 22 s | 645 MB |
| 30 s | 1,002 MB |
| 38 s | 1,286 MB |
| 44 s | 1,536 MB — killed, and the seat has no swap |

The mechanism is in the picture handling `CDVDVideoCodecGStreamer` had
inherited from `CDVDVideoCodecDRMPRIME`, and it is in `CDVDVideoCodecDRMPRIME`
and `CDVDVideoCodecVAAPAI` on this pin too: a `VideoPicture` is pooled
(`GetAllowedReferences() = 5`), and a pooled picture is only returned to the
pool when its buffer reference count falls to zero. Those codecs store the
new buffer in `pVideoPicture->videoBuffer` without releasing the one already
there, so the count never reaches zero, the pool never reuses a picture, and
every picture is a fresh 2.2 MB allocation. Releasing the buffer that is
being replaced fixes it; after the fix the same file over 44 s of playback
answers **174 → 181 MB**. `CDVDVideoCodecFFmpeg` does it right, which is why
the ffmpeg path never showed it.

### The frame rate, measured with the decoder and the presentation apart

| what | fps | CPU of the whole player | RAM |
| --- | --- | --- | --- |
| Kodi, ffmpeg software decode (`r0.02`, switch off) | 32.3 | 159 ticks/s of the board's 200 | leaked, 1.4 GB in 20 s |
| Kodi, GStreamer decode (`r0.03`, switch on) | 32.9 | **135** ticks/s of 200 | 174–181 MB steady |
| GStreamer decode and copy only, Kodi not drawing | 30–40 | ~115 | 86 MB |
| a `320×240` grey rectangle Kodi draws itself, no video at all | **32.0–32.9** | ~100 | — |

The last row is the answer: Kodi on this seat cannot go past about 33
pictures a second **with no video in the picture at all**. So the two ends
agree — the VPU path is genuinely cheaper, 135 against 159 ticks, and the
decode is genuinely not the wall, 30–40 with Kodi's draw turned off — and
the wall is Kodi's presentation. A 24 fps file confirms it from the other
side: Kodi answers `CalcDropRequirement - hurry: 0`, no drop, and the
compositor still asks for nothing beyond its own pace. Kodi's own renderer
log on the seat says `Video: GetDesc  HDMI-A-1 1920x1080@60.0`.

### What this seat's Wayland can and cannot do about a frame, read off the image

| probe | answer |
| --- | --- |
| `strings /usr/lib/libwayland-client.so.0.22.0` for `wl_compositor_*` | `create_surface`, `create_region`, `detach`, `remove`, `get_screenshots`, … — **no `import_buffers`**, so the linux-dmabuf portal is not in this client at all |
| same for `from_dmabuf`, `make_buffer` | nothing: no `wl_buffer_from_dmabuf` either |
| `/dev/dma_heap/*` | absent, and no DRM render node (`weston.log` never names one) |
| `strings /usr/lib/libwayland-client.so.0` for `drm_create` | nothing |
| `wayland-client-protocol.hpp`, `shm_pool_t` | `create_buffer(offset, width, height, stride, shm_format)` — and `xrgb8888` is one of the formats |
| `wl_shm_pool_*` in the C client | `wl_shm_pool_make_empty`, `wl_shm_pool_make_resize`, `wl_shm_pool_create_buffer` |
| the seat's own `waylandsink` | present, props `fullscreen` and the lateness ones only, **no position** |

That is the whole basis of the design below, and it also explains why
Kodi's `CDVDVideoCodecDRMPRIME` and `CDMAHeapBufferObject` do nothing on
this seat: the portals they need are not in the compositor's client.

### The video window, and what it changes

The seat's YtGst path — `h264parse ! v4l2slh264dec ! waylandsink
fullscreen=true`, which is what plays 1080p60 perfectly on this board, with
Kodi not in the picture at all — puts the frame in a **window of its own**.
That is the shape the last two rows above say is missing, so `r0.04`
gives Kodi the same presentation while it keeps Kodi's own demuxing,
pts handling, subtitles and drop logic:

| patch | what it does |
| --- | --- |
| `0011`, `0012` | `videoplayer.usegstreamerwindow`, beside the decode switch, invisible, default off |
| `0013` | the wayland window system opens **a second surface before its own**, so a compositor that stacks windows in the order they arrive keeps it underneath Kodi's. A surface with no buffer committed shows nothing, so a stream that never plays leaves nothing behind, and the window is never torn down |
| `0014` | `ShowVideoFrame()`: the NV12 the codec got is written into a `wl_buffer` made from the compositor's own shared memory — one pass, letterboxed into the surface size, the primaries taken from the sample's `color-matrix` — then `attach` + `damage` + `commit`. **Four pools, one per in-flight frame, each exactly one frame**, because writing into a pool the compositor is still compositing would blend two frames |
| `0015` | `CLinuxRendererGLES::Render()` returns while the codec says a window is in use. That one call is the video pass, `UploadTexture` + `RenderSinglePass`, so both the 2.2 MB texture upload and the 1080p shader draw are gone |
| — | Kodi's surface is cleared with **alpha 0** already (`glClearColor(m_clearColour, …, 0)`, and the EGL context asks for `EGL_ALPHA_SIZE, 2`), and `ApplyOpaqueRegion()` stops claiming the whole surface: the region becomes the whole surface **minus** the fitted video rectangle, so the window shows through and the skin, the OSD and the overlays stay on top |

What this trades is honest and measured below: the compositor takes only a
32-bit shared-memory buffer on this seat, so the frame is converted on the
CPU once — about 8.3 MB a frame — in place of Kodi's own 2.2 MB upload, one
1080p shader draw and one 1080p composite. The seat's Wayland gives no way
to place the window, so the window is the surface and the letterboxing is
baked into the frame.

### Two things this round can only record as limits, not fix

- with the window in use the GLES renderer's video pass is skipped whole,
  and on this pin the subtitle and OSD overlay passes have no GLES path of
  their own — the seat's `RenderUpdateVideo()` is empty. So a
  subtitle-bearing file needs the switch off. The test media here carries
  no subtitles; a real IPTV caption is on the list of things to measure
  before the switch is ever default on.
- Kodi's audio backend on the seat has to be **`--audio-backend=pipewire`**.
  The `alsa` default reaches `Failed to set up an ALSA player` here for the
  reason the games layer's log records — the pipewire pin moved the alsa
  sound card's sink, which is an OS-level fix in `layers/meta-watermelon-wine`,
  not a Kodi one — and with the pin the sink is pipewire and 48 kHz. Kodi's
  own log then answers `AIALSA: Setting frequency to 48000 Hz` and
  `AAC_ALSA: Initialized ALSA renderer`, and `libasound.so.2` is one of the
  39 `NEEDED` entries of `kodi.bin`.

### The feeding side: what the panel is given, and where it sits

Shown through the sink's own window (`KODI_GST_EMBED=0`), which is the shape
the seat actually uses: the board decodes, `waylandsink` puts the frame on the
panel, and Kodi keeps its demuxing, its pts handling and its own clock.

| round | what the panel answered |
| --- | --- |
| before the feeding side existed | the panel showed the film **1.0-1.6 s ahead of the wall** while Kodi's clock sat at the wall: the file scanner reads a second and a half of packets in a few milliseconds, every one of them was due at once, and the panel had the film's opening before Kodi's clock had started |
| `r0.23` | **60-62 pictures a second** handed to the pad on a 60 fps ruler clip, 30 of them pulled by Kodi; the panel sits **-164 to -30 ms** from the wall and holds there |
| `r0.24` | the sound measured where it is made: **36-46 ms behind the wall**, inside one frame at 60 fps. The picture in this round swung (-1170 to +808 ms) and the round was not shipped - see the clamp below |
| `r0.25` | **50-75 pictures a second** at the pad for the 1080p60 film, three minutes of it: the panel's film advanced **181.53 s over 181.72 s of wall** (0.9990x), the panel settled at **-43 ms**, the sound at **48 ms**, the two **5 ms apart** |
| `r0.26` | the containers (table below); `KODI_GST_FOLLOW_SOUND=1` was tried here and is slower and worse placed: 214.1 s of film over 210.4 s of wall, panel -182 ms against the sound's -40 ms, **142 ms apart** |

Three things had to be measured before any of those numbers meant anything:

- **the picture rate is read at the pad, not at Kodi's pull.** A probe on the
  pipeline's own pad counts the frames that pass it. Kodi asks for 30 a second
  of a feed the board is delivering at 60, and reading Kodi's pull rate is what
  made an earlier round report "40-48 fps" for a 60 fps file.
- **the panel's position is the frame's running time against the wall clock.**
  Against the pipeline's own clock it looked 41 ms behind the wall while it was
  in fact showing the film 8 per cent fast: the clock a GStreamer element
  reports is monotonic since boot, not the film's.
- **the sound is paced on the wall.** `CAESinkPipewire::AddPackets` hands over
  the audio its clock asks for and waits out the rest of the period, so the
  audio's own seconds track the wall's, and `GetTime()` gives PipeWire's delay
  for what it has already queued. Measured at the sink that is the 36-48 ms
  above - under one frame at this rate, which is why a picture aimed at the
  wall is already a picture aimed at the sound, and why nothing on the seat
  says which side of the last frame to close.

The feeding side is a **phase controller, not a ceiling**:
`due = anchor + (packet's running time - anchor's running time) + phase`, and
the closed loop moves `phase` by the error the panel reports. Two mistakes cost
a round each to find:

- the anchor moved on a *pause* in the feeding. Once the pad has taken everything
  the pipeline handed it, Kodi's pull goes quiet, and that pause is this hold's
  own doing: re-anchoring there released the read-ahead again, every other
  packet. A film with B-frames also hands the scanner its packets two pictures
  out of picture order - decode order, not a jump - which moved the anchor on
  almost every packet and stopped the hold holding. The anchor now moves only
  when the running time jumps more than 1.5 s either way, which is what a seek
  looks like; if the pipeline ever does stall, the wall catches up with the
  schedule by itself and the holding stops.
- `r0.24` widened the phase to whatever the target asked for, both ways: the
  loop ran to the far clamp, starved the pad (100+ empty pulls, the pad answering
  9 pictures a second), then flooded it at 80. Handing packets *earlier* than
  the film's schedule is the read-ahead, so in `r0.25` that bound stays at
  `KODI_GST_PUSH_AHEAD`, hold-back is bounded by the target's own distance, a
  correction measured a second late is not applied in one go, and the dead band
  is 40 ms because a frame at 60 fps is 17 ms.

The containers, `r0.26`, each opened and read back off the codec's own line
(`matrix.sh` in the seat's media dir, one item after another):

| item | Kodi's position | pictures a second at the pad |
| --- | --- | --- |
| `big-buck-bunny-1080p60.mp4` | 17 s of 10:34 | 54-58 |
| `t720.mp4` | 18 s of 40 | 54-70 |
| `t480.mp4` | 18 s of 40 | 48-60 |
| `t1080.mkv` | 18 s of 40 | 58-72 |
| `t1080.ts` | 18 s of 40 | 52-77 |
| `t1080.avi` | 17 s of 40 | 78-80 |
| `t1080.mov` | 17 s of 40 | 61-65 |
| `t720.webm` | refused, and the line says so: codec 167, the board offers vp8 | - |
| `http://127.0.0.1:8099/test.m3u8`, the seat's own `http.server` serving 4 s MPEG-TS segments | 17 s of 30 | 58-63, Kodi pulled 46-55 of them |

`.ts` and `.avi` were refused on `r0.25` for my own reason: Kodi's
`CBitstreamConverter` logged `Invalid avcC` and the codec treated a converter
it could not set up as a reason to reject the stream, which in a build with no
ffmpeg video codec left is no picture at all. `r0.26` hands the packets to
`h264parse` untouched in that case - it takes Annex-B and avcC alike and rewrites
the headers itself - and logs which containers took that route: the fallback
line appears three times in that matrix log, once each for the ts, the avi and
the mov. An MPEG-TS playlist is what a real IPTV feed looks like, so this was
worth fixing before any channel list.

| variable | what it sets |
| --- | --- |
| `KODI_GST_PUSH_AHEAD` | how far packets may be handed over *before* the film's own schedule, ms; default 300 |
| `KODI_GST_TARGET_LEAD` | where the panel should sit against the wall, ms; default 0, which is where the sound measured out |
| `KODI_GST_FOLLOW_SOUND` | makes the panel follow the sound's measured position instead of the wall. Off: the two are inside one frame of each other without it, and following costs the pace |
| `KODI_GST_EMBED` | `0` shows the picture through the sink's own window, the shape that works here; `main` and the embedded path stay black, `PrimeVideoSurface()` is not implemented |
| `KODI_GST_SINK_SYNC` | starves the decoder to 0.1-1.4 fps on this board; off |


## Still open after this round, stated as open rather than guessed at

- The playlist leg's third and fourth items — the http and the https `x36xhzz`
  masters *inside* a list — are not reached yet at 15:34 and need a longer walk
  (one long-sleep pass over the seat's log rather than polling) before the
  https-inside-a-playlist claim rests on the walk instead of on leg 1.
- Kodi's audio leg is answered now, and the answer is `--audio-backend=pipewire`
  on the seat: the user heard the audio with it, the panel answers 48 kHz, and
  the reason the `alsa` default is dead is the games layer's pipewire pin —
  recorded in the games layer's audit log, fixed at OS level. It answers a
  second question now too, *where the sound is*: `CAESinkPipewire::AddPackets`
  logs once a second how much film it handed the speakers over how much wall,
  plus PipeWire's own delay for the queue it has already built, which is 36-48
  ms here. What is open on the audio side is that the number is a measurement
  and not a control - nothing on the seat says which side of the last frame
  worth of offset to close - and the pointer hover sound, `regions: 0` in
  Kodi's own log with `hover.wav` present in the skin.
- the window path's frame rate is not measured yet — `r0.04` is the build
  that carries it, and until a run on the seat says more than the 32.9 of
  the path before it, the switch stays default off and the ffmpeg codec
  stays the fallback.
- the seat's root filesystem reported
  `EXT4-fs error (device mmcblk0p10): ext4_mb_complex_scan_group:2500 …` while
  these plays ran, `/` at 83% full with 928 M free. An offline `fsck` before
  the IPTV library grows is an OS-level task, and the Kodi numbers above were
  taken on the file that has not yet been checked.
- YouTube is open, and the reason is a dependency of this recipe, not of
  the plugin: `plugin.video.youtube` 7.4.4 needs no `inputstream.adaptive`
  at all - its own `kodion.video.quality.isa` default is off, which selects
  its progressive path - and the only blocker in `addon.xml` was the hard
  `<import addon="inputstream.adaptive">`, which
  `recipes-multimedia/kodi-addons/kodi-addons-youtube.bb` patches out. The
  stack is built (`kodi-addons-youtube_1.0-r0.0_all.deb`, six sha256-verified
  zips from `mirrors.kodi.tv`) and installed on the seat. What stops it is
  that **this build has no script engine**: the seat answers
  `CServiceAddonManager: plugin.video.youtube failed to start` and
  `CScriptRunner: unable to run add-on script YouTube`, and so it answers for
  `service.xbmc.versioncheck`, which ships inside the kodi deb - no Python
  add-on runs here. `DEPENDS` carried no `python3` while Kodi's own
  `cmake/modules/FindPython.cmake` ends in `find_package(Python3 ... COMPONENTS
  Development)`, so cmake found nothing and built the player without one.
  `python3` was then added to both `DEPENDS` and `RDEPENDS:${PN}` and the round
  that carries it, `r0.27`, was built, installed and measured the same way on
  the seat: `readelf -d` of `/usr/lib/kodi/kodi.bin` still names no
  `libpython3.12`, and the two refusals come back unchanged. What is open is
  therefore not the addon and not the network - the seat reaches
  `www.youtube.com` and gets a 200 - but which switch Kodi's own `Python`
  lookup, the module named in `CMakeLists.txt:246` and resolved by
  `cmake/modules/FindPython.cmake`'s `find_package(Python3 COMPONENTS
  Development)`, needs from this sysroot. The next probe is `bitbake -e kodi`
  for the dependency and the configure log's `Python3` lines, not another
  play on the seat.
  A deb-dropped add-on is also not enabled by Kodi - the flag lives in its
  database, `"it can't be read from addon.xml"` in `AddonsOperations.cpp` -
  so the seat's leg enables it through `Addons.SetAddonEnabled` first.
- The web-server/JSON-RPC drop-in is a runtime file at
  `/usr/share/kodi/system/settings/iptv.xml`, not a packaged one. Deciding to
  ship it is an OS-level change and belongs to `layers/meta-watermelon-wine`,
  as is a `weston.service.d` autolaunch drop-in for Kodi.
- a stream this codec cannot open is refused, not handled: it opens
  `AV_CODEC_ID_H264` only and says which codec it was asked for. The seat's
  v4l2codecs plugin offers `v4l2slvp8dec` beside `v4l2slh264dec`, so a VP8
  or VP9 stream - what a `webm` on this seat is - is refused here even though
  the board can do VP8; that is unimplemented work, not a limit of the board.
  A stream whose container confuses Kodi's bitstream converter takes the
  converter-less route described above instead.
- `kodi-addon-pvr-iptvsimple` and the `classes/kodi-addon.bbclass` its
  reference layer carries are the natural next item — an IPTV *channel list
  with a guide*, rather than a playlist: it needs `pugixml`, `zlib` and `xz`,
  and installs against `${includedir}/kodi`, `${libdir}/kodi/KodiConfig.cmake`
  and `${datadir}/kodi/cmake/AddonHelpers.cmake`, all of which this recipe's
  `${datadir}/kodi` install already carries.
- The gallery rule is the games layer's and asks for a `start.png`/`idle.png`
  pair of the player's own opening frame; nothing here captures Kodi's panel
  yet, and captures belong in `/gamedata/installs/shots/gallery/kodi/`.

## The seat's two clocks, measured with no ears (r0.50 - r0.59)

"The video lags" and "the video is almost 95% dark" are both answers about the
panel, and both were answered by measurement rather than by eye: where the picture
stands in the film, where the sound stands in the film, and what the panel actually
holds. The seat-side rigs named below are measurement only - the seat's Kodi is
driven over its JSON-RPC so nothing has to be pressed, and each run leaves a clean
Kodi running afterwards.

### The film that is a ruler

- `/gamedata/media/ruler.mp4`: 15.00 s, 900 frames at 60 fps, video `h264 yuv420p
  1920x1080` at 34 kb/s, audio `aac 48000 Hz mono` at 46 kb/s. A click every 200 ms
  on the same stamps as a bar that sweeps once a second, authored A/V offset 0.
  Read out of its own audio: **75 clicks, first at 0.000 s, spacing min/max/mean 0.200
  s, drift 0.000 s** - the film is a clean ruler, as assumed.
- Its picture is thin white marks on black: whole-frame mean luma **0.2**, max 253.
  So the ruler answers nothing about brightness. Brightness tests use
  `/gamedata/media/bbb-new.mp4`, whose own mean luma, read from the file, is **237
  at 2 s, 241 at 7 s, 187 at 12 s**.
- `/gamedata/media/ruler-plus150.mp4` is the same film with the audio 150 ms late:
  the sign control, so "+ ms" in a pair row can be told from "- ms".

### The ear, read from the room and not from Kodi

- the seat's `arecord` is tinyalsa's (`/usr/bin/arecord -> aplay`): `-D` picks the
  PCM, `-f` the sample format, `-t` the **file type**, `-d` the length, the file name
  positional. The spelling `arecord -f S16_LE -r 48000 -c 2 -t 22 -q <file>` died with
  `arecord: main:607: unrecognized file format 2`, and every recording made that way
  was empty.
- the PCM list carries `pipewire` ("PipeWire Sound Server"), and the server runs as
  weston (pid 1211 `pipewire`, 1228 `pipewire-pulse`, `XDG_RUNTIME_DIR=/run/user/1000`),
  so the capture is taken as that user:
  `su -s /bin/sh weston -c "XDG_RUNTIME_DIR=/run/user/1000 arecord -D pipewire -c 2
  -r 48000 -f S16_LE -t wav -d 26 -q /home/weston/pwtest.wav"` - and it captures
  **what the speaker gets**, 26 s of stereo 48 kHz in 4 992 044 bytes.
- read the click grid out of that file: `/gamedata/media/ruler.mp4` played on
  **r0.57** gave **73 clicks, spacing min 0.200 / max 0.200 / mean 0.200 s, the last
  14.400 s after the first where the film's grid says 14.400 s → drift -0.000 s**;
  on **r0.58**, **one spacing of 0.222 s and a drift of +0.022 s** in 14.4 s.
- therefore the sound's path - Kodi's audio engine, PipeWire, the room - **neither
  stutters nor drifts**: at most one 22 ms hiccup in 15 s. What a listener can
  feel is a **constant phase**, which is what the pair row measures.

### The picture, read from the panel

- `weston-screenshooter` needs `XDG_RUNTIME_DIR=/home/weston WAYLAND_DISPLAY=wayland-1`
  and runs as weston; the mean luma is then taken from the png with the seat's own
  ffmpeg (`crop=<w>:<h>:<x>:<y>,scale=1:1,format=gray` + `od -An -tu1`).
- the dark-panel fault, counted rather than described, same bright film, screenshotted
  in the middle of the play:

| shape | the png | whole-panel mean luma | the pad probe's own count |
| --- | --- | --- | --- |
| the film's own stamps (0053, r0.56) | 11.5 kB / 11.7 kB | **0** | `2 frames in the last second` |
| the media's own stamps (0058, r0.57) | 2.33 MB / 547 kB | **244 at 4 s, 171 at 12 s** | 45-57 frames a second |
| `KODI_GST_EMBED=1` | 930 kB | 9 | Kodi's own frame, no film |

  A held picture due 30 times later than the sink's clock lets the sink see one
  picture a half second, so the panel kept its black - and because the film's window
  covers the whole panel, the weston desktop behind it went dark with it. `0058`
  put the media's own stamps back at the default; the same fault showed on the rate
  axis as the ±400 ms/s correction chase (r0.55: seven 400 ms corrections, 15 s of
  film across about 25 s of wall, `0.6x`).
- CPU with a film running: `kodi.bin` 8-10% of one core, weston 3-10%; `KODI_BAND=0`
  A/B showed the band is not the cost.

### What each round of the chain measured

| patch | the number it moved |
| --- | --- |
| `0050` | the sink paces the panel and the picture waits for the film's sound: **59.0-60.6 fps** measured over twelve seconds |
| `0051` | the hold is latched per film, not chased every second |
| `0052` | the feeding side waits for the film's first audio sample; `the sound started, 464 packets held for it are fed now` |
| `0053` | a stamp carries the film's own place - the shape that later starved the sink, kept behind `KODI_GST_FILM_STAMPS=1` |
| `0054` | the ear's own place in the film, published by `CAudioSinkAE` (`m_playingPts = audioframe.pts + audioframe.duration - GetDelay()`) |
| `0055`, `0056` | both halves of the measurement printed; the report moved to the audio side's call, since hanging it on the pad probe went silent for whole films |
| `0057` | the phase decided **once per film**: dead band 30 ms, largest single move 1 s |
| `0058` | the film's own stamps starve the sink and the panel goes black - the table above |
| `0059` | the two places are printed even with the media's own stamps: the pad probe keeps `g_lastHandedPtsNs`, the panel stands where the last picture handed to the sink stands, measured **17-24 ms** from the sink's own clock at 60 fps |
| `0060` | the clock is taken where it exists: `gst_element_get_clock` on a pipeline that has never been started answers **null**, which is why 0057 kept nothing and the pair row never printed; the pad probe adopts that clock with its own `gst_object_ref`, and a missing one now cancels only the branch that needs it |

- the pair row, once a second, is the whole answer in one line. r0.55 on the ruler:
  `the picture stands -2 ms ahead of the sound, in the film's own place: the panel is
  at 14.197 s, the ear is at 14.204 s` - the ruler's authored offset is 0, so that is
  **within one frame at 60 fps**; `0060` adds where the number came from, so the row
  will read `... the panel is at 14.197 s from the last picture handed to the sink,
  the ear is at 14.204 s`.
- the audio engine's own row reads `the sound of the film reached 13.298 s, the audio
  engine holds 0.760 s, the video side was handed film 13298 ms by kodi_audio_played_ms`
  all through a film: Kodi keeps about three quarters of a second of sound ahead of
  the picture it is given, which is the phase the one decision has to place.
- `Player.GetProperties` in Kodi 21 has **no `cachetime`**: asking for it fails the
  whole call with `array element at index 3 does not match`, which is how a rig came
  back printing nothing where a number was wanted.

## r0.75 .. r0.84: the audio-and-picture fault, measured one round at a time (2026-12-03)

The question the seat asked was simple and had been answered wrongly for a dozen rounds:
`the picture and the sound are out of step, and a jump makes them out of step differently`.
Every earlier correction was judged by the codec's own report, and that report is a
prediction, not the panel: `pictureMs = (the pipeline clock - base_time) + origin` is where
the sink's schedule says the picture stands, so a correction aimed by it is aimed by the
thing it is trying to move. Proof, on r0.76: the codec's rows said `the picture stands 1 ms
ahead of the sound` for 40 s while the screenshot said the panel was 1.5 s behind the sound,
and Kodi's own media clock agreed with the audio engine's row to 0.1 s. Two of the three
instruments are Kodi's own arithmetic; the one that is not is the screenshot.

The instrument. `/gamedata/media/ruler120b.mp4`: 120.168 s, clean PTS, a bar drawn in its
own bottom band whose length is the film's second mod 15, verified against four known
positions (7, 22, 62, 101 s), and whose sound begins with its picture, so the file's own
A/V offset is zero by construction. The panel's position is read off that bar
(`crop=1920:120:0:480,scale=60:1,format=gray`, bright pixels / 4 = seconds, quantised to
0.25 s); the sound's position is Kodi's `CAudioSinkAE` row; the media's position is
`Player.GetProperties.time`. The rigs print `apart` = bar minus ear for every row:
`/root/ksteady.sh` opens a film and never jumps; `/root/kdrag4.sh` jumps five times with
Kodi's own `Player.Seek` and takes a screenshot around each landing.

| round | what it changed | `apart`, film opened, no jump | what that says |
|---|---|---|---|
| r0.76 | the panel's place taken as the earlier of the schedule's prediction and the last picture handed to the sink | -1.4 .. -1.6 s for the whole film | the schedule held the sink 1.5 s back |
| r0.78 | the head start of a film measured (0 ms for this file) plus a seat constant of 1200 ms | -1.4 .. -1.6 s | still held too far back |
| r0.79 | the feed's phase ceiling raised from 300 ms to 2000 ms | +2.0 .. +2.3 s | the picture ran ahead of the media clock |
| r0.80 | the phase set, not chased: 400, 1200, 2000 ms | +2.1 s all three times | the phase is not the lever: AddData's pacing can only nap 100 ms per packet |
| r0.81 | the hold paid at a film's open set to 800 ms, the amount Kodi's audio engine says it holds (every row reads 0.750-0.790 s) | -0.16 .. +0.03 s | the film's beginning in step |
| r0.82 | a landing paid 1900 ms, in the film-open branch | +1.5 .. +2.6 s after a jump, unchanged | a jump is placed in another branch, and that branch caps the amount at 1000 ms |
| r0.83 | the landing's amount paid in the seek branch, on top of the measured difference | -0.1 .. -1.0 s | the right lever, overshooting |
| sweep | KODI_GST_SEEK_HOLD_MS at 2400, 1900, 1400 | -1.0 s, -0.6 s, centred on 0.00 s | the landing's amount on this board is 1400 ms |
| r0.84 | 1400 ms as the default | start: -0.05 .. -0.26 s; five jumps: every row within +-0.5 s; three further percentage jumps (25, 50, 75%): within +-0.6 s | the film and the landing both in step |
| r0.85 | the picture held at the film's first frame until the ear has moved 300 ms, then the schedule placed at the ear | +2.98 s behind the ask, apart -0.32 s over ten passes | the wait works; r0.85 itself paid +1.84 s, its arithmetic counted the latency twice and used the newest packet's place |
| r0.86 | the latency counted once and set to -300 ms, the film's beginning placed at this pipeline's first frame | apart -0.32 s at the open, -0.36 s after a +30 s forward jump | the room's ear and the panel agree within a third of a second |
| r0.87 | that third of a second paid as `g_soundStartMs{300}`, and the placement row saying `this seat's speakers run -300 ms off what its audio engine reports` | apart -0.11 s over ten passes (steady rows +0.20 s); +30 s forward jump +0.09 s over six passes; -20 s backward jump -1.65 s | the opening and a forward jump are in step; a BACKWARD jump leaves the picture 1.65 s ahead, because the sound restarts cold there (its marks came 3.69 s behind the film, against 0.66 s after a forward jump) |
| r0.88 | a backward seek pays 1700 ms more at its placement, read from the stamp origin this pipeline last placed and bounded to what the sound needs (KODI_GST_SEEK_BACK_MS) | to be measured on the seat | the cold restart is the missing amount, not the jump's distance |

What stands down, because it was measured not to do anything. The schedule's own
drift guard: the log shows it moving the sink's schedule +893 ms, then -82 ms, then -65
ms, then refusing at +2840 ms, and the bar answered none of them; it is off by default
(`KODI_GST_SOUND_ANCHOR=1` asks for the placement again, `KODI_GST_SOUND_DRIFT=1` for the
walk). The feeding side's closed loop of 0057: its instrument is the stamp pairing at
the pad, so it reports its target to the millisecond while the panel stands 2.2 s away
(`KODI_GST_PUSH_LOOP=1` asks for it). The guessed cost of restarting the sound: r0.70 and
r0.71 paid 1050 ms, r0.72 "learned" 1050 -> 3114 ms and left the panel frozen for 2.5 s
after the jump and 1.2 s behind for the rest of the film.

The two measured amounts are properties of this board and are stated as such in the
code: `g_soundStartMs{800}` (what Kodi's audio engine holds of film between its bookkeeping
and the speakers, paid where a film's picture is placed) and `g_seekHoldMs{1400}` (the
buffer the sound refills when it opens a film again, paid where a seek's picture is
placed). KODI_GST_SOUND_START_MS and KODI_GST_SEEK_HOLD_MS state other amounts.

The panel stayed paced throughout: `the pad probe saw 44..61 frames in the last second`,
and no `Stillframe detected` row appears in a run. One run froze the film after a jump to
50% (`the sound of the film reached 25.109 s` for its remaining rows, the bar unmoving
for 58 s of wall); three further percentage jumps on the same build did not reproduce it,
so it is recorded as a one-off on a seat whose root partition is 98% full rather than as
a property of this round.


### The room's own ear (the instrument the last three rounds were measured with)

Kodi's own account of the sound is not enough to measure sync with, so the seat was asked
to record itself: `arecord -D pipewire` as weston takes the mix that reaches the speakers,
and `aplay /gamedata/media/click.wav` - a 2 kHz click, 50 ms - played three times into that
same sink at wall moments the rig prints places the recording's axis to within ~30 ms. The
film carries its own marks: `beeps.mp4` is the ruler film's video, whose bar says the film
second mod 15, with its 5 Hz tone replaced by one 1 kHz beep at 5, 20, 35, 50, 65, 80, 95 and
110 s written at BBB's 44.1 kHz stereo AAC, so the file's A/V offset is 0 by construction
and every beep is a film second the room can be asked about. `beeps48.mp4` is the same beeps
at 48 kHz mono MP3, to see whether the seat's audio startup is codec-specific - on r0.84 the
room heard the marks 3.75 s behind the ask for both, and this room's sound runs 2.9-3.0 s
behind the film once the head start is waited for.

Read that way, the constants the codec states are the room's, not Kodi's:

* the film's sound begins 2.9-3.0 s after a film is asked for, and runs at film rate;
* the audio engine's `reached` row stands 0.3 s LATER than those speakers, which is why
  `g_soundLatencyMs` is **-300** and why that row is not usable before its place has run
  300 ms (at a film's open it reads `reached 0.000 s, the audio engine holds 0.023 s` and
  then `reached -0.135 s`, three seconds later);
* the panel's bar, read off screenshots, agrees with the room to 0.1 s at 4x, so the bar
  stays the picture instrument and `pictureMs` stays a schedule prediction.

Two rig faults found this way, worth keeping because they changed what earlier rows meant:
`Player.Seek` needs `value` as an OBJECT and counts seconds RELATIVE (a bare number is
"Invalid type", and `"seconds"` as a top-level parameter is ignored, which lands the film on
0 - a backward seek of the whole film), and a rig's own time parse must not let `"seconds"`
match inside `"milliseconds"`.
