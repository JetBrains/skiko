# Skiko Benchmarks

This project contains lightweight multiplatform benchmarks for comparing Skiko artifacts.
The same benchmark definitions are used by JVM, macOS Native, JS, and wasmJs entry points; wasmJs is the
primary target.

Current benchmark coverage:

```text
surface_allocation      raster surface creation and teardown
rect_grid_draw          many small filled rect draws
rect_grid_draw_gpu      many small filled rect draws on a GPU surface
path_parse_and_draw     SVG path parsing and stroked path rendering
path_parse_and_draw_gpu SVG path parsing and stroked path rendering on a GPU surface
image_snapshot_encode   image snapshot and PNG encoding
image_snapshot_encode_gpu image snapshot and PNG encoding from a GPU surface
image_scale_draw        scaled image draws with sampling
image_scale_draw_gpu    scaled image draws with sampling on a GPU surface
clip_transform_draw     save/restore, clip, transform, and rounded-rect drawing
clip_transform_draw_gpu save/restore, clip, transform, and rounded-rect drawing on a GPU surface
path_boolean_ops        path union/intersection operations
surface_read_pixels     raster readback into Bitmap
surface_read_pixels_gpu GPU surface readback into Bitmap
text_blob_draw          positioned glyph blob drawing
text_blob_draw_gpu      positioned glyph blob drawing on a GPU surface
```

## Run Against a Maven Artifact

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasm version=<skiko-version>
```

This follows the Compose benchmark flow: Gradle starts a local result server, starts the wasm
browser benchmark app, waits for the browser to POST the completed report, and archives the result to:

```text
benchmarks/SkikoBenchmarks/build/benchmarks/archive/wasm/<skiko-version>_run1/skiko-wasm.json
```

The Kotlin/JS browser target uses the same flow and can be run separately:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts js version=<skiko-version>
```

Its results are archived under `benchmarks/SkikoBenchmarks/build/benchmarks/archive/js/`.

Use any resolvable Skiko Maven version. The version is required; the benchmark
project intentionally has no default Skiko artifact version.

You can also run the Gradle convenience task:

```bash
./gradlew -p benchmarks/SkikoBenchmarks runWasmBrowserAndSaveStats -Pskiko.version=<skiko-version>
```

For the Kotlin/JS target, use `runJsBrowserAndSaveStats` instead.

JVM can be run with:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts jvm version=<skiko-version>
```

The JVM task prints the same JSON report directly to the terminal.

macOS Native can be run with:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts macos version=<skiko-version>
```

GPU benchmarks run through Metal.

Additional arguments:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasm version=<skiko-version> runs=3 benchmarks=rect_grid_draw,path_parse_and_draw
```

Each run prints a compact table to stdout and archives one JSON file per benchmark.

## Benchmark Modes

Skiko benchmarks support the same `modes=` argument shape as Compose, with modes
that make sense for synchronous Skia operations:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasm \
    version=<skiko-version> \
    modes=SIMPLE,STARTUP
```

Supported modes:

```text
SIMPLE            warmed repeated operation timing; default mode
STARTUP           first operation timing with no warmup
```

## Writing Benchmarks

Each `BenchmarkCase.operation` is called repeatedly (warmups plus measured iterations), so it
should only contain the work the benchmark claims to measure:

- Build expensive, immutable inputs (source images, filters, fonts, text blobs, laid-out
  paragraphs) in a `BenchmarkFixture`. The fixture is created on the first `operation()` call,
  so `SIMPLE` excludes it (it happens during warmups) and `STARTUP` includes it as a first-use cost.
- Release the fixture in `BenchmarkCase.tearDown`, before `GpuBenchmarkSurfaceProvider.close()`
  for GPU cases. Raster and GPU variants in one file can share a fixture, because `close()` is
  idempotent and the next `get()` recreates it.
- Close every Skia object that is created inside `operation()` in the same iteration (`use` or
  `try/finally`), so results do not depend on GC or finalizer timing.
- Keep checksums deterministic: do not use `hashCode()` or `uniqueId` of native wrappers.

Text benchmarks must use `BenchmarkFonts` instead of `Font(null, ...)`, which resolves to an
empty typeface and draws nothing. `BenchmarkFonts` provides JetBrains Mono Regular from
`fonts/` (OFL, see `fonts/OFL.txt`). The `generateBenchmarkFontData` Gradle task embeds the font
into generated common sources, so it is available synchronously and identically on every target.
Use `BenchmarkFonts.font(size)` together with `Font.getStringGlyphs` or `BenchmarkFonts.textBlob`
for glyph blobs, and `BenchmarkFonts.paragraphFontCollection()` with
`BenchmarkFonts.paragraphStyle(size)` for paragraphs. The paragraph collection falls back to
`FontMgr.default` for scripts that the bundled font does not cover (CJK, Arabic, emoji). On web
that fallback only provides Roboto, so such glyphs may render as missing-glyph boxes there.

Results recorded before text benchmarks switched to the bundled font, and before setup moved
into fixtures, are not comparable with newer results. Text benchmarks now draw real glyphs, so
they get slower. Benchmarks that used to rebuild their inputs in every iteration get much faster
in `SIMPLE`.

## Compare Artifacts

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    v1=<old-skiko-version> \
    v2=<new-skiko-version> \
    platform=wasm \
    runs=3 \
    modes=SIMPLE \
    metric=average
```

If `v2` is omitted, the comparison target is the current checkout using the
composite build path:

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    v1=<published-skiko-version> \
    platform=wasm \
    runs=3 \
    modes=SIMPLE,STARTUP
```

The comparison script runs missing benchmark data, reads archived JSON reports, and prints a
stdout table with the selected timing metric, percentage difference, and status.
`metric=average` is the default. Use `metric=median` to compare by `medianMillis`.

To reuse existing archives:

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    v1=<old-skiko-version> \
    v2=<new-skiko-version> \
    platform=wasm \
    runs=3 \
    metric=median \
    skipExisting=true
```

To search for a degradation across versions:

```bash
./benchmarks/SkikoBenchmarks/find_degradation.main.kts \
    benchmarks=rect_grid_draw \
    versions=versions.txt \
    platform=wasm
```

## Run Against the Current Checkout

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasm \
    version=<version-label> \
    composite=true
```

The included-build path follows the web samples: `org.jetbrains.skiko:skiko` is substituted
with the local `skiko` project, and the wasm runtime is copied from the included build's
`skikoWasmJar` output.

JVM can also run against the current checkout:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts jvm \
    version=<version-label> \
    composite=true
```
