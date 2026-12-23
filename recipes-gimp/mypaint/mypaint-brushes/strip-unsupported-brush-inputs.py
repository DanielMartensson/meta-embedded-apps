#!/usr/bin/env python3
"""Drop brush inputs that the linked libmypaint cannot evaluate.

GIMP 3.x reads the MyPaint brush presets out of mypaint-data/2.0/brushes
while it starts up.  Twelve of those presets modulate their settings through
the inputs "surfacemap_x" and "surfacemap_y", which belong to the surface-map
feature that only exists in the unfinished libmypaint 2.x series.  The 1.6.1
release GIMP builds against - the last one of the 1.x line - has no such inputs:
it reports each occurrence and then ignores it, which prints

    Warning: Unknown input_id: -1 for input: surfacemap_x

twelve times on every start of GIMP.  Removing the two entries from the
installed presets leaves the brushes exactly as they already behave and keeps
the log clean.

Usage: strip-unsupported-brush-inputs.py DIRECTORY
"""

import json
import os
import sys

UNSUPPORTED_INPUTS = ("surfacemap_x", "surfacemap_y")


def drop_unsupported (node):
    removed = 0
    if isinstance (node, dict):
        for key, value in list (node.items ()):
            if key in UNSUPPORTED_INPUTS:
                del node[key]
                removed = removed + 1
            else:
                removed = removed + drop_unsupported (value)
    elif isinstance (node, list):
        for value in node:
            removed = removed + drop_unsupported (value)
    return removed


def main ():
    if len (sys.argv) != 2:
        sys.exit (__doc__)

    stripped = 0
    inputs = 0

    for root, directories, filenames in os.walk (sys.argv[1]):
        for name in filenames:
            if not name.endswith (".myb"):
                continue
            path = os.path.join (root, name)
            with open (path, encoding = "utf-8") as handle:
                data = json.load (handle)
            removed = drop_unsupported (data)
            if removed == 0:
                continue
            with open (path, "w", encoding = "utf-8") as handle:
                json.dump (data, handle, indent = 4, ensure_ascii = False)
                handle.write ("\n")
            stripped = stripped + 1
            inputs = inputs + removed

    print ("stripped %d unsupported brush inputs from %d presets" % (inputs, stripped))


main ()
