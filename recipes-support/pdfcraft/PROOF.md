# PdfCraft 0.23.1 - numbers for this recipe

Detail file for `recipes-support/pdfcraft/pdfcraft_git.bb`, built `r0.0`
for its command-line half and `r0.1` for the CLI/window split; both rounds
are measured here, and the last section is the window's.

## The pin, the licence, and one syntax lesson

Pinned to `63e484838dbfcf5af5aee11b5d12344f4d859684` on `main`, `PV = "0.23.1"`
(read out of the workspace manifest, not guessed). Upstream's own licence line
says `license = "MIT OR Apache-2.0"`, and this tree's parser refuses the word:

    License "MIT OR Apache-2.0" is not a valid SPDX expression
    license names must be separated by the following characters to indicate
    the license selection: &|()

so the recipe writes `LICENSE = "MIT | Apache-2.0"`, and all three of the files
upstream ships are checksummed rather than one of them waved away:

    LICENSE-MIT      f741c3dfcac54f17761f58838844e1bd
    LICENSE-APACHE   2ee41112a44fe7014dce33e26468ba93
    NOTICE           0e172b38d04d915519e3ffc1bb5ea70b

There is no `S =` line: this tree now sets `S` itself, and writing it was a
hard error - "Recipes that set S = "${WORKDIR}/git" or S = "${UNPACKDIR}/git"
should remove that assignment, as S set by bitbake.conf in oe-core now works".
`B = "${UNPACKDIR}/target"` is where cargo is told to put its output.

## Which Rust, and why not the two obvious ones

The workspace manifest says `rust-version = "1.95"` and `edition = 2024`.
Two candidates failed before a working one was found:

- `meta-rust-bin`'s `cargo_bin` class - the pattern this recipe imitates -
  resolves to `cargo-bin-cross_1.98.1`, whose `rust-bin-cross_1.98.0` download
  this host answered **404** for.
- this stack's own `cargo` is **1.75**, which stops with *"this cargo version
  cannot compile edition 2024"*.

So the build uses the `rust-1.95.0-host.bb` this layer carries under
`recipes-devtools/rust/`: it stages official rustc 1.95.0, cargo 1.95.0 and
`rust-std` for both `x86_64-unknown-linux-gnu` (the build host, so build scripts
and proc macros compile) and `aarch64-unknown-linux-gnu` (the seat) into
`${TMPDIR}/rust-1.95.0-host`, and installs nothing into a sysroot, which is
why `do_configure[depends]` and `do_compile[depends]` name its `do_install`
and `PATH` starts at it.

One host-side detail the class does not cover: rustc asks for a linker literally
named `cc`, and this task's `PATH` ends at `tmp/hosttools`, which carries
`gcc` and no `cc` (`BUILD_CC = "gcc"` in this configuration). The recipe writes
one `${WRAPPER_DIR}/cc` that calls `${BUILD_CC}` with `${BUILD_LDFLAGS}` and
prepends that directory to the `PATH`.

## The fetch, then an offline compile

`do_configure` runs `cargo fetch --locked --manifest-path ${S}/Cargo.toml` and
carries `do_configure[network] = "1"` - the same shape `litecord_git.bb` uses
here - so the whole dependency closure lands in `${CARGO_HOME}` while the
network is allowed. `do_compile` then runs with `--locked --offline`:

    cargo build --release --locked --offline --target aarch64-unknown-linux-gnu -p pdfcraft-cli

Measured in that run's log: **489** crates compiled, `Finished` release profile
in **27m 37s**, and **4** cargo notices of the form

    warning: patch `egui_inspection v0.37.0 (...)` was not used in the crate graph

which follow from building only the CLI: those `[patch.crates-io]` entries in
upstream's manifest serve its GUI app and the web target. They are notices,
not failures, and the lock file resolves.

