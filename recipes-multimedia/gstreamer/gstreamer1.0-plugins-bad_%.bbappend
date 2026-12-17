# The YouTube HLS segments this seat plays end in zero-payload TS packets that
# advance the continuity counter without reaching tsdemux's payload path.
# tsdemux then treats the next fragment's first packet - the PUSI that starts
# its IDR frame - as a continuity mismatch and drops it, which smears the
# picture until the next fragment. The upstream fix (GStreamer 1.30) adds an
# ignore-continuity-counter property and lets HLS pipelines turn it on. Carry
# that property on 1.28.5; the applications set it on their own tsdemux.
FILESEXTRAPATHS:prepend := "${THISDIR}/${PN}:"
SRC_URI += "file://0001-tsdemux-Add-ignore-continuity-counter-property.patch"
PR = "r1"
