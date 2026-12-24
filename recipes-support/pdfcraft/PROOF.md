# PdfCraft 0.23.1 - numbers for this recipe

Detail file for `recipes-support/pdfcraft/pdfcraft_git.bb`, built `r0.0`.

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

On the installed file: `grep -ac /home/ubuntu /usr/bin/pdfcraft-cli` answers
**0**, and `do_package_qa` passes with no issue left to explain.

## CLI only, and what that leaves out

`-p pdfcraft-cli` builds upstream's `apps/pdfcraft-cli` and `do_install`
packages its one binary as `/usr/bin/pdfcraft-cli` (53 820 680): `dpkg -L
pdfcraft` lists **4** paths, the three parents and that file. Deliberately
not built: `apps/pdfcraft`, the eframe/wgpu window, which is why the CLI's own
`ui` subcommand is unusable here - its help says it drives "a running app
started with `--control PORT`". Not fetched either: the OCR models, which
`cargo xtask models` pulls over the network; the recipe never runs it.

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

## What this round does not prove

- The PDF viewer window: no `apps/pdfcraft`, so no page thumbnails, no
  pan/zoom, no `ui` subcommand - the CLI is the whole installed surface.
- OCR: no models, and the failure is quoted above.
- `audit` found nothing to report on the two files tried, and no file with a
  faux redaction was constructed for it, so its detection path is unexercised.
- The deb moved to the seat by `scp`, md5 `00fc5ddb4d4bdfa486c7018e299ef868`
  checked at all three ends; one earlier attempt that piped it between hosts
  through a shell arrived truncated, and `dpkg` then said `data.tar: lzma error:
  compressed data is corrupt` - which is why the md5 is quoted rather than
  assumed here.
