#!/usr/bin/env python3
"""Paste AbiWord's generated plugin lists into configure.ac.

autogen-common.sh writes plugin-list.m4 (bare plugin names) and
plugin-makefiles.m4 (Makefile paths).  configure.ac pulls them in with
m4_include(), one inside m4_define() and one inside AC_CONFIG_FILES().
autoconf 2.72 leaves the second one unexpanded, so the literal text
"m4_include(plugin-makefiles.m4)" ends up in the generated configure and
autoconf's forbidden-pattern check fails the build with

    configure.ac:215: error: possibly undefined macro: m4_include

The files hold plain lists, so paste their contents in place.  Run from
the top of the AbiWord source tree after autogen-common.sh.
"""

import pathlib

here = pathlib.Path.cwd()
configure = (here / "configure.ac").read_text()
plugins = (here / "plugin-list.m4").read_text().strip()
makefiles = (here / "plugin-makefiles.m4").read_text().strip()

configure = configure.replace(
    "m4_define([plugin_list], m4_include([plugin-list.m4]))",
    "m4_define([plugin_list], [%s])" % plugins,
).replace(
    "AC_CONFIG_FILES([m4_include(plugin-makefiles.m4)\n])",
    "AC_CONFIG_FILES([\n%s\n])" % makefiles,
)

for leftover in ("m4_include([plugin-list.m4])",
                 "m4_include(plugin-makefiles.m4)"):
    if leftover in configure:
        raise SystemExit("inline-plugin-lists: could not replace %s" % leftover)

(here / "configure.ac").write_text(configure)
