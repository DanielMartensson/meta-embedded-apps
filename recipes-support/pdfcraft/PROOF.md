# PdfCraft: the record

## What it is, and how it is built

Detail file for the PdfCraft recipe under `recipes-support/pdfcraft/`. The recipe
builds the command-line tool first and later adds the window as a second package,
`pdfcraft-gui`. Both halves come from the same Rust workspace.

Upstream is pinned to `main`. Its licence line is `MIT OR Apache-2.0`, which this
tree's SPDX parser refuses, so the recipe writes `LICENSE = "MIT | Apache-2.0"`
and checksums all three licence files upstream ships (`LICENSE-MIT`,
`LICENSE-APACHE`, `NOTICE`). There is no `S =` line: this tree now sets `S`
itself, and setting it is a hard error. `B = "${UNPACKDIR}/target"` is where
cargo is told to put its output.

The workspace asks for a newer Rust edition than the stack's cargo can compile,
and the `meta-rust-bin` cargo class points at a toolchain download this host could
not fetch. The recipe therefore uses the host Rust recipe this layer carries
under `recipes-devtools/rust/`. It stages the official toolchain, with standard
libraries for both the build host (for build scripts and proc macros) and the
board, into the build temporary directory and installs nothing into a sysroot.
The recipe orders that install before configure and compile and starts `PATH`
with it. One host detail needed a fix: rustc asks for a linker named `cc`, while
the host tools carry `gcc` and no `cc`, so the recipe writes a `${WRAPPER_DIR}/cc`
wrapper that calls `${BUILD_CC}` with `${BUILD_LDFLAGS}` and prepends it to
`PATH`.

## The fetch, then an offline compile

`do_configure` runs `cargo fetch --locked --manifest-path ${S}/Cargo.toml` with
network access enabled, so the dependencies land in `${CARGO_HOME}`.
`do_compile` then runs offline:

```sh
cargo build --release --locked --offline --target aarch64-unknown-linux-gnu -p pdfcraft-cli
```

Cargo gives notices about `[patch.crates-io]` entries that serve the GUI and web
targets and are unused when only the CLI is built; they are notices, not
failures. The workspace release profile uses thin LTO and parallel codegen
units; the recipe overrides both through the environment
(`CARGO_PROFILE_RELEASE_LTO` and `CARGO_PROFILE_RELEASE_CODEGEN_UNITS`) without
touching the manifest. `pdfcraft-gui` stays out of this layer's image.

## The one patch, and the QA error it fixes

Upstream's `Models::search_dirs` in `crates/ocr/src/ocrs.rs` embeds
`CARGO_MANIFEST_DIR` as the model search path, which leaves the build host's
unpack directory inside the binary and trips the `buildpaths` QA check. The
recipe carries a patch that drops that line. Nothing is lost: `dirs_beside_exe`
already adds `<exe dir>/../share/pdfcraft/models`, where upstream's own
`packaging/linux/package.sh` stages the models, and `PDFCRAFT_MODELS` still
covers any other location. The patch is marked
`Upstream-Status: Inappropriate [packaging: ...]`, and packaging QA passes.

## The CLI half

`-p pdfcraft-cli` builds upstream's `apps/pdfcraft-cli` and installs one binary
at `/usr/bin/pdfcraft-cli`. The other binary in the workspace,
`apps/pdfcraft`, is the eframe/wgpu window; it is packaged separately as
`pdfcraft-gui`. Without that window installed, the CLI's `ui` subcommand has
nothing to drive: its help says it controls a running app started with
`--control`. The OCR models are not fetched in either package: `cargo xtask
models` pulls them over the network and the recipe never runs it.

On the seat the packaged CLI handled a sample form: `info`, `render`, `edit
--rotate`, `combine`, `extract`, `split`, `check`, `audit` and `tools` all
worked. `text` returned nothing because the form had no text layer. `run
--script` with `doc_open`, `page_add_text` and `doc_save` produced a PDF whose
added text read back correctly, and rendering it worked. The one failing command
was OCR through `batch --steps ocr`, which reported that the text recognition
models are not installed and pointed at reinstalling PdfCraft or setting
`PDFCRAFT_MODELS`.

## Signing, end to end

A self-signed identity was made on the build host with `openssl req -x509` and
`openssl pkcs12 -export`, copied to the seat as `seat-id.p12`, and used through
the same `run --script` path (`doc_open`, then `sign_document` with `page` and
`rect`). The resulting PDF verified as unmodified since signing; the tool's own
report named a visible signature field using a detached CAdES signature, with
`status: unknown` and `all_valid: false` because a self-signed certificate is
in nobody's trust list. `sign_list` then found the signature, and rendering the
signed page worked.

## What the CLI round does not prove

- The viewer window: that round built no `apps/pdfcraft`, so there were no page
  thumbnails, no pan/zoom and no live `ui` channel.
- OCR: no models, with the failure quoted above.
- `audit`: it found nothing on the files tried and no faux-redaction file was
  constructed, so its detection path is unexercised.
