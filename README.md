<p align="center">
  <img src="assets/feature-graphic.png" alt="Lumora — See Beyond the Frame" width="720"/>
</p>

# Lumora

**See Beyond the Frame.**

Lumora is an intelligent Android photography ecosystem: it helps you find the shot, frame it with live composition coaching, capture with honest zoom, extract and build camera configurations, and finish images in a film-inspired lab.

| | |
|---|---|
| **App name** | Lumora |
| **Package** | `com.serena.lumora` |
| **Category** | Photography |
| **Tagline** | See Beyond the Frame. |
| **Version** | 1.1.0 (versionCode 2) |
| **Min SDK / Target SDK** | 26 / 34 |
| **Stack** | Kotlin · Jetpack Compose · CameraX + Camera2 interop · Room · Coil · kotlinx-serialization |

---

## Download the APK

The signed APK is committed at [`releases/Lumora-1.1.0.apk`](releases/Lumora-1.1.0.apk)
(release-signed, `versionCode 2`). The original v1 build stays available at
[`releases/Lumora-1.0.0.apk`](releases/Lumora-1.0.0.apk), and `SHA256SUMS.txt` covers every asset.

### What changed in 1.1.0 — the computational camera
v1 took a single frame and applied a look afterwards. 1.1.0 captures and processes like a
GCam-class camera (LMC 8.4 mechanics):

- **Multi-frame HDR+ burst** — one shutter press fires 3–9 bracketed exposures
  (GCam-style negative EV stack), aligns every frame to the reference with a dense
  L1 search (hand-held motion up to 40% of the frame), rejects mis-registered frames,
  then merge-weights them per 16-px tile by local variance with a highlight-clip penalty.
  Shadows lift, highlights recover, noise averages down — in the saved file, not just the preview.
- **Lib Patcher** — exposure, contrast, shadows/highlights, saturation, vibrance, warmth,
  per-channel AWB gains, sharpness, luma/chroma denoise, a sensor noise model (read + shot
  noise, black level) that drives the merge confidence. Every value is applied to pixels.
- **LMC8.4 folder** — profiles are read from an app-internal `LMC8.4` directory.
  **Double-tap the viewfinder** to load the next profile (repeat to cycle). LMC-style XML
  is parsed for the parameters Lumora can honour; anything it cannot (`sabre_*`,
  `rangefinder_*`, engine modules) is listed as unmapped and left untouched in the file.
  `.lumora.json` profiles round-trip every tuning value.
- **Viewfinder quick toggles** — `HDR¹ / HDR² / OFF`, `AWB` (auto ☀ ☁ 💡 manual),
  `RES 1× / 2× / 4×` upscaling, `CT` colour transform, and burst length `3× / 5× / 7× / 9×`.
- **Results are honest** — the saved JPEG is the merged, toned, graded frame. The
  post-capture card reports frame count, how many frames aligned, merge time and final
  resolution. EV brackets use the device's true `CONTROL_AE_COMPENSATION_STEP`.
- 13 unit tests cover the pipeline (alignment, warp direction, merge clamping, tone
  neutrality, EV doubling, resampling) and the LMC XML bridge (clamping of hostile
  values, unmapped-parameter reporting, JSON round-trip).

- Install on Android 8.0+ (`minSdk 26`). Allow "install from unknown sources" for your browser/file manager.
- The release build is signed with the included demo keystore (`signing/lumora-release.jks`).
  > **Note:** the keystore in this repo is a published, non-secret demo key so the APK is reproducible by anyone. For a Play Store release, replace it with your own private keystore.

---

## What's inside

### Camera
- Immersive viewfinder with thirds / golden-ratio / centre grids and a live **horizon level** (gravity sensor + frame edge analysis).
- **Zoom up to 100× request target** with pinch, slider and quick chips. Zoom quality is always classified honestly: `NATIVE · HYBRID · DIGITAL · ENHANCED DIGITAL`, and capped to the device's real CameraX range.
- Exposure compensation, flash, 3s/10s timer, aspect ratios, front/rear switch.
- **Capability-aware manual controls** (ISO / shutter) — enabled only where Camera2 reports real manual sensor support, otherwise clearly explained.
- Every capture records the **complete Lumora recipe** (settings + film look) to the library.

### Frame Coach — automatic aesthetic spot finder
- On-device analysis of the live frame every ~300 ms (saliency, subject isolation, exposure health, background clutter, balance, symmetry, horizon tilt).
- **Composition score** with per-component breakdown, plus six ranked composition candidates (rule of thirds, cinematic, symmetry, minimal, environmental, close-up) each with a concrete movement instruction.
- Subject box + guide arrows toward the nearest power point, in the viewfinder.
- **Pose suggestions** that adapt to the scene (person-sized subject, warm light, low light).
- **Reference composition mode**: import a photo, Lumora analyses its framing and generates guidance to reproduce it.
- Built with an explainable heuristic engine — no cloud processing, no model downloads, and it explicitly never claims to see outside the camera's field of view.

