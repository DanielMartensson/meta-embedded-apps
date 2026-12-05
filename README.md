# meta-embedded-apps

Yocto meta-layer for the applications that run on the seat. One branch per
Yocto release, and each branch carries the whole layer for that release - this
page is only the index of what each branch holds.

## Branches

| Branch | Yocto | What it contains |
| --- | --- | --- |
| `main` | - | this index |
| `scarthgap` | 5.0 LTS | Kodi 21.3 with its own film player (`kodi-gst-player`: 1080p60 H.264 decoded on the VPU, YtGst's control panel over the picture, ESC back to Kodi), the YouTube addon, YtGst, NanoBrowser, Litecord, Abiword, the 1080p60 test film, and the recipes each of them needs |
| `wrynose` | `wrynose` | the application set it was branched with: Discordo, NanoBrowser, YtGst, VLC and the 1080p film payload |
| *(next release)* | - | new release branches follow the same naming |

## Use a branch

```bash
git checkout scarthgap
```

Then follow the build and install instructions in that branch's `README.md`.

The games and the CloudMatch clients are not here: they live in the sibling
layer [meta-good-old-games](https://github.com/DanielMartensson/meta-good-old-games).
