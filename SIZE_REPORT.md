# Size report

## 1.3.0 (versionCode 4): 356,130 bytes

Measured on the release APK built by the owner with `build-release.bat` (published as
`PocketArcade-1.3.0.apk`).

| Field | Value |
|---|---|
| Artifact | `dist\PocketArcade-1.3.0.apk` (built as `app-release.apk`) |
| Exact size | 356,130 bytes = 0.340 MiB (bytes / 1,048,576) |
| SHA-256 | `d32a4e09da9e7a12e2d27ddc9db87011ab5bef2fb18086ff84a4ce0f5c4811e0` |
| Content | `classes.dex` 403,000 bytes uncompressed, `resources.arsc` 117,648 bytes, `AndroidManifest.xml`, six small XML resources, build metadata; no native code |
| Signing | APK Signature Scheme v2, certificate SHA-256 `2B063DA4892F50F44466326267BE8B74908173475481CDC40D4E4D55D58C6270` |
| Device / ABI | Redmi Note 8 Pro; the APK contains no native code, so it is ABI-neutral |
| Build settings | release, R8 full mode, resource shrinking, languages `en` + `bg` |

Earlier versions (1.0.0 to 1.2.0) were not measured. Source size for orientation: 1.0.0 had about
9,000 lines of Kotlin, 1.1.0 about 13,700, 1.2.0 about 16,400, 1.3.0 about 22,600.

### What is in the APK (by design)

| Part | Content |
|---|---|
| Code (`classes.dex`) | App code and the part of the Kotlin standard library that R8 keeps. No other libraries. |
| Resources | Two string tables, two themes, three colors, two vector drawables, adaptive icon, two backup rule files. No bitmaps, fonts, audio or layouts. |
| Assets | None |
| Native libraries | None (`build-release.bat` fails if one appears) |

### Size decisions already taken

- No AndroidX, Compose, coroutines or other libraries: the UI is drawn on one Canvas.
- Icons are 35 Lucide paths stored as strings (about 17 KB of source) instead of an icon library.
- System font; no packaged fonts, images or sounds.
- `resourceConfigurations` limits packaged languages to English and Bulgarian.
- Kotlin metadata files that only `kotlin-reflect` reads are excluded from packaging
  (`kotlin/**`, `META-INF/*.kotlin_module`). The app does not use reflection.
  If a game ever misbehaves only in the release build, remove that `packaging` block first.

### Budget

Baseline: 356,130 bytes (1.3.0). Budget: 445,000 bytes (baseline + 25 %). Investigate any release
that grows by more than 10 % without a new feature. Use Android Studio -> Build -> Analyze APK to
see the split between `classes.dex` and `resources.arsc`.

### After every size-related change, re-check on the device

Start-up, all twenty games open and play, language switch, theme switch, a saved game resumes after
closing the app, and records survive an update installed with `install-release.bat`.
