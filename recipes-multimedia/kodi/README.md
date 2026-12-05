# kodi - what this recipe is, and how the seat runs it

Built and installed on the seat as `kodi` (the package name `kodi-addons-youtube`
Depends on). This is the Kodi that is on screen: the media centre behind the film,
the one whose `playercorefactory.xml` rule execs the panel app
(`/usr/bin/kodi-gst-player`, built by `kodi-gst-player.bb` beside this file), and what decodes
the film on the VPU. Kodi's own FFmpeg stays a build and fallback detail; no film
played through this wiring reaches it - measured on the seat, while a film played,
the app's `/proc/<pid>/fd` list held `/dev/video5` and `kodi.bin`'s held none.

## Start it fullscreen, which is what takes the window bar away

    systemd-run --user --unit=kodi-gst --collect \
        --setenv=HOME=/home/weston --setenv=XDG_RUNTIME_DIR=/home/weston \
        --setenv=WAYLAND_DISPLAY=wayland-1 \
        /usr/bin/kodi --standalone -fs

`-fs` is Kodi's own flag (`-fs  Runs Kodi in full screen` in `kodi --help`). Kodi
draws its own decorations - a title bar carrying maximize, minimize and close, plus
border bands - and refuses them in the fullscreen class. Patch 0023 of this chain
used to overrule that, which is why the bar was there at all; patch 0033
(`0033-let-a-fullscreen-kodi-have-no-title-bar-and-its-border.patch`) puts the
fullscreen answer back. A windowed Kodi - without `-fs` - still gets the bar, as
upstream intends.

Closing things, since the bar is gone: **ESC** on the seat's keyboard closes the
film (measured by hand on the seat's own Dell keyboard), the panel app draws its
own **X** for the same thing, and Kodi itself is stopped with
`systemctl --user stop kodi-gst`.

## Install on the seat

The seat can hold a `kodi-ffmpeg` package from the old name. Remove it first, then
install this one, keeping the userdata (`/home/weston/.kodi`) untouched:

    dpkg -r kodi-ffmpeg
    dpkg -i kodi_21.3+git0+a3a448d26b-r0.86_arm64.deb
    kodi --version

The archived GStreamer-codec Kodi (58 patches, the one that made Kodi decode
films itself) is not built by this layer any more: it lives at
`~/scratch/archive-kodi-gstreamer-r088/kodi` and in git history.

Numbers for the bar and for who decodes what live in `PROOF.md` beside this file.
