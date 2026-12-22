No repo changes made. Here is the picture from inspecting `graphics-path` 1.1.0 and how Compose uses it.

## What the library actually does

`androidx.graphics.path` is a very small compatibility library:

- Public API: `PathIterator`, `PathSegment`, `PathUtilities`, `ConicConverter` (~845 lines of Kotlin total).
- It iterates an **arbitrary `android.graphics.Path`** into exact segments: Move, Line, Quad, Conic, Cubic, Close, including optional conic-to-quadratic conversion at a tolerance.
- On **API 34+**, it delegates mostly to the public platform `android.graphics.PathIterator`.
- On **API < 34** (including Embers’ minSdk 29), there is no public Android API to read a `Path`’s segments. The library therefore uses JNI to read the private in-memory `SkPath` layout (`PathRef21/24/26/30`) and walk Skia’s internal verbs/points/conic weights.

Compose `ui-graphics` wraps it in `AndroidPathIterator` for `Path.iterator()` and related APIs (`PathHitTester`, `PathGeometry`, `PathSvg`).

## Drop-in / similar alternatives

There is **no maintained drop-in replacement** with the same API and exact behavior:

- `androidx.graphics:graphics-path:1.1.0` is itself the official AndroidX backport and the latest published release in Google Maven.
- On **API 34+**, the platform `android.graphics.PathIterator` provides exact iteration directly; a thin Kotlin wrapper would replace most of the library for new apps targeting Android 14+.
- On **API 29–33**, `Path.approximate(acceptableError)` (API 26+) can approximate a path as flattened points, but it returns sampled points along the path, not exact Move/Line/Conic/Cubic verbs and control points. It is acceptable for rough hit testing/rendering, but not a faithful replacement for reverse/divide/SVG conversion.
- `PathMeasure` sampling is even more limited and not segment-preserving.
- Other pure-Java path libraries generally operate on their own path model; they cannot inspect an arbitrary `android.graphics.Path` on old Android versions.

## Implementation effort if rewritten in-app

### Exact functionality — requires native/JNI code
For API 29–33, exact iteration requires reading the private `SkPath` layout, so it must be JNI/C++, not pure Kotlin.

- Public Kotlin API and wrappers: ~400–600 lines (or copy the existing 845-line Kotlin source).
- Native JNI + pre-API-34 iterator + conic conversion: ~600–900 lines if rewritten cleanly; roughly **1,500–2,000 lines** if vendoring the AOSP C++ sources plus math headers.
- Plus CMake/NDK configuration and license notices (Apache 2.0).
- Best practical version of this option: fork/vendor the AOSP `androidx.graphics.path` module as a local Gradle module, build its `.so` yourself with debug symbols, and upload symbols to Play. That preserves exact behavior and solves the Play warning.

### Approximate pure-Kotlin implementation — no native code
- API 34+ platform iterator: ~150 lines.
- API 26–33 fallback via `Path.approximate`: ~150–250 lines.
- Total: **~250–400 lines of Kotlin**, but with degraded semantics: curves become polylines, conic weights/control points are lost, and Compose operations expecting exact segment types will not behave identically.

### Recording wrapper — exact but not drop-in
If the app owns all path construction, recording each move/line/curve into an in-memory segment list and replaying it is ~400–800 lines. But it does not work for paths produced by platform `Path.op()`, Compose internals, or user code that passes arbitrary `Path` objects.

### Practical conclusion for future apps
- If targeting **API 34+**: use platform `android.graphics.PathIterator`; no extra native dependency.
- If supporting API 29–33 and needing exact behavior: vendor/rebuild `androidx.graphics-path` as a local module with symbols, or accept the advisory Play warning.
- If a Play warning-free app is a hard requirement and exact path-segment iteration is not needed: avoid Compose path-iterator features (or Compose itself), or use a simple approximated path model in Kotlin.

## Resolution in Embers (2026-12-21)

Embers does not use path iteration: its only Compose `Path` use is constructing
and drawing simple paths in Book trends, and no dependency in the app's
runtime classpath invokes the Compose `PathIterator` API. Therefore
`app/build.gradle.kts` excludes only the native payload from packaging:

```kotlin
packaging {
    jniLibs.excludes += "**/libandroidx.graphics.path.so"
}
```

The AAR's Kotlin classes remain (so API 34+ platform path iteration is still
present), but no `.so` ships in the APK/AAB and the Play advisory warning about
missing native debug symbols is eliminated. Callers on API 29–33 must not use
`Path.iterator()`; if that becomes a requirement later, restore the native
library (rebuild with NDK/debug symbols) or add a pure-Kotlin fallback.
Verified: release APK and AAB contain no `.so`; debug build runs on the API 29
emulator, including Month Visual/Book trends, without `UnsatisfiedLinkError`.