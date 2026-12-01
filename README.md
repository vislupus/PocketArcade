# Pocket Arcade

Twenty offline games in one tiny Android app (0.34 MiB), drawn entirely as vector graphics.
Android only, Kotlin, no libraries, no network, no ads, no tracking. One permission: vibration.

**Download:** the signed APK is attached to the latest
[release](https://github.com/vislupus/PocketArcade/releases/latest). Android 8.0 or newer.

![Home screen and some of the games](docs/screenshots.png)

| | |
|---|---|
| Application ID | `com.vislupus.pocketarcade` (debug builds: `com.vislupus.pocketarcade.debug`) |
| Version | 1.3.0 (versionCode 4) |
| Android | 8.0 (API 26) and later; compileSdk / targetSdk 35 |
| Toolchain | Gradle 8.11.1, Android Gradle Plugin 8.7.3, Kotlin 2.1.20, JDK 21 to run Gradle, JVM 17 bytecode |
| Languages | English (default) and Bulgarian, switchable in Settings |
| UI profile | Ultra-light native: one Activity, one custom View, everything drawn on its Canvas |

## The games

| In the app | What it is | AI |
|---|---|---|
| Blocks | Falling four-cell pieces, clear full rows. Hold, ghost piece, wall kicks. | Coach: outlines where the AI would place the piece (looks one piece ahead). |
| Same | Remove clusters of same-colored tiles; bigger clusters score far more. Optional preview, undo. | Hint by Monte-Carlo search over complete playouts. |
| Dots | Connect neighbouring dots of one color; a closed loop clears the color. Endless only. Boards 6 x 6 to 7 x 10. | Hint: a loop if one exists, otherwise the longest chain. |
| Flood | Flood the board from the top-left corner one colour at a time within a move limit. Boards 10-22 cells, 4-8 colours. | The limit comes from a beam-search solver; hint shows its next colour. Undo. |
| Untangle | Drag points until no lines cross. One more point per level. | Hint moves one point; repeated hints always finish the puzzle. |
| Hex Link | Place 1-3 cell panels on a 37-cell hex board, link elements, earn merge panels. Endless only. | Hint: best placement or merge. |
| Pearls | Loop puzzle with white and black pearls (Masyu rules), 6x6 / 8x8 / 10x10. Every puzzle is generated on the phone and proven to have exactly one solution. | Hint fixes a wrong segment or adds a correct one. |
| Slice | Cut pieces off a polygon arena while creatures bounce inside; ten generated shapes. | Three difficulty levels (cuts, creature behavior, splitting). |
| Xonix | Cut land out of the sea while balls bounce; claim 75 % to pass a level. | Land hunters that take the shortest way to you; three difficulty levels. |
| Chomper | Maze chase: eat every pellet of a generated maze; power pellets turn the chasers pale. | Four chasers with their own tactics (hunter, ambusher, flanker, wanderer), scatter and chase phases; three difficulty levels. |
| Cell Wars | Real-time cell conquest along roads with streams of drops; every map is generated, one to five opponents. | Opponents plan winnable, coordinated attacks. Three difficulty levels. Hint shows the AI's move for you. |
| Island Fleet | Your island is in the middle, pirates come from every side, you command three ships. Upgrades between waves. | Four enemy roles (raiders, hunters, galleons, fire ships). Three difficulty levels. |
| Gomoku | Five in a row on a 15 x 15 board. | Alpha-beta search over shape-ranked candidates; Easy / Normal / Hard, or two players. Hint, undo. |
| Reversi | Trap and flip discs on an 8 x 8 board. | Bitboard alpha-beta with square weights and mobility, exact endgame on Hard; or two players. Hint, undo. |
| Checkers | English draughts: compulsory captures, multi-jumps, kings. | Iterative-deepening alpha-beta with quiescence and a time budget; or two players. Hint, undo. |
| Atoms | Fuse atoms on a ring with plus, minus, dark plus and neutrino pieces. | Hint: the advisor tries every placement on a copy of the game. |
| Towers | Tower defence with simple shapes: five tower types with their own kinds of shot (bullets, beam, shock ring, ice, homing rockets), upgrades, moving, selling; every mission has a new generated road. | Three difficulty levels. |
| Star Guard | Space shooter: three lives, hull bar, weapon levels 1-12, gifts, four different bosses. | Nine enemy kinds with their own attacks (aimed shots, dives, sprays, bombs, beams, chasers). Three difficulty levels. |
| Tank Battle | Defend the headquarters against 20 tanks per stage on generated maps of bricks, steel, water and trees; six bonuses. Pad and fire button. | Four enemy kinds; enemies roam, then hunt you, then go for the base; three difficulty levels. |
| Tank Arena | Free-for-all arena: shapes give experience, 45 levels, eight stats, 18 tank classes. Two thumb sticks. | 5 / 7 / 9 bot tanks that farm, level up, pick classes, fight each other, flee when hurt and lead their shots on Hard. |

Hex Link, Atoms, Flood, Chomper, Tank Battle and Tank Arena were rebuilt from public
descriptions of the games they are modelled on; details may differ from the originals. All
characters, emblems and drawings are this project's own. All tuning values are in `AppConfig.kt` (see `CONFIG.md`).

## Building on Windows 11

1. Install **Android Studio** (it brings the JDK 21 runtime and the Android SDK). In the SDK Manager
   install *Android SDK Platform 35*, *Build-Tools* and *Platform-Tools*, and accept the licenses.
2. Double-click **`build-release.bat`**. That is all: it asks nothing.
   - The first time it creates the release key with a random password in the folder **`signing`**.
     The folder then holds everything about signing: `release.jks`, `keystore.properties`, the
     certificate fingerprint `release-cert.sha256` and a short `README.txt`.
   - Keys and passwords of older versions (`release.jks` and `keystore.properties` in the project
     folder, the fingerprint in `build-local.bat`) are moved into `signing` automatically.
   - The result is `dist\PocketArcade-<version>.apk`, for example `dist\PocketArcade-1.3.0.apk`.
3. **Back up the `signing` folder.** Every update must be signed with the key inside it; without it
   Android refuses to install a new version over the old one. The folder is never committed.

To build in another copy of the project or on another PC, copy the `signing` folder next to
`build-release.bat`. The same fingerprint is kept in Git as `scripts\release-cert.sha256` (it is
public). While it is there and the `signing` folder is not, the script stops instead of creating
a second key, because a second key could never update the installed app. (Building your own copy
with your own key: delete `scripts\release-cert.sha256` once.)

If your JDK or SDK is not in the default place, copy `build-local.example.bat` to `build-local.bat`
and set the paths there; the same file can point `POCKETARCADE_SIGNING_DIR` to a `signing` folder
somewhere else. The first build downloads the pinned Gradle and plugins; later builds use the
caches.

## Scripts (double-click, or run with `/nopause`)

| Script | What it does |
|---|---|
| `build-release.bat` | Sets up signing (see above), builds the signed, shrunk release, verifies the signature, the certificate against `scripts\release-cert.sha256`, the application ID and that no native code slipped in, then copies it to `dist\PocketArcade-<version>.apk` and prints path, bytes and SHA-256. On any failure nothing is copied to `dist`. |
| `run-dev.bat` | Builds the debug variant, installs it on the one connected device or emulator and starts it. Uses a separate application ID, so the installed release and its data are not touched. |
| `test.bat` | `lintDebug` and the unit tests. No device needed. |
| `install-release.bat` | `adb install -r` of the newest `dist\PocketArcade-*.apk`. Never uninstalls, never clears data. |

`scripts\signing.ps1` is the signing helper used by `build-release.bat`; it never prints a
password and never replaces an existing key. Nothing here needs Bash, WSL, `sudo` or a global
Gradle. No script updates SDKs, accepts licenses, cleans caches or uninstalls apps.

## Where things live

| What | Where |
|---|---|
| Behavior defaults (board sizes, speeds, prices, AI timing) | `app/src/main/java/com/vislupus/pocketarcade/config/AppConfig.kt` |
| Colors | `.../ui/theme/Palette.kt` |
| Texts | `app/src/main/res/values/strings.xml` and `values-bg/strings.xml` (same keys in both) |
| Identity and version | `app/build.gradle.kts` |
| Game list and order | `.../games/Games.kt` |
| Build output | `app\build\outputs\apk\...`; the checked release is `dist\PocketArcade-<version>.apk` |
| Release key, passwords and fingerprint (never committed) | `signing\` (`release.jks`, `keystore.properties`, `release-cert.sha256`) |
| Certificate fingerprint (public, committed) | `scripts\release-cert.sha256` |
| Machine paths (never committed) | `build-local.bat` |

`CONFIG.md` describes every setting, its unit and range.

### On the phone

Everything is stored in the app's private sandbox:

- SQLite database `pocket_arcade.db`: personal bests (`score`) and unfinished games / level
  progress (`game_state`).
- Preferences file `settings`: theme, language, text size, vibration, per-game options.

**Uninstalling the app or "Clear data" deletes all of it.** There is no export in this version.
Updates keep the data as long as the application ID and the signing key stay the same.
Backup decision: nothing goes to cloud backup; on Android 12+ a direct phone-to-phone transfer
carries the records and settings over.

Saved games: puzzle games (including Flood) continue exactly where you left them, also after the
app was closed. The board games (Gomoku, Reversi, Checkers) and Atoms also continue move for move.
The action games (Slice, Xonix, Chomper, Cell Wars, Island Fleet, Towers, Star Guard, Tank Battle)
keep level, mission or stage, score, lives, gold and upgrades, and restart the current level,
mission, wave or stage on a fresh map. Tank Arena keeps your score, class and stats and puts you
into a fresh arena.

## Development

- `run-dev.bat` for a build-install-start loop, or open the project root in Android Studio and
  use Run/Debug. There are no XML layouts or Compose previews: the UI is drawn in code, so what you
  see on the device or emulator is the preview.
- Code layout: `engine/` (screen stack, drawing toolkit, shared game shell, no Android imports
  except `android.graphics`), `games/<name>/` (rules in plain Kotlin classes, plus one screen
  class), `ui/` (home, settings, colors), `platform/` and `data/` (the only Android-specific
  code), `config/`.
- Every game's rules and AI are plain classes without Android dependencies; `app/src/test` covers
  them (67 tests).
- To release an update: raise `versionCode` and `versionName` in `app/build.gradle.kts`, add a
  `CHANGELOG.md` entry, run `test.bat`, then `build-release.bat`, then install over the old
  version with `install-release.bat` and check that records and settings are still there.
  Publish `dist\PocketArcade-<version>.apk` as the asset of a GitHub release tagged `v<version>`.
  If a saved-game format changes, raise `AppConfig.SAVE_VERSION` (old unfinished games are then
  dropped, records are kept). If the database schema changes, raise `ArcadeDb.DB_VERSION` and add
  the step to `onUpgrade`.

## Verification status of 1.3.0

The code of 1.3.0 was written and checked without an Android build environment; the release
APK was then built from this repository with `build-release.bat` and approved by the project
owner on Windows.

| Check | Status | Evidence |
|---|---|---|
| All Kotlin sources, including the Android layer, type-check against the real API 35 class stubs | PASS | Kotlin 2.1.20 compiler, `android.jar` API 35, zero errors |
| Unit tests of rules and AI | PASS | 67 JUnit tests run on a desktop JVM (15 new for 1.3.0) |
| Both string tables have the same keys and format arguments; every string in the code exists; no unused strings or icons | PASS | Script over `strings.xml`, `values-bg/strings.xml` and the sources (290 strings, 35 icons) |
| Every screen renders; random input does not crash | PASS (off-device) | All screens rendered through a Java2D stand-in for `android.graphics`; 300,000 random taps, drags, two-finger touches, pauses and simulated process restarts across 20 games on five screen sizes, in both languages and themes |
| Generated content is valid | PASS | 360 Tank Battle maps (symmetric, spawns and start free, base walled, every spawn reaches the base); Chomper mazes (symmetric, closed, connected, no dead ends); Flood solver floods every test board and never needs more moves than greedy play |
| Cell Wars ends when one side owns everything | PASS (off-device) | Frame sequence: the result card appears after the usual pause |
| Balance of the new games | PARTLY (bots) | Tank Battle: an idle player loses the base after about 35 s (Easy), 28 s (Normal), 23 s (Hard). Tank Arena: a player steered by the bot brain survives about 130 s (Easy), 90 s (Normal), 50 s (Hard). Chomper: the simple test bot dies on level 1, so its balance is not bot-verified. Human play may differ a lot from these bots |
| Star Guard bullet density on Normal | PASS (bots) | 13.8 enemy bullets on screen on average (1.2.0: 18.6); a dodging test pilot reaches waves 7-10 |
| Animations look right | PARTLY (off-device) | Frame sequences rendered and inspected for Atoms (arcs, sacrifice, fusion under the plus), Xonix fill, Flood wave, Chomper, Tank Battle, Tank Arena |
| Release build of 1.3.0 (R8, resource shrinking, signing) | PASS | Built by the owner with `build-release.bat` from a Git checkout of this repository |
| The released APK | PASS | Checked after the build: package `com.vislupus.pocketarcade`, versionCode 4, versionName 1.3.0, minSdk 26, targetSdk 35, only permission `VIBRATE`, no native code, APK Signature Scheme v2 with the release certificate in `scripts/release-cert.sha256` |
| APK size | MEASURED | 356,202 bytes (0.34 MiB), see `SIZE_REPORT.md` |
| Real touch handling, frame rate, insets on a phone | NOT RECORDED | No automated device tests; the owner approved the build for release |
| The signing flow of the scripts (`signing` folder, automatic move of older files) | PASS | Run by the owner on Windows 11 without any prompt: the key and `keystore.properties` moved into `signing`, the fingerprint moved out of `build-local.bat`, the certificate matched the committed fingerprint, apksigner verified the v2 signature, aapt2 confirmed package, versionCode 4 and versionName 1.3.0 |
| Fingerprint in `scripts\` plus a copy in `signing\` (moved from the project root after the first run) | NOT RUN | Changed after the owner's run; the script moves the root file of the first run by itself |
| Creating a brand-new key (project without `scripts\release-cert.sha256`) | NOT RUN | Only needed for forks; the owner's existing key was moved, not recreated |

## Known limitations

- **Screen readers:** the app is one canvas view; TalkBack announces it as a game area but cannot
  read the buttons. Font scale, dark mode and reduced-motion system settings are honored.
- No sound. Feedback is visual and haptic.
- Animations follow the system setting "Remove animations" (animator duration scale 0): with it
  on, moves happen at once as in 1.1.0.
- No import/export of records.
- The app is locked to portrait. Tablets work (layouts are computed from the available space) but
  are not tuned.
- Deliberate trade-offs for size: background work uses two plain single-thread executors instead
  of coroutines; Lucide icons are stored as path strings and drawn on the canvas instead of being
  vector drawables.

## License

Pocket Arcade is released under the [MIT License](LICENSE). The Lucide icons are under the ISC
License; see [LICENSES.md](LICENSES.md).
