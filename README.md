# meta-embedded-apps

Yocto meta-layer for the applications that run on the seat. One branch per
Yocto release; each branch carries the whole layer for that release, and this
page is only the index.

| Application | Description | Recipe folder | Branches |
| --- | --- | --- | --- |
| `Litecord` | A lightweight client for Discord | recipes-connectivity | scarthgap, wrynose |
| `NanoBrowser` | A lightweight Qt web browser for embedded system | recipes-connectivity | scarthgap, wrynose |
| `AbiWord` | A lightweight word processor | recipes-gnome | scarthgap, wrynose |
| `GIMP` | An image editor, as a `.bbappend` over `meta-gnome` | recipes-gimp | wrynose |
| `YtGst` | A lightweight client for YouTube | recipes-multimedia | scarthgap, wrynose |
| `Kodi` | A media center for TV | recipes-multimedia | scarthgap, wrynose |
| `mtPaint` | A pixel paint program | recipes-graphics | wrynose |
| `FeatherPad` | A text and code editor | recipes-qt | wrynose |
| `Gnumeric` | A spreadsheet, on its own GOffice library | recipes-gnome | wrynose |
| `GNU Octave` | A numerical language, command-line interpreter | recipes-extended | wrynose |
| `PdfCraft` | A PDF desk suite in Rust | recipes-support | wrynose |

Each application's own `README`-level detail - what was measured, what did
not work, and the exact pin - lives in `PROOF.md` next to its recipe on the
branch you are reading, not on this page.