The workspace's `[profile.release]` is `lto = "thin"`, `codegen-units = 4`
(Cargo.toml:188, upstream's comment there: "Give LLVM room to compile in
parallel without dropping ThinLTO" - a developer's trade). A seat pays for one
binary once, so this recipe overrides both keys from the environment instead of
touching the manifest. Both configurations were built and measured here:

| Profile | deb | installed binary |
| --- | --- | --- |
| upstream `lto = thin`, `codegen-units = 4` | 18 296 912 | 63 673 544 |
| `CARGO_PROFILE_RELEASE_LTO = true`, `codegen-units = 1` | 16 970 380 | 53 820 680 |

The installed binary is the one in the table's second row, and the seat's
rootfs afterwards: 4.2 G total, 3.0 G used, **965 M** free, 76 % used -
worth knowing before the next app is added. `pdfcraft-dbg` is 1 014 180,
`pdfcraft-dev` 1 456.

## The one patch, and the QA error it fixes

`Models::search_dirs` in `crates/ocr/src/ocrs.rs` pushes
`env!("CARGO_MANIFEST_DIR")` joined with `../../assets/models`, which compiles
the directory this host unpacked the source into straight into the binary:

    QA Issue: File /usr/bin/pdfcraft-cli in package pdfcraft contains
    reference to TMPDIR [buildpaths]

`0001-leave-the-build-tree-out-of-the-model-search-path.patch` deletes that
one line. Nothing is lost: `dirs_beside_exe` already adds
`<exe dir>/../share/pdfcraft/models`, which is where upstream's own
`packaging/linux/package.sh` stages the models (`stage_models
"$STAGE/usr/share/pdfcraft/models"`, its comment reading "the app finds them
at <bin>/../share/pdfcraft/models"), and `PDFCRAFT_MODELS` still covers any
other place a user keeps them. The patch carries
`Upstream-Status: Inappropriate [packaging: ...]` - upstream is right about a
checkout it runs from; this recipe ships a binary at `/usr/bin` instead.

On the installed file: counting occurrences of the build host's own home path inside `/usr/bin/pdfcraft-cli` answers
**0**, and `do_package_qa` passes with no issue left to explain.

## The CLI half, and what it leaves out

`-p pdfcraft-cli` builds upstream's `apps/pdfcraft-cli` and `do_install`
packages its one binary as `/usr/bin/pdfcraft-cli` (53 820 680 at that
round): `dpkg -L pdfcraft` lists **4** paths, the three parents and that file.
The other binary that same cargo workspace builds - `apps/pdfcraft`, the
eframe/wgpu window - was left out of that round, and that omission is what
made the CLI's own `ui` subcommand useless rather than merely idle: its help
says it drives "a running app started with `--control PORT`". The section
at the end of this file is the round that builds and packages it. Not fetched
in either round: the OCR models, which `cargo xtask models` pulls over the
network; the recipe never runs it.

## The round on the panel, with the packaged binary

`/usr/bin/pdfcraft-cli --version` answers `pdfcraft-cli 0.23.1`. Inputs and
outputs, measured in `/home/weston/proof`:

    form.pdf                  1 744  md5 a80e017de3c09cd341e60f56f31cd1ff
    text form.pdf                     1 byte (a form with no text layer)
    info  form.pdf                    {"acroform_fields": 5, "fields": 5,
                                        "pages": 1, "pdf_version": "1.7"}
    render written.pdf --dpi 150      625x834 px in 14 ms -> 27 582  md5 d95b9d0dd…
    edit --rotate 1:90 --title --author  2 139
    combine                             1 263
    extract --pages 2                   1 050
    split --every 1                     1 035 + 1 050 in final-split/
    check                                checked 5 files: {"ok": 5}
    audit                                {"count": 0, "findings": []}
    tools                                369 849 bytes of JSON on stdout,
                                         0 bytes on stderr

`run --script steps.json --root … --report` drives the same suite's automation
tools from a JSON script: `doc_open` then `page_add_text` then `doc_save`,
which produced `written.pdf` (1 483, md5 `d4f5b4d35f0cc6802d57205ff1f128da`)
whose text the CLI then read back as the two lines that were added
("PdfCraft on the Watermelon Wine seat" / "measured, not assumed"), and
`render` of that file is the 27 582-byte PNG above. That PNG is also what
GIMP was asked to display for the GIMP round.

The one command in the battery that fails, and how clearly:

    $ pdfcraft-cli batch form.pdf --steps ocr …
    "error": "ocr: the text recognition models are not installed
              (reinstall PdfCraft, or set PDFCRAFT_MODELS to the folder that holds them)"
    batch_rc=1

That is the models gap above, reported by the program rather than assumed by
this file.

## Signing, end to end

A self-signed identity was made on the build host -
`openssl req -x509 -newkey rsa:2048` plus `openssl pkcs12 -export` - giving
`seat-id.p12` (2 563 B), copied to the seat, and used by the packaged binary
through the same `run --script` path (`doc_open`, then `sign_document` with
`page`/`rect`). `seat-signed.pdf` is 21 660 B, md5 `7a7518404b352ecd2dbe4c771e3dad00`,
and the tool's own report names the signature:

    algorithm  RSA 2048-bit with SHA-256      sub_filter  ETSI.CAdES.detached
    field      Signature1   revision 3   visible  true   page 1
    "This document has not been modified since this signature was applied."
    status     unknown   all_valid  false

`status: unknown` with `modification: none` is the honest reading: the bytes
verify as unmodified since signing, and the signer is unknown because this
self-signed certificate is in nobody's trust list - the tool says so in
words in the same JSON. `sign_list` then finds `count: 1, signed: 1`, and
`render` of the signed page is 834x625 px in 18 ms, 27 792 B.

## What the CLI round does not prove

- The PDF viewer window: that round builds no `apps/pdfcraft`, so there were
  no page thumbnails, no pan/zoom, no live `ui` channel - the CLI was the whole
  installed surface then, and the last section of this file is the round that
  packages the window.
- OCR: no models, and the failure is quoted above.
- `audit` found nothing to report on the two files tried, and no file with a
  faux redaction was constructed for it, so its detection path is unexercised.
- The deb moved to the seat by `scp`, md5 `00fc5ddb4d4bdfa486c7018e299ef868`
  checked at all three ends; one earlier attempt that piped it between hosts
  through a shell arrived truncated, and `dpkg` then said `data.tar: lzma error:
  compressed data is corrupt`. The same message turns up again in the last
  section below, where it is *not* truncation - which is what the md5 quoted
  in each case tells apart.
## The window half, and what a Vivante board does with it

`PKGR = "r0.1"` split the program into two packages: `pdfcraft` keeps the
command-line half described above, `pdfcraft-gui` carries `/usr/bin/pdfcraft`
and the desktop entry. Both halves come from one cargo build; the window binary
is 179 417 616 B against the CLI's 64 626 840 B, because it links the whole
`eframe`/`wgpu` front end, and its deb is 45 337 404 B against the CLI's
18 495 448 B; `-dbg` 8 374 896 B and `-dev` 1 592 B are built as well and
stay uninstalled on the seat.

Three things had to be fixed in the recipe before that package would build at
all, each in its own comment below:

    28 installed and not shipped files. [installed-vs-shipped]

upstream's `packaging/linux/icons/hicolor` tree was installed but never named
in `FILES:${PN}-gui`, and `FILES` cannot glob it in `do_install`'s place;

    Exception: KeyError: 'getpwuid(): uid not found: 1000'
    Path %s is owned by uid %d, gid %d...

`oe/sstatesig.py:660` asking that question about a file `cp -a` had copied along
with the build user's uid, which exists on the build host and in no passwd
database in the world this package would be installed on - so the icons are
copied with plain `cp -R` and then `chmod -R a=rX,u+w`;

    QA Issue: pdfcraft-gui: contains desktop file with key 'MimeType'
    but does not inhert mime-xdg

which `inherit mime-xdg` answers, and the seat confirms it: after `dpkg -i`
the postinst's `update-desktop-database` wrote `/usr/share/applications/
mimeinfo.cache` with `application/pdf=ai.storyteller.pdfcraft.desktop` in it.

### One number that is not the recipe's fault

This board's `dpkg 1.23.7` cannot unpack the window package's xz payload:

    member 'data.tar': lzma error: compressed data is corrupt

always at exactly 25 133 056 output bytes. The deb on the board is byte-identical
to the one in `DEBDIR` (`md5sum` matches on both sides), and the same file
unpacks without a word on the build host under `dpkg-deb 1.22.6`; the payload
tar of the repacked pair is identical on both sides too. This is the seat's
own unpacker hitting its limit, not a corrupt package, and the seat-side
workaround is to rebuild the same tree with `dpkg-deb --build -Zgzip
--uniform-compression` under `fakeroot`: 73 375 988 B of gzip instead of
45 337 404 B of xz, which that dpkg reads happily. **No recipe change**: the
shipped package keeps the tree's default xz compression.

### The window, run twice on the seat, and the choice it came down to

Left as upstream writes it, the window picks `wgpu` and this board does have
an adapter for it:

    pdfcraft: renderer: wgpu; adapter: VeriSilicon  (IntegratedGpu, Vulkan); max_texture_dimension_2d: 8192

it prints its startup timings to `+2989 ms: first UI pass finished`, and
about a second and a half later the shell says `Segmentation fault`, exit
139, with no Rust panic and no output at all from `RUST_BACKTRACE=full`;
`systemd` keeps a ~7 M core per attempt in `/var/lib/systemd/coredump`, and
gdb on the host reading that core with this build's own binary resolves no
frame worth reporting, so what dies is inside the driver rather than in the
program's code. wgpu's own first words about this adapter were its downlevel
list:

    Missing downlevel flags: DownlevelFlags(MULTISAMPLED_SHADING | WEBGPU_TEXTURE_FORMAT_SUPPORT | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | SURFACE_VIEW_FORMATS)

With `PDFCRAFT_RENDERER=gl` - upstream's own second half, the OpenGL path
its `main.rs` comment reserves for an old or unusual driver - the same
window starts, stays up for as long as it is asked for (exit 124 under
`timeout 20`, i.e. stopped by the timer and not by itself), reaches
`+733 ms: first UI pass finished`, and answers its control channel with
real state: `"doc": 1, "page": 1, "layout": "TwoUp"`, then
`{"focused": true, "opened": "/home/weston/proof/form.pdf"}` for the open
call, `{"quitting": true}` and exit 0 for `quit`, with no core written at
all. It reports the one thing this stack cannot give it, once, and honestly:

    eframe::native::glow_integration: Failed to create context using context attributes
    ContextAttributes { ... raw_window_handle: Some(Wayland(WaylandWindowHandle { surface: 0x... })) }
    due to error: [300c] one or more argument values are invalid

which is the Vivante EGL refusing a desktop-GL context - weston's own log
line for this board reads `EGL client APIs: OpenGL_ES OpenVG`. What the
compositor itself sees of that window is measured rather than assumed: against
the bare desktop a 1440x920 rectangle appears whose colours are `42.60%` pure
white and `36.20%` the light panel colour egui draws pages on, so a window and a
page-sized block do reach the screen.

Whether the page's *content* is drawn was then settled with the app's own zoom
rather than with a guess. `crates/ui-egui/src/control/requests.rs` takes `ui.set`
as `key=` and `value=`, and `ui.commands` names `view.zoom.actual_size`,
`view.zoom.in`, `view.zoom.out`, `view.fit_one_page` and `page.scale`. One window,
one document - a page carrying a single 150 pt glyph, written through the CLI's
`page_add_text` - and only the zoom changing, with dark pixels counted inside the
1613x920 rectangle the compositor reports as changed:

    zoom=60                near-black   0.324%   (the chrome alone)
    zoom=200               near-black   3.005%   41.4% of the window changed
    zoom=600               near-black  10.724%   43.9% changed
    view.zoom.actual_size            0.783%      56.9% changed
    view.zoom.in twice                 6.425%    54.1% changed

The ink scales with the zoom the way a glyph 9.7x larger would, so the page
content is drawn. What this half still cannot do is hand a frame to its own
capture: `ui screenshot` answers in its own words

    pdfcraft-cli: screenshot 1 timed out: no frame was presented within 8 s

and that, not the drawing, is the limit the GL wall leaves behind.

An earlier version of this file claimed the opposite - that "the widgets, the
document and the page list are there and the page's *pixels* are not". That
sentence was written from the `[300c]` warning alone, before a single screenshot
had been measured, and it is wrong: the page is painted.

`do_install` writes that renderer choice into the packaged desktop entry,
which is where a launcher reads such a thing and where the desktop-file
spec puts it:

    Exec=pdfcraft %U
    Environment=PDFCRAFT_RENDERER=gl

so starting the app the way a desktop entry says to gets the alive half
instead of the segfaulting one. Measured that way, on the seat, with
nothing but the entry's own `Environment=` line in the environment:
`renderer: OpenGL (glow)`, `+733 ms: first UI pass finished`, exit 124 from
the timer.

### The wgpu knobs were tried, and none of them is a way through

`main.rs` around line 990 ranks the adapters itself - it even asks the Wayland
compositor which GPU it draws with, in `apps/pdfcraft/src/compositor_gpu.rs` -
and skips that whole block when `WGPU_POWER_PREF` is set, so the environment the
program reads was tried rather than reasoned about. Four runs on the seat, all
ending in the same place:

    WGPU_BACKEND unset      adapter: VeriSilicon (IntegratedGpu, Vulkan), 1 UI pass, dumped core
    WGPU_BACKEND=vulkan     same
    WGPU_POWER_PREF=high    same
    both together           same

wgpu's own first words about that adapter are the downlevel list quoted above,
and the capability dump the vendor ships on the board, `VP_VULKANINFO_VeriSilicon__6_4_21.json`,
explains that list: it carries `"fullDrawIndexUint32": false`,
`"shaderStorageImageMultisample": false` and `"variableMultisampleRate": false`,
which is the flag set wgpu says is missing. The segment itself is still unexplained
- it is not a Rust panic, and no flag in that list moves it.

### The wrapper, so a bare `pdfcraft` means the half that stays alive

A desktop entry is not the only thing that starts this app, and the person at the
keyboard types one word, so `/usr/bin/pdfcraft` became a `/bin/sh` wrapper
(`PKGR = "r0.2"`) and the 179 417 616-byte program moved to
`/usr/libexec/pdfcraft/pdfcraft`, where the packaging convention keeps a binary
nobody types by hand. `FILES:${PN}-gui` gained `${libexecdir}/pdfcraft` and
`FILES:${PN}-dbg` gained `${libexecdir}/pdfcraft/.debug` - the second line is
the installed-vs-shipped error this recipe already met once over the icon tree.

The wrapper sets one thing and fills in three:

    PDFCRAFT_RENDERER=gl                       unless the caller named a renderer
    XDG_RUNTIME_DIR, DBUS_SESSION_BUS_ADDRESS  from the running weston's own environ
    WAYLAND_DISPLAY                            from the socket in that directory

The last line exists because weston's own environment carries no `WAYLAND_DISPLAY`
at all. Read as the user weston runs as, `/proc/<weston pid>/environ` gives

    DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/1000/bus
    XDG_RUNTIME_DIR=/home/weston

and nothing else relevant: weston hands the display name to its children rather
than holding it, so the honest source is the socket sitting in that directory,
`/home/weston/wayland-1`, with `wayland-1.lock` beside it, which the pattern used
refuses. That file is `-r-------- weston weston`: readable by the user weston runs
as, which on this seat is the user the window belongs to, and empty for root.

Measured with the wrapper put in place by hand, before the package arrived, as
user weston over ssh with `WAYLAND_DISPLAY`, `XDG_RUNTIME_DIR`,
`DBUS_SESSION_BUS_ADDRESS` and `PDFCRAFT_RENDERER` all removed: `command -v pdfcraft`
resolves to `/bin/pdfcraft` (this rootfs has `/bin` as a symlink onto `/usr/bin`
and has no `/usr/local/bin` at all, which is why the first attempt at this had
`mkdir -p /usr/local/bin` added to it), the log says `renderer: OpenGL (glow)`
then `+765 ms: first UI pass finished`, the process is alive at 11 s with
`VmRSS: 138712 kB`, and the shell reports `exit=143` - the TERM sent to stop it,
not a crash. `timeout 12 sh -x` over the same bare environment shows the wrapper's
assignments before its `exec` line, and `PDFCRAFT_RENDERER=wgpu` still reaches the
other half, since the wrapper only fills names the caller left alone.

### The r0.2 package on the board, measured

`bitbake pdfcraft` for the wrapper recipe came back `rc=0` with no `ERROR` and
no `QA Issue` line at all, and produced

    pdfcraft-gui_0.23.1-r0.2_arm64.deb   45 334 032 B
    pdfcraft_0.23.1-r0.2_arm64.deb       18 495 444 B
    pdfcraft-dbg_0.23.1-r0.2_arm64.deb    8 340 828 B
    pdfcraft-dev_0.23.1-r0.2_arm64.deb        1 592 B

with the GUI package's own file list showing exactly the two names the wrapper
story needs: `./usr/bin/pdfcraft` at 2 252 B and `./usr/libexec/pdfcraft/pdfcraft`
at 179 417 616 B, and `dpkg-deb -I` listing `Depends: desktop-file-utils, libc6,
libgcc1` - no GL dependency entered, which is what the `--without-opengl` half
of that file's argument is about.

Installed over the tree where the same wrapper had been placed by hand:
`dpkg -i` both packages, `Unpacking pdfcraft-gui (0.23.1-r0.2) over
(0.23.1-r0.1)`, `Setting up` both, `dpkg -l` now showing `0.23.1-r0.2` for both,
`dpkg --audit` silent, and the files on disk

    /usr/bin/pdfcraft                     2 252 B  root root
    /usr/libexec/pdfcraft/pdfcraft    179 417 616 B  root root
    /usr/bin/pdfcraft-cli              64 626 840 B  root root

with the installed wrapper's own last line being `exec "/usr/libexec/pdfcraft/pdfcraft" "$@"`
and its md5 `0209e4e66363ee2f`, against the hand-placed file's `8f2ccd761683928e`
(2 244 B): the packaged one carries the comment block, so they differ, and after
this install the board matches the package instead of the hand edit.

Then a bare run as user weston with `WAYLAND_DISPLAY`, `XDG_RUNTIME_DIR`,
`DBUS_SESSION_BUS_ADDRESS` and `PDFCRAFT_RENDERER` removed from the environment:
`command -v pdfcraft` resolves to `/bin/pdfcraft`, the log says `renderer: OpenGL
(glow)` and `+791 ms: first UI pass finished`, the process is alive at 11 s at
`VmRSS: 154184 kB`, and `grep -ci Segmentation` on its log answers `0`. In a
second block taken with the compositor, the desktop with that window up is
`ea4ae4e8e3bfe24b` and with it closed, in the same run, `95cd7a2c5493912c` -
the picture changes when the window is there and comes back when it is not.

### One wart of the seat-side repack, and how it was closed

The board's `dpkg 1.23.7` still cannot read this package's xz payload, so
`dpkg-deb -x` plus `dpkg-deb --build -Zgzip` on the build host remains the
transfer route (73 377 976 B and 28 270 020 B rather than 45 334 032 B and
18 495 444 B). That round trip used to carry the build host's own numeric owner:
the installed files came out `weston weston`, because uid 1000 is weston on the
board. Wrapping the repack in `fakeroot` - `fakeroot sh -c "chown -R 0:0 …;
dpkg-deb --build -Zgzip …"`, `/usr/bin/fakeroot` is on the build host - makes the
payload `root/root` again, and the second install shows `root root` on all three
files. Nothing in the recipe changes for this: the recipe's own `.deb` has always
been `root/root`.

### The weight this half costs the image

Both packages installed with `dpkg -i`, rc 0, `install ok installed` for
`pdfcraft 0.23.1-r0.1` and `pdfcraft-gui 0.23.1-r0.1`, `dpkg --audit` silent.
The rootfs went from `935M free (92%)` before the window binary to

    /dev/disk/by-partuuid/...  4.2G  3.3G  633M  85% /

after it. Re-measured after the r0.2 install, with the rest of this layer's
applications also on the board, the same rootfs reports

    /dev/disk/by-partuuid/...  4.2G  3.4G  604M  85% /

and that is the number the note in this layer's outer README quotes: `pdfcraft-gui`
is the largest thing this layer carries, and the image stays out of it.
