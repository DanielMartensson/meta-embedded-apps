# NanoBrowser - the record behind the recipe

Detail file for `recipes-apps/nanobrowser/nanobrowser_git.bb`: the pin, what the
seat's package carries and what the board was measured to do. The load and use
half lives in [README.md](README.md).

## The pin, and what makes that pin the build

Upstream is [DanielMartensson/NanoBrowser](https://github.com/DanielMartensson/NanoBrowser),
pinned at `b5e01869c10140799085a20d2c18cadb37c3f977` on `branch = "main"`, MIT.
QtWebEngine on `aarch64` is built with the Clang toolchain, which is why
`meta-clang` has to be on `BBLAYERS` next to `meta-qt6` before this recipe will
configure at all.

## What the seat has

`dpkg -l` answers `nanobrowser 0.1+git21+b5e01869c1-r0.32 arm64`, and the payload
is one executable, `/usr/bin/nanobrowser` at 265,944 B: the QML module is compiled
into it by `qt_add_qml_module`, so there is no data directory beside it and nothing
to keep.

## What the board was measured to do

The timings are `NANOBROWSER_TIMING=1` numbers from the seat, OpenGL against Vulkan,
same pages and same session conditions:

| Page | OpenGL | Vulkan |
| --- | --- | --- |
| first frame | 1.3 s | 3.1 s |
| `example.com` | 1.7 s | 4.1 s |
| DuckDuckGo | 3.7 s | 6.7 s |
| Wikipedia | 5.5 s | 8.3 s |
| YouTube | 15.0 s | 17.5 s |
| exit | status 0 | segfault in the VeriSilicon driver |

OpenGL is hardware rendering either way: Qt Quick and Chromium share one GL context,
Chromium rasterises on the GPU and hands frames over by zero copy, which is why
scrolling Wikipedia reaches 29 fps where the fallback path manages 18. The build
chooses that renderer with `-DNANOBROWSER_DEFAULT_RENDERER=opengl`;
`NANOBROWSER_RENDERER=vulkan` is still one environment variable away, and it is the
Vulkan column above that made it a choice rather than a preference.

There is a 100 MB HTTP cache on disk in the WebEngine profile, so a second visit to
a page costs only what changed - the reason to relaunch rather than reload when a
page is only there to be re-read.

## What the window is, and why closing is one path

NanoBrowser asks for `client_side` decorations (`Qt.FramelessWindowHint` →
`xdg-decoration client_side`) and draws its own title bar with the minimize/maximize/close
buttons, so the window gets exactly one set of buttons. This seat's weston 13 has
no `xdg-decoration` support at all and draws no frames, so a browser that did not
draw its own bar would have nothing to grab.

Closing is one path - the X button, `Alt+F4`, `NANOBROWSER_EXIT_AFTER` - which ends
the session without Chromium's teardown; on this board that teardown is what left
libwayland reporting buffer releases still attached to a destroyed window queue.

`upower` is in `RDEPENDS` because Qt WebEngine's battery monitor asks the system
D-Bus for UPower when a page calls `navigator.getBattery()`, and YouTube does:
without the service Chromium prints three
`org.freedesktop.UPower was not provided by any .service files` errors on the
console. The board has no battery, and UPower answers "on line power".

## 2026-12-12, STM32MP257F seat, wrynose: why the build says GPU off

NanoBrowser's own README carries `NANOBROWSER_CHROMIUM_GPU=full` at 9.33 fps
on `Vivante GCNANOULTRA31_VIP2`, so the GPU path was available on this SoC for a
Chromium that could get a GL context; scarthgap's Qt WebEngine 6.5 never asked
Ozone for an EGL display. On wrynose's 6.11.3 the
binary's Chromium went over Ozone, and Ozone's GL layer asks for an EGL display
a Wayland compositor does not give a child process, so the GPU process dies
before the page is fetched. Measured on the seat, three runs in a row:

* `NANOBROWSER_CHROMIUM_GPU` unset (this build's renderer is OpenGL, so the
  upstream rule gives `full`): 17 of these lines inside 22 s, and no process
  left:
  ```
  [9789:9815] ERROR .../qtwebengine/6.11.3/src/3rdparty/chromium/ui/gl/egl_util.cc:92
      EGL Driver message (Critical) eglInitialize: Failed to get system egl display
  [9789:9815] ERROR .../ui/gl/gl_display.cc:640 eglInitialize OpenGL failed with
      error EGL_NOT_INITIALIZED, trying next display type
  [9789:9815] ERROR .../ui/gl/gl_display.cc:675 Initialization of all EGL display types failed.
  [9789:9815] ERROR .../ui/ozone/common/gl_ozone_egl.cc:26 GLDisplayEGL::Initialize failed.
  ```
* `NANOBROWSER_CHROMIUM_GPU=raster`: the same three lines, 17 of them, no
  process left (`process: 0`).
* `NANOBROWSER_RENDERER=vulkan` with the GPU unset: the same three lines, 17
  of them, no process left. Vulkan is not the escape on this board.
* `NANOBROWSER_CHROMIUM_GPU=off`: the page arrives and the window is on the
  panel:
  ```
  qml: NanoBrowser[timing]: qml ready at 1105 ms
  qml: NanoBrowser[timing]: first frame at 1451 ms
  qml: NanoBrowser[timing]: load started: https://example.com/ at 1453 ms
  qml: NanoBrowser[timing]: load finished: https://example.com/ at 2042 ms
  qml: NanoBrowser[timing]: page ttfb 620 ms, dom 877 ms, load 878 ms, 0 kB in 1 resources
  qml: NanoBrowser[timing]: page 49.2 fps over 3.0 s while scrolling
  ```
  A screenshot taken 9 s apart with the window open gave identical pixels
  (mean 134.9, sd 99.4, 1791 colours, `nb-A.png`/`nb-B.png`), which is what a
  finished, idle page should do; the same shot against the empty desktop
  differs.

So the build sets `-DNANOBROWSER_DEFAULT_CHROMIUM_GPU=off`, the knob the
upstream commit `e0f825b` added, and `NANOBROWSER_CHROMIUM_GPU` still overrides
it at run time, which keeps the modes comparable without a rebuild. What is
lost on this board: WebGL and every GPU pixel of the page. What is not: Qt
Quick's own GL, the VPU decode path and the panel's frame rate.

## 2026-12-13, same seat: WebGL, asked directly

`/gamedata/media/webgl.html` on the card is a page that reports its own state: it asks for a
context, compiles a shader pair, links a program, draws a full-screen
triangle for four seconds and prints what it got (`WEBGLPROBE webgl2`,
`... fps <n>`). It is served from the card at 127.0.0.1:8000 so no DNS is
involved.

| `NANOBROWSER_CHROMIUM_GPU` | renderer | the page's answer |
|---|---|---|
| `off` | OpenGL | `WEBGLPROBE no context` (page loads, 49 fps scroll) |
| `raster` | OpenGL | no probe line: the page is never fetched |
| `full` | OpenGL | no probe line |
| `raster` | Vulkan | no probe line |

With the GPU process enabled every attempt dies in the same place:

    EGL Driver message (Critical) eglInitialize: Failed to get system egl display
    eglInitialize OpenGL failed with error EGL_NOT_INITIALIZED, trying next display type
    eglInitialize OpenGLES failed with error EGL_NOT_INITIALIZED
    Initialization of all EGL display types failed.
    GLDisplayEGL::Initialize failed.

`--use-gl` is fixed by this Qt WebEngine build: `software`, `primary`,
`secondary` and `dummy` are all refused with
`--use-gl=<name> is not supported with the current configuration`, and
`angle` is accepted only to fail in the same `eglInitialize`. Dropping the
sandbox (`QTWEBENGINE_DISABLE_SANDBOX=1`, `--no-sandbox --disable-gpu-sandbox`)
changes nothing, so the sandbox is not what keeps the GPU child from an EGL
display. `EGL_PLATFORM=wayland` and the Ozone feature switches (`OzoneSurfaceless`,
`WaylandSessionManagement`) change nothing either.

So on this seat the vendor driver `/vendor/lib/libEGL.so.1.5.0` answers a
plain `eglInitialize` - the system/surfaceless display Chromium's GPU child
asks for - with "Failed to get system egl display", while weston's own GL,
which renders through a compositor-owned context, works. Chromium's WebGL
needs its own GL context in that child, therefore WebGL needs an EGL the
driver will not give. CPU WebGL is out for the same reason: this Qt WebEngine
carries no software GL, and SwiftShader in Chromium 13x runs inside the GPU
child, so `--enable-unsafe-swiftshader` with `--disable-gpu` (what `off` does)
still gives no context.

Conclusion, measured rather than assumed: keeping
`-DNANOBROWSER_DEFAULT_CHROMIUM_GPU=off` costs WebGL alone. Enabling the GPU
costs the whole page. To get WebGL here Qt WebEngine would have to be built
with a GL that does not ask that vendor driver for a system display - a
build change in qtwebengine, not a switch in this recipe - and it is not worth
paying for: no page used at the seat (SVT, Wikipedia, DuckDuckGo, YouTube,
example.com, the app's own pages) draws WebGL.
