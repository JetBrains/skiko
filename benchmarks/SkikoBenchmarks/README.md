# Skiko Benchmarks

This project contains lightweight multiplatform benchmarks for comparing Skiko artifacts.
The same benchmark definitions are used by JVM, macOS Native, Kotlin/JS, and Kotlin/Wasm entry points;
Kotlin/Wasm is available in both browsers and V8's `d8` shell.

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

## Run Kotlin/Wasm in V8 d8

Use the Kotlin-managed d8 setup for shell runs; no browser, Playwright, webpack server, or Ktor
result collector is started:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasmD8 \
    version=current \
    benchmarks=rect_grid_draw,path_parse_and_draw \
    modes=startup,simple \
    runs=2 \
    startRun=3
```

The existing suite selects supported non-GPU cases. Unsupported GPU cases are skipped when mixed
with runnable cases, and a selection with no d8-supported cases fails. d8 does not emulate WebGL
or substitute raster results for GPU benchmarks. `startup` measures the first benchmark operation;
shell startup and module loading happen before timing.

Each selected case runs in a fresh d8 process. Reports use the canonical `wasmd8` platform label
and are archived per run, for example:

```text
benchmarks/SkikoBenchmarks/build/benchmarks/archive/wasmd8/current_run3/rect_grid_draw.json
benchmarks/SkikoBenchmarks/build/benchmarks/archive/wasmd8/current_run3/rect_grid_draw_startup.json
benchmarks/SkikoBenchmarks/build/benchmarks/archive/wasmd8/current_run3/artifact-size.txt
```

## Benchmark Modes

Skiko benchmarks support the same `modes=` argument shape as Compose, with modes
that make sense for synchronous Skia operations:

```bash
./benchmarks/SkikoBenchmarks/run_benchmarks.main.kts wasm \
    version=<skiko-version> \
    modes=simple,startup
```

Supported modes:

```text
simple            warmed repeated operation timing; default mode
startup           first operation timing with no warmup
```

## Writing Benchmarks

Each `BenchmarkCase.operation` is called repeatedly (warmups plus measured iterations), so it
should only contain the work the benchmark claims to measure:

- Build expensive, immutable inputs (source images, filters, fonts, text blobs, laid-out
  paragraphs) in a `BenchmarkFixture`. The fixture is created on the first `operation()` call,
  so `simple` excludes it (it happens during warmups) and `startup` includes it as a first-use cost.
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
in `simple`.

## Compare Artifacts

The compared targets are the product of the `version` and `platform` lists
(platforms: `wasm`, `wasmD8`, `js`, `jvm`, `macos`), each taking one or two comma-separated values.
Platform names are case-insensitive; d8 archives use the lowercase `wasmd8` label.

```text
version=A platform=wasm        A vs the current checkout, both on wasm
version=A,B platform=wasm      A vs B on wasm (regression comparison)
version=X platform=js,wasm     X on js vs X on wasm (cross-target comparison)
version=A,B platform=js,wasm   all four combinations: a version comparison per
                               platform and a platform comparison per version
```

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    version=<old-skiko-version>,<new-skiko-version> \
    platform=wasm \
    runs=3 \
    modes=simple \
    metric=average
```

Compare browser Wasm with d8 using the same checkout and benchmark cases:

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    version=current \
    platform=wasm,wasmD8 \
    runs=3 \
    benchmarks=rect_grid_draw
```

Browser and d8 results are not measured the same way. d8 starts a new process for each case,
while the browser runs all selected cases in one page, so JIT and heap state differ, especially
for `startup`. Treat cross-platform differences as approximate.

The script runs missing benchmark data, reads archived JSON reports, and prints a stdout
table with the selected timing metric, the difference between the targets, and status.
`metric=average` is the default; `metric=median` and `metric=min` compare by `medianMillis`
and `minMillis`.
`skipExisting=true` reuses archived runs; for d8, unsupported `_gpu` cases are excluded from
completeness checks so a complete non-GPU run can be reused:

```bash
./benchmarks/SkikoBenchmarks/compare_benchmarks.main.kts \
    version=<old-skiko-version>,<new-skiko-version> \
    platform=wasm \
    metric=median \
    skipExisting=true
```

Runs of all targets are interleaved (run 1 of every target, then run 2 of every target,
...) so machine drift cannot systematically bias one side. The Status column applies to
every row: `++` when the second target is more than 5% faster, `--` when it is more than
5% slower, `~~` when the targets are within 5% of each other. When the platforms differ,
the Diff column reports the ratio of the second target's time to the first (`2.31`
means the second target took 2.31 times as long), and a summary line counts on how many
benchmarks each platform was faster.

Artifact sizes are read from `artifact-size.txt`, which `run_benchmarks.main.kts` records
in each archived run directory at run time. When an archive has no recorded size — jvm
runs resolve the skiko jar through Gradle without a local copy, and older archives
predate size recording — the legend falls back to the published artifact in mavenLocal. d8
uses the same `skiko.wasm` size fallback as browser Wasm.
Results are archived per target, so `skipExisting=true` reuses one target's existing runs
even if the other target still needs to run.

To search for a degradation across versions:

```bash
./benchmarks/SkikoBenchmarks/find_degradation.main.kts \
    benchmarks=rect_grid_draw \
    versions=versions.txt \
    platform=wasmD8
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
