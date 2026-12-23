# MyPaint brush presets - numbers for this recipe

Detail file for `recipes-gimp/mypaint/mypaint-brushes_%.bbappend`. Asked of the
seat (`stm32mp25`) and of the upstream sources on the build host.

## Who reads these files, and when

GIMP 3.x resolves the preset directory from the `mypaint-brushes-2.0` package
(`meson.build:537  mypaint_brushes = dependency('mypaint-brushes-2.0')`, and
the directory is then `<prefix>/share/mypaint-data/2.0/brushes`) and walks it
while it starts up. `strace -f -e openat` over a headless start lists 408
paths under that tree - every `.myb` and its `_prev.png` thumbnail, and the
`.hidden` marker in each group directory.

## The warning, and where it comes from

Every start, GUI or batch, printed twelve lines:

    Warning: Unknown input_id: -1 for input: surfacemap_x

They are printed by libmypaint 1.6.1, at `mypaint-brush.c:1604`:

    fprintf(stderr, "Warning: Unknown input_id: %d for input: %s\n", ...)

The library cannot know those inputs: the surface map only exists in the
libmypaint 2.x line, which never got a release, and GIMP still asks for the
1.x API (`meson.build:535  libmypaint_minver = '1.5.0'`). The v1 branch has
no surface map even at its tip - `grep -c surfacemap mypaint-brush.c` is 0 at
`3c87955`, the branch head - so the library side has nothing to fix.

Twelve of the 2.0.2 presets carry those inputs, 24 entries in all
(`surfacemap_x` and `surfacemap_y`, always in the Dieterle group), and libmypaint
reports each one and then ignores it: the modulation curves were never read.

## After the strip

The install task prints its own count:

    stripped 24 unsupported brush inputs from 12 presets

and the installed tree answers

    grep -c surfacemap /usr/share/mypaint-data/2.0/brushes/Dieterle/Blender.myb
    0

A headless start of GIMP then prints no `Warning:` line at all, which is the
difference between the before and after logs of the GIMP round:
`recipes-gimp/gimp/PROOF.md`. Preset files that carry nothing unsupported are
left byte-identical; the 12 changed ones keep every other key and value, and
the JSON still parses (checked with `json.load` over a copy of `Blender.myb`,
20 787 B before, 19 938 B after).
