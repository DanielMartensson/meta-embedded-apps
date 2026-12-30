# MyPaint brush presets: the record

Detail file for the mypaint-brushes bbappend under `recipes-gimp/mypaint/`.
Asked of the seat (`stm32mp25`) and of the upstream sources on the build host.

## Who reads these files, and when

GIMP resolves the preset directory from the `mypaint-brushes` package in
`meson.build` and then walks `<prefix>/share/mypaint-data/<version>/brushes`
while it starts up. `strace -f -e openat` over a headless start lists every
`.myb` and its `_prev.png` thumbnail, plus the `.hidden` marker in each group
directory.

## The warning, and where it comes from

Every start, GUI or batch, printed warnings about an unknown `input_id` for
`surfacemap_x` and `surfacemap_y`. They are printed by libmypaint at `mypaint-brush.c` (`fprintf(stderr, ...)`).
The library cannot know those inputs: the surface map only exists in the
newer libmypaint line, which never got a release, and GIMP still asks for the
older API (`libmypaint_minver`). The older branch has no surface map even at
its tip - a grep for `surfacemap` finds none - so the library side has nothing
to fix.

Some of the presets, all in the Dieterle group, carry those inputs
(`surfacemap_x` and `surfacemap_y`), and libmypaint reports each one and then
ignores it: the modulation curves were never read.

## After the strip

The install task reports that it stripped the unsupported brush inputs from
the presets, and the installed tree has none left: a `grep` for `surfacemap`
under the brush directory, for example on `Dieterle/Blender.myb`, finds
nothing.

A headless start of GIMP then prints no `Warning:` line at all, which is the
difference between the before and after logs of the GIMP round:
`recipes-gimp/gimp/PROOF.md`. Preset files that carry nothing unsupported are
left unchanged; the changed ones keep every other key and value, and the
JSON still parses (checked with `json.load` over a copy of `Blender.myb`).
