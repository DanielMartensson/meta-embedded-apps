# meta-embedded-apps

Yocto meta-layer for the applications that run on the seat. One branch per
Yocto release; each branch carries the whole layer for that release, and this
page is only the index.

| Branch | Description | Recipe folder |
| --- | --- | --- |
| `main` | this index | - |
| `scarthgap` | Yocto 5.0 LTS: Kodi 21.3 with its own film player (`kodi-gst-player`), the YouTube addon, YtGst, NanoBrowser, Litecord, Abiword and the 1080p60 test film | `recipes-connectivity/`, `recipes-gnome/`, `recipes-graphics/`, `recipes-multimedia/`, `recipes-qt/`, `recipes-support/` |
| `wrynose` | Yocto `wrynose`: Discordo, NanoBrowser, YtGst, VLC and the 1080p film payload | `recipes-apps/`, `recipes-multimedia/`, `recipes-qt/`, `recipes-support/` |
