# NanoBrowser - the record behind the recipe

Detail file for `recipes-apps/nanobrowser/nanobrowser_git.bb`: the pin, what the
seat's package carries and what the board was measured to do. The load and use
half lives in [README.md](README.md).

## The pin, and what makes that pin the build

Upstream is [DanielMartensson/NanoBrowser](https://github.com/DanielMartensson/NanoBrowser),
pinned on `branch = "main"`, MIT. QtWebEngine on `aarch64` is built with the
Clang toolchain, which is why `meta-clang` has to be on `BBLAYERS` next to
`meta-qt6` before this recipe will configure at all.

## What the seat has

The `nanobrowser` package is installed on the seat, and the payload is one
executable, `/usr/bin/nanobrowser`: the QML module is compiled into it by
`qt_add_qml_module`, so there is no data directory beside it and nothing to
keep.

## What the board was measured to do

The `NANOBROWSER_TIMING=1` runs on the seat compared OpenGL and Vulkan on the
same pages and session conditions. OpenGL was faster throughout: first frame
and page loads arrived sooner, and it exited cleanly where Vulkan segfaulted in
the VeriSilicon driver on exit.

OpenGL is hardware rendering either way: Qt Quick and Chromium share one GL
context, Chromium rasterises on the GPU and hands frames over by zero copy,
which is why scrolling is smoother than the fallback path. The build chooses
that renderer with `-DNANOBROWSER_DEFAULT_RENDERER=opengl`;
`NANOBROWSER_RENDERER=vulkan` is still one environment variable away, and the
Vulkan run is what made it a choice rather than a preference.

There is an HTTP cache on disk in the WebEngine profile, so a second visit to a
page costs only what changed - the reason to relaunch rather than reload when a
page is only there to be re-read.

## What the window is, and why closing is one path

NanoBrowser asks for `client_side` decorations (`Qt.FramelessWindowHint` ->
`xdg-decoration client_side`) and draws its own title bar with the
minimize/maximize/close buttons, so the window gets exactly one set of buttons.
This seat's weston has no `xdg-decoration` support at all and draws no frames,
so a browser that did not draw its own bar would have nothing to grab.

Closing is one path - the X button, `Alt+F4`, `NANOBROWSER_EXIT_AFTER` - which
ends the session without Chromium's teardown; on this board that teardown is
what left libwayland reporting buffer releases still attached to a destroyed
window queue.

`upower` is in `RDEPENDS` because Qt WebEngine's battery monitor asks the
system D-Bus for UPower when a page calls `navigator.getBattery()`, and YouTube
does: without the service Chromium prints
`org.freedesktop.UPower was not provided by any .service files` errors on the
console. The board has no battery, and UPower answers "on line power".

## Why the build says GPU off on the STM32MP25 seat

NanoBrowser's own README reports a slow frame rate with
`NANOBROWSER_CHROMIUM_GPU=full` on the Vivante GPU, so the GPU path was
available on this SoC for a Chromium that could get a GL context; an older Qt
WebEngine never asked Ozone for an EGL display. The current Qt WebEngine's
Chromium goes over Ozone, and Ozone's GL layer asks for an EGL display a
Wayland compositor does not give a child process, so the GPU process dies
before the page is fetched. Measured on the seat, with `NANOBROWSER_CHROMIUM_GPU`
unset (this build's renderer is OpenGL, so the upstream rule gives `full`),
with `NANOBROWSER_CHROMIUM_GPU=raster`, and with `NANOBROWSER_RENDERER=vulkan`,
the result was always the same: repeated errors and no process left:

```
EGL Driver message (Critical) eglInitialize: Failed to get system egl display
eglInitialize OpenGL failed with error EGL_NOT_INITIALIZED, trying next display type
Initialization of all EGL display types failed.
GLDisplayEGL::Initialize failed.
```

Vulkan is not the escape on this board.

With `NANOBROWSER_CHROMIUM_GPU=off` the page arrives and the window is on the
panel: the timing instrumentation reported the QML ready, the first frame
drawn, the load started and finished, and the page scrolling smoothly. A
screenshot taken later with the window open gave identical pixels, which is
what a finished, idle page should do; the same shot against the empty desktop
differs.

So the build sets `-DNANOBROWSER_DEFAULT_CHROMIUM_GPU=off`, the knob the
upstream commit added, and `NANOBROWSER_CHROMIUM_GPU` still overrides it at run
time, which keeps the modes comparable without a rebuild. What is lost on this
board: WebGL and every GPU pixel of the page. What is not: Qt Quick's own GL,
the VPU decode path and the panel's frame rate.

## WebGL, asked directly

`/gamedata/media/webgl.html` on the card is a page that reports its own state:
it asks for a context, compiles a shader pair, links a program, draws a
full-screen triangle briefly and prints what it got (`WEBGLPROBE webgl2`, then
the frame rate). It is served locally from the card, so no DNS is involved.

| `NANOBROWSER_CHROMIUM_GPU` | renderer | the page's answer |
| --- | --- | --- |
| `off` | OpenGL | `WEBGLPROBE no context` (page loads and scrolls) |
| `raster` | OpenGL | no probe line: the page is never fetched |
| `full` | OpenGL | no probe line |
| `raster` | Vulkan | no probe line |

With the GPU process enabled every attempt dies in the same place:

```
EGL Driver message (Critical) eglInitialize: Failed to get system egl display
eglInitialize OpenGL failed with error EGL_NOT_INITIALIZED, trying next display type
eglInitialize OpenGLES failed with error EGL_NOT_INITIALIZED
Initialization of all EGL display types failed.
GLDisplayEGL::Initialize failed.
```

`--use-gl` is fixed by this Qt WebEngine build: `software`, `primary`,
`secondary` and `dummy` are all refused with `--use-gl=<name> is not supported
with the current configuration`, and `angle` is accepted only to fail in the
same `eglInitialize`. Dropping the sandbox (`QTWEBENGINE_DISABLE_SANDBOX=1`,
`--no-sandbox --disable-gpu-sandbox`) changes nothing, so the sandbox is not
what keeps the GPU child from an EGL display. `EGL_PLATFORM=wayland` and the
Ozone feature switches (`OzoneSurfaceless`, `WaylandSessionManagement`) change
nothing either.

So on this seat the vendor driver's `libEGL` answers a plain `eglInitialize` -
the system/surfaceless display Chromium's GPU child asks for - with "Failed to
get system egl display", while weston's own GL, which renders through a
compositor-owned context, works. Chromium's WebGL needs its own GL context in
that child, therefore WebGL needs an EGL the driver will not give. CPU WebGL is
out for the same reason: this Qt WebEngine carries no software GL, and
SwiftShader in this Chromium runs inside the GPU child, so
`--enable-unsafe-swiftshader` with `--disable-gpu` (what `off` does) still gives
no context.

Conclusion, measured rather than assumed: keeping
`-DNANOBROWSER_DEFAULT_CHROMIUM_GPU=off` costs WebGL alone. Enabling the GPU
costs the whole page. To get WebGL here Qt WebEngine would have to be built
with a GL that does not ask that vendor driver for a system display - a build
change in qtwebengine, not a switch in this recipe - and it is not worth paying
for: no page used at the seat (SVT, Wikipedia, DuckDuckGo, YouTube, example.com,
the app's own pages) draws WebGL.