### Profiles — configuration ecosystem
- **Lumora Configuration Format** (`lumora.config` v1, JSON): documented, versioned, portable — capture settings, processing recipe, device metadata, compatibility notes.
- Eight curated starter profiles (Serena Natural, Cinematic Portrait, Golden Hour, Warm Film, Mono Noire, Street 35, Night Lantern, plus film presets).
- **Import/export** `.lumora.json`, validation with precise error reasons, duplicate detection, JSON viewer.
- **LMC 8.4 XML export**: only the *validated subset* of parameters is mapped, the output is structurally validated, tagged as partial, and unmapped parameters are listed in the UI and inside the file. A Lumora config is never merely renamed to `.xml`.
- **LMC XML import**: keeps the file as reference, extracts only validated values, warns about engine-specific parameters that cannot be applied.
- **One-tap apply with capability checks**: every applied/unsupported setting is reported explicitly — nothing unsupported is silently applied.
- **EXIF extraction**: import any photo from the gallery → real EXIF fields are read (missing fields are shown as missing), and a Lumora configuration can be generated from what actually exists.

### Film Lab
- Eight film presets + exposure, contrast, saturation, warmth, fade, vignette, grain, bloom/halation and clarity.
- Non-destructive editing: originals are never modified; exports create new JPEGs at full resolution.
- Undo/redo, hold-to-compare, high-resolution export published to `Pictures/Lumora`.

### Library
- Capture grid, favourites, full capture recipe + EXIF viewer, share, delete, edit history entry point, import from gallery.

### Learn
- Twelve short visual lessons (thirds, leading lines, symmetry, negative space, portraits, posing, street, landscape, exposure, light, lenses, film) each with a practice drill.

---

## Building from source

```bash
# Requirements: JDK 17+, Android SDK (platform 34, build-tools 34.0.0)
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease   # signed with signing/lumora-release.jks
```

Output: `app/build/outputs/apk/…`

You can also push this repo to GitHub and let **GitHub Actions** build it: the workflow in `.github/workflows/android.yml` produces debug + release APKs as downloadable artifacts on every push.

### Icon set

The app compiles against the **core** Material icon set (bundled transitively with `material3`), so
`material-icons-extended` is deliberately not required — it is a very large artifact that needlessly
inflates the dex step. If you want the full extended icon catalogue, set `useIconsExtended=true` in
`gradle.properties` (or pass `-PuseIconsExtended=true`) and switch icon references back to
`Icons.Outlined.*` / `Icons.Rounded.*`.

---

## Architecture

```
app/src/main/java/com/serena/lumora
├── data
│   ├── config      Lumora config schema + LMC XML bridge (export/validate/import)
│   ├── db          Room entities/DAO (captures with recipes, profiles)
│   ├── exif        Real EXIF reader with honest missing-field handling
│   ├── film        GPU-composited film pipeline + curated presets + seeding
│   ├── media       Private storage, MediaStore publishing, FileProvider sharing
│   ├── prefs       Persisted user settings
│   └── vision      CompositionEngine — explainable on-device frame analysis
├── vision          YUV→bitmap conversion, gravity-based horizon sensor
└── ui
    ├── camera      Viewfinder, zoom rail, coach, tune sheet, result sheet (CameraVm)
    ├── discover    Find-the-shot screen, pose cards, reference mode
    ├── edit        Film Lab (non-destructive, full-res export)
    ├── library     Grid, capture detail, EXIF, external-photo extraction
    ├── profiles    Configuration cards, detail, import/export, LMC studio
    ├── learn       Twelve lessons
    └── theme       Editorial dark theme (Ink / Bone / Brass)
```

Design principles honoured throughout:
- Camera engine is separate from the editing engine.
- Lumora profiles are versioned (`schema: lumora.config`, `version: 1`).
- Capture settings *and* editing recipes are stored on every capture.
- Hardware capabilities are detected and reported, never assumed.
- Original photographs are protected — edits and exports are additive.

---

## Honest limitations (by design)

- **100× is a target, not a promise.** Zoom is capped to the device's real CameraX max; quality labels always reflect optical vs digital.
- RAW/DNG capture is **not** implemented in v1; the UI states this where relevant.
- Manual ISO/shutter are recorded as recipes and used as hints; direct sensor control depends on Camera2 capabilities and is flagged when unavailable.
- LMC XML support is a **validated partial mapping**, not a compatibility claim. Lumora cannot execute LMC engine logic.
- Processing parameters of *other* camera apps cannot be recovered from an exported JPEG — Lumora only reads metadata that exists.
- Spot finding analyses only the current camera frame; it does not inspect unseen locations.
- Pose guidance is a curated pose library with scene-adaptive selection; it is not skeletal tracking.

---

## Credits & inspiration

Lumora's composition-guidance spirit is inspired by **Framed** (iOS) and its configuration studio by **LMC 8.4** (Android). Lumora is an independent application; it does not bundle, redistribute or claim affiliation with either product.

© 2026 Lumora · Serena Studio. Shared under the MIT License (see `LICENSE`).
