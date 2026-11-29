# This seat has no X11 in its DISTRO_FEATURES, and oe-core gates this recipe
# on it: bitbake answers "xorgproto was skipped: missing required distro feature
# 'x11'". Litecord's last link step asks for that one library and nothing
# else X11-shaped - `rust-lld: error: unable to find library -lxcb` - because
# the `backend-winit` feature of `slint` turns on the `x11` feature of its
# winit back end, and that half of the feature set cannot be switched off from
# Litecord's manifest without giving up slint's defaults with it. Carrying the
# library is cheaper than disabling the renderer: the code that would call it
# is not the code weston is on, and this seat's window arrives over the
# compositor by wayland. The other X11 library the link once asked for, -lxdo,
# is gone for a different reason: it belongs to the system-tray icon (tray-icon
# -> muda -> libxdo -> x11) and patch 0002 removes that.
#
# The gate is opened for this recipe and nothing else: x11 stays out of
# DISTRO_FEATURES itself, and no X server or X11 window manager enters the
# image. It has to sit in a .bbappend - a :pn- override in another recipe's
# file, or in this layer's conf, was tried and did not move the gate, which
# `bitbake -e xorgproto` confirmed while it still answered "skipped".
REQUIRED_DISTRO_FEATURES = ""
