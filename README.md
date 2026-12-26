# 小诺画板 (XiaonuoBoard)

A native Android coloring app for kids, tuned for the **BOOX Nova Air C** (7.8" 3:4 Kaleido Plus color E-Ink, Wacom EMR stylus, Android 11, 3 GB RAM).
Written in Kotlin with Jetpack Compose, plus a reflection-only bridge to the BOOX Onyx SDK. On other Android devices it falls back to standard rendering.

## Build

```bash
# JDK 21 (configured globally via ~/.gradle/gradle.properties: org.gradle.java.home)
./gradlew testDebugUnitTest assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Toolchain: Gradle 8.10.2, AGP 8.7.1, Kotlin 2.0.21, Compose BOM 2024.10.01, compileSdk/targetSdk 35, minSdk 26.

## Debugging

Debug builds mirror the in-app diagnostic log (`DiagLog`) to logcat under a single tag; release builds never install the mirror.

```bash
adb logcat -s XiaonuoDiag
```

Each line is `<monotonic ms> <TAG> <message>`, redacted with the same rules as the exported diagnostic log.

## Modules (`app/src/main/java/dev/xiaonuoboard/app/`)

| Package | Contents |
| --- | --- |
| `eink/` | `OnyxEinkBridge`: reflection-safe `EpdController` access (NORMAL / REGAL / FAST / full-refresh ghost clearing, partial-rect refresh, scribble-mode stylus preview), with a graceful fallback on non-BOOX devices |
| `engine/` | Pure Kotlin, unit-tested on the JVM. `RegionMapEngine` (morphological closing plus scanline union-find labeling), `FloodFill` (O(1) region lookup, 1px bleed under the lines), `CrayonBrush` (stays inside the lines), `DirtyRectUndoStack` (64px tiles with RLE, 20 steps or 15 MB, whichever is hit first; allocation-free per-sample capture), `DirtyTileSet` (per-frame dirty-tile tracking for GPU uploads), `PaletteExtractor` (top-6 colors from 4096 bins), `KaleidoPalette` (restricted to BOOX Notes' 16 pen colors so live ink matches committed paint; the canvas lists all 16 beside the reference picture; the bottom row shows the reference's own colors as extracted, not snapped), `RefAligner`, `ColoringCanvasController` |
| `ai/` | `GeminiImageClient` (direct `v1beta …:generateContent` calls, `x-goog-api-key`, custom Base URL proxy; image model default `gemini-nano-banana-2.1`, plus a text / audio call on the understanding model), `PromptInterpreter` (typed or spoken request → English picture description + matched reference characters), `VoiceRecorder` (16 kHz WAV), `PromptBuilder`, `LineArtSanitizer` (adaptive binarization, speckle removal, gap closing, QC), `AiPipeline` (3 steps) |
| `data/` | `PageRepository` (AI pictures in `filesDir/ai_packs/`, imports), `CharacterRepository` (user-imported, named reference characters in `filesDir/characters/`), `ArtworkRepository` (auto-save, multiple copies per picture), `GalleryExporter` (MediaStore → `Pictures/小诺画板/`), `SettingsStore`, `ParentGate`, `SoundFeedback` (silent by default) |
| `ui/` | Zero-animation Compose theme (`NoOpIndication`, 2dp `#111111` borders, `#F8F8F5` paper, touch targets ≥56dp), `HomeScreen`, `CanvasScreen` + `ColoringCanvasView` (tiled paint layer: only the tiles a stroke touches are re-uploaded; one coalesced invalidate / EPD partial refresh per frame; auto-save encodes off the UI thread), `PagePickerScreen`, `GenerateScreen`, `CharactersScreen`, `SettingsScreen`, `ParentGateDialog` |

## Pictures and reference characters

The app ships with no pictures. Every coloring picture is made on the device (or imported in Settings) and kept in `filesDir/ai_packs/`.

1. **Reference characters**: Home → 参考图管理 → import a picture and name it. They are stored in `filesDir/characters/`, are never bundled with the app, and leave the device only as part of a generation request.
2. **Make a picture**: Home → 新建作品 → 生成新图. Pick up to 4 characters, then type or say what to draw. A text model (default `gemini-3.1-flash-lite`, optionally `gemini-helium` with low thinking; same API key and Base URL as the image model) turns the request into an English description and matches the characters it names; the image model then draws the line art and the colored reference from the character pictures.
3. **While coloring**: tap the reference picture to switch to another picture or make a new one.