- The package was copied to the seat with `scp` and the copies checked at each
  end. One earlier attempt that piped it through a shell arrived truncated, and
  `dpkg` then reported `member 'data.tar': lzma error: compressed data is
  corrupt`.

## The window on a Vivante board

Splitting the packages gives `pdfcraft` the command-line tool and `pdfcraft-gui`
the window at `/usr/bin/pdfcraft` plus its desktop entry. The window links the
whole `eframe`/wgpu front end.

Three recipe issues had to be fixed before it built. Upstream's
`packaging/linux/icons/hicolor` tree was installed but not named in
`FILES:${PN}-gui`, causing an installed-vs-shipped QA error. Copying it with
`cp -a` kept the build user's numeric owner, which made sstate lookups fail with
a `getpwuid()` error, so the recipe uses `cp -R` and `chmod -R a=rX,u+w`.
The desktop entry carries `MimeType`, which needs `inherit mime-xdg`; after
install, `update-desktop-database` wrote the mime cache on the seat.

Left as upstream writes it, the window picks wgpu and finds the board's
VeriSilicon Vulkan adapter, prints its first UI pass and then segfaults with no
Rust panic and no backtrace output. The driver reports missing downlevel flags,
and the vendor's capability dump confirms those features are absent. Trying
`WGPU_BACKEND=vulkan`, `WGPU_POWER_PREF=high`, or both together changed nothing,
and a core dump resolved no frame in the program itself.

With `PDFCRAFT_RENDERER=gl`, upstream's OpenGL path through glow, the window
stays up and answers its control channel with state (`doc`, `page`, `layout`
`TwoUp`), opens and quits cleanly. It logs once that the Vivante EGL refuses a
desktop-GL context because the board offers OpenGL ES only, and still draws.
Zooming through the control channel's `view.zoom.actual_size`,
`view.zoom.in`, `view.zoom.out`, `view.fit_one_page` and `page.scale`
commands changed the amount of dark pixels in a way consistent with page
content scaling, so the page itself is painted. The remaining limit is that
`ui screenshot` times out with `no frame was presented`, because this GL path
does not hand a frame to the app's own capture. An earlier version of this file
claimed the page pixels were not drawn, based only on the EGL warning; that was
wrong and is corrected here.

`do_install` writes the renderer choice into the desktop entry:

```
Exec=pdfcraft %U
Environment=PDFCRAFT_RENDERER=gl
```

so launching from the desktop gets the working half.

## The wrapper

Because people type `pdfcraft`, `/usr/bin/pdfcraft` is now a `/bin/sh` wrapper
and the real program lives at `/usr/libexec/pdfcraft/pdfcraft`. Packaging lists
the libexec directory and its debug file. The wrapper sets
`PDFCRAFT_RENDERER=gl` unless the caller already named a renderer. It fills
`XDG_RUNTIME_DIR` and `DBUS_SESSION_BUS_ADDRESS` from the running weston's own
environment, and sets `WAYLAND_DISPLAY` from the Wayland socket in that runtime
directory, because weston's environment does not carry `WAYLAND_DISPLAY` itself
(the socket, `wayland-1`, and its lock file live there and are readable by the
user weston runs as). A caller can still set `PDFCRAFT_RENDERER=wgpu` to reach
the other path.

Tested by hand before packaging, as user weston over ssh with `WAYLAND_DISPLAY`,
`XDG_RUNTIME_DIR`, `DBUS_SESSION_BUS_ADDRESS` and `PDFCRAFT_RENDERER` removed:
`command -v pdfcraft` resolves to `/bin/pdfcraft` (`/bin` is a symlink to
`/usr/bin` here, and there is no `/usr/local/bin`), the log says
`renderer: OpenGL (glow)`, and the process stays alive. The packaged wrapper
installed over the hand-placed one differs only by its comment block.

## Packaging and the seat's dpkg

The recipe builds cleanly with no warnings, and both packages install with
`dpkg -i`; `dpkg --audit` stays silent and the installed files are owned by
root.

This board's dpkg cannot unpack the window package's xz payload and stops with
`member 'data.tar': lzma error: compressed data is corrupt`. The package is
identical to the one on the build host and unpacks there, so this is the seat's
own unpacker, not corruption. The seat-side workaround is to unpack with
`dpkg-deb -x` and rebuild the same tree with `dpkg-deb --build -Zgzip
--uniform-compression` under `fakeroot`. Without `fakeroot` the rebuilt files
come out owned by the seat user; with it they stay root-owned. The recipe
itself keeps the tree's default xz compression.

## Limits, stated as limits

- The window needs `PDFCRAFT_RENDERER=gl` on this board; wgpu segfaults in the
  driver, and the wrapper and desktop entry set the OpenGL path for that reason.
- `ui screenshot` cannot capture the window on this GL path.
- OCR is unproven because the recognition models are not shipped or fetched.
- `audit`'s redaction detection is unproven; no faux-redaction file was tested.
- Signing verifies as unmodified but reports `status: unknown` because the test
  certificate is self-signed.
- This layer's image leaves `pdfcraft-gui` out; install it separately when the
  rootfs has room.
