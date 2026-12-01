# Configuration

Each value has one source of truth. "Rebuild" means: edit, then run `build-release.bat`.
"Runtime" means the player changes it in the app and it is remembered.

## 1. Runtime settings (in the app, Settings screen)

Stored in the private preferences file `settings`. Precedence: stored value (range-checked) ->
default from `AppConfig.kt`. "Reset settings" returns everything here to the defaults.

| Setting | Values | Default (`AppConfig`) |
|---|---|---|
| Theme | System, Light, Dark | `DEFAULT_THEME_MODE = 0` (System) |
| Language | System, English, Bulgarian | `DEFAULT_LANGUAGE = 0` (System) |
| Text size | Small 0.88x, Normal 1x, Large 1.15x, multiplied by the system font scale, clamped to 0.8-1.6 | `DEFAULT_TEXT_SIZE = 1` |
| Vibration | On, Off | `DEFAULT_HAPTICS = true` |
| Show mistakes in puzzles | On, Off (Pearls, Untangle) | `DEFAULT_SHOW_MISTAKES = true` |
| Per-game options (pause menu) | Difficulty Easy/Normal/Hard (Slice, Cell Wars, Island Fleet, Towers, Star Guard); Opponent Easy/Normal/Hard/Two players (Gomoku, Reversi, Checkers); Colors (Same 3-5, Dots 4-6); Size (Pearls 6/8/10, Dots 6x6/6x8/6x10/7x10) | Normal / middle value / smallest size |
| Same: preview before removing (eye button in the game) | On, Off | Off |

## 2. Behavior defaults: `config/AppConfig.kt` (rebuild)

General: `MAX_FRAME_DT` 0.05 s, `SCREEN_FADE_SECONDS` 0.16, `TOAST_MS` 1800, `HINT_BUDGET_MS` 250,
`SHEEN_ALPHA` 26 (strength of the highlight on tiles and buttons, 0 = flat, about 60 = glossy),
`SAVE_VERSION` 2 (raise when a saved-game format changes).

Animation and feedback, all games: `RESULT_DELAY_SECONDS` 0.9 (pause between the last move and the
result card), `DIALOG_POP_MS` 170, `BOARD_REPLY_SECONDS` 0.45 (shortest pause before the computer
answers in Gomoku, Reversi, Checkers), `HAPTIC_CONFIRM_MS` 22 and `HAPTIC_STRONG_MS` 65 (length of
the vibration for game events). With the system setting "Remove animations" on, tweens and effects
are skipped.

| Game | Constant | Default | Unit / range |
|---|---|---|---|
| Blocks | `COLS` x `ROWS` | 10 x 20 | cells |
| | `NEXT_COUNT` | 3 | previewed pieces, 1-5 |
| | `LINES_PER_LEVEL` | 10 | lines |
| | `LINE_SCORES` | 100, 300, 500, 800 | points x level |
| | `LOCK_DELAY_SECONDS`, `MAX_LOCK_RESETS` | 0.5, 15 | s, count |
| | `MIN_GRAVITY_SECONDS` | 0.05 | s per row |
| | `HARD_DROP_FLICK_CELLS_PER_SECOND` | 28 | higher = harder to trigger |
| | `CLEAR_SECONDS`, `CLEAR_FLASH_SHARE` | 0.34, 0.45 | row-clear animation: total s, share spent flashing |
| Same | `COLS` x `ROWS`, `MAX_UNDO` | 10 x 14, 60 | cells, moves |
| | `POP_SECONDS`, `FALL_BASE_SPEED`, `FALL_EXTRA_SPEED` | 0.13, 7, 5 | s; cells/s, plus cells/s per cell still to go |
| Dots | `COLS`, `ROWS` | 6/6/6/7, 6/8/10/10 | the four boards of the Size option |
| | `FALL_BASE_SPEED`, `FALL_EXTRA_SPEED` | 5.5, 3.8 | cells/s, plus cells/s per cell still to fall (1.0.0: 9 and 6; 1.1.0: 3.2 and 2.2) |
| | `POP_SECONDS`, `BOUNCE_SECONDS` | 0.14, 0.16 | s the cleared dots pop before the rest falls; landing bounce |
| Untangle | `START_POINTS`, `MAX_POINTS` | 6, 32 | points |
| | `EDGES_PER_POINT` | 1.9 | 1.5 sparse - 2.5 dense |
| | `HINT_MOVE_SECONDS` | 0.45 | s |
| Hex Link | `RADIUS` | 3 | 3 = 37 cells |
| | `LINK_MIN_VALUE` | 3 | group value that starts scoring |
| | `GAUGE_BASE`, `GAUGE_GROWTH` | 12, 1.45 | points, factor per level |
| | `MAX_MERGE_PANELS` | 3 | per element |
| Pearls | `SIZES` | 6, 8, 10 | board sides (even numbers) |
| | `PEARL_DENSITY` | 0.2 | share of cells, lower = harder |
| | `MAX_SEARCH_NODES` | 24 | higher = puzzles that need more look-ahead |
| | `LOOP_BRANCHING`, `LOOP_CORNER_CUTS` | 0.5, 0.12 | 0-1 |
| | `MAX_ATTEMPTS`, `SOLVER_NODE_BUDGET` | 80, 6000 | generator limits |
| Slice | `LIVES` | 3 | |
| | `START_GOAL_PERCENT`, `MIN_GOAL_PERCENT` | 24, 8 | % of the original area; one lower per level |
| | `START_CUTS` | 6 | cuts on level 1 (+1 per level up to +6; Easy +2, Hard -1) |
| | `CREATURE_RADIUS`, `CREATURE_SPEED`, `CREATURE_SPEED_PER_LEVEL` | 3.2, 20, 1.2 | arena is 100 units wide; units/s |
| | `BLADE_SECONDS` | 0.32 | time the blade needs to cross |
| | `SPREAD_FORCE`, `SPLIT_FROM_LEVEL`, `SPLIT_SECONDS` | 0/25/60, 9/6/4, 7 | per difficulty; s |
| Cell Wars | `CAPACITY`, `PRODUCTION` | 30/50/80, 0.6/0.9/1.3 | units, units/s per cell size |
| | `EMIT_SECONDS`, `DROP_SPEED` | 0.45, 0.28 | s, field widths/s |
| | `MAX_ROAD_LENGTH`, `MAX_ROADS_PER_CELL`, `MIN_ROAD_ANGLE_COS` | 0.62, 4, 0.9 | field widths, count, cosine of the tightest angle between two roads |
| | `START_UNITS`, `START_NODES` | 20, 5 | units; base number of cells (each opponent adds two) |
| | `THINK_SECONDS`, `HINT_SECONDS` | 3.2/1.7/0.9, 3.5 | AI decision interval for Easy, Normal, Hard; s |
| Island Fleet | `FLEET_SIZE` | 3 | ships |
| | `SHIP_HP`, `SHIP_SPEED`, `SHIP_RANGE`, `SHIP_DAMAGE`, `SHIP_RELOAD` | 80, 8.5, 20, 8, 1.5 | the sea is 84 units wide, its height follows the screen |
| | `AUTO_ENGAGE_RANGE` | 24 | 0 = idle ships never chase on their own |
| | `FORT_HP`, `FORT_RANGE`, `FORT_DAMAGE`, `FORT_RELOAD` | 150, 24, 6, 2 | |
| | `WAVE_BASE_BUDGET`, `WAVE_BUDGET_PER_WAVE`, `WAVE_BUDGET_ACCELERATION` | 2, 2, 0.07 | enemy strength per wave |
| | `ENEMY_HP_GROWTH` | 0.05 | per wave |
| | `UPGRADE_BASE_COST`, `UPGRADE_STEP_COST`, `MAX_UPGRADE_LEVEL`, `REPAIR_COST` | see file, 5, 30 | gold |

| Gomoku | `SIZE` | 15 | crossings per side (13 gives larger stones) |
| Atoms | `RING_LIMIT`, `START_ATOMS` | 18, 6 | atoms |
| | `MINUS_EVERY`, `PLUS_AT_LATEST`, `MOVES_PER_ELEMENT_STEP` | 20, 5, 40 | moves |
| | `DARK_FROM_SCORE`, `NEUTRINO_FROM_SCORE` | 250, 500 | points; the first of each is dealt as soon as the score is reached |
| | `SPECIAL_PER_MILLE` | 25 | chance of a dark plus (and of a neutrino) per dealt piece afterwards, per mille |
| | `PLACE_SECONDS`, `FUSE_SECONDS`, `FUSE_REST_SECONDS` | 0.15, 0.22, 0.08 | replay of a fusion: piece reaching the ring, neighbours melting into the new element, rest between two links |
| Towers | `COLS`, `LIVES`, `START_GOLD` | 8, 15, 90 | columns (rows follow the screen), count, gold |
| | `BASE_WAVES`, `WAVE_PAUSE_SECONDS`, `WAVE_BONUS` | 8, 7, 12 | waves (+ mission number, at most +8), s, gold |
| | `COST` | 30, 55, 60, 45, 90 | gold, per tower type: gun, sniper, pulse, frost, rockets |
| | `DAMAGE`, `RANGE`, `RELOAD` | see file | per tower type; cells; s |
| | `BULLET_SPEED`, `SHARD_SPEED`, `ROCKET_SPEED` | 15, 9, 9.5 | cells/s |
| | `MAX_LEVEL`, `BLAST_RADIUS`, `FROST_RADIUS`, `FROST_SLOW`, `FROST_SECONDS` | 4, 1.3, 0.95, 0.5, 1.8 | level, cells, cells, speed factor, s |
| | `BUILD_SECONDS`, `MOVE_SECONDS` | 0.35, 1.5 | s before a new / a moved tower fires |
| | `BASE_HP`, `HP_PER_WAVE`, `HP_WAVE_SQUARED`, `HP_PER_MISSION` | 12, 0.3, 0.035, 0.17 | enemy toughness and its growth |
| Star Guard | `LIVES`, `MAX_LIVES`, `MAX_WEAPON` | 3, 5, 12 | count, count, shots per volley |
| | `SHIP_SPEED`, `FIRE_SECONDS`, `SHOT_SPEED`, `BULLET_SPEED`, `DIVE_SPEED` | 300, 0.24, 150, 42, 52 | field is 100 units wide; units/s, s. Lower `SHIP_SPEED` makes the ship lag behind the finger |
| | `BULLET_DAMAGE`, `RAM_DAMAGE`, `LASER_DAMAGE` | 22, 38, 30 | hull points of 100 |
| | `LASER_WARN_SECONDS`, `LASER_FIRE_SECONDS`, `BOMB_FUSE_SECONDS` | 0.95, 0.45, 1.35 | s a column is marked, s the beam burns, s before a bomb bursts |
| | `GIFT_PERCENT`, `GIFT_FALL_SPEED`, `SHIELD_SECONDS`, `DOUBLE_SECONDS` | 16, 24, 8, 12 | %, units/s, s, s |
| | `HP_PER_WAVE`, `BOSS_EVERY`, `WAVE_BONUS` | 0.1, 5, 5 | growth per wave, waves, coins x wave |
| | `FIRE_PAUSE` | 1.6, 1.3, 0.8 | pause between enemy attacks per difficulty, as a factor; higher = fewer bullets (1.2.0: 1.35, 1.0, 0.75) |
| Flood | `SPARE_MOVES` | 6, 3, 1 | moves allowed on top of the solver's count, per difficulty |
| | `WAVE_STEP_SECONDS`, `WAVE_MAX_SECONDS` | 0.025, 0.45 | colour wave: s per cell of distance, longest wave |
| Xonix | `COLS`, `MIN_ROWS`, `MAX_ROWS` | 36, 40, 72 | cells; the rows follow the screen |
| | `BORDER`, `LIVES`, `TARGET_PERCENT` | 2, 3, 75 | cells, count, % of the sea to claim |
| | `PLAYER_SPEED`, `BALL_SPEED`, `BALL_SPEED_PER_LEVEL`, `BALL_SPEED_MAX` | 15, 8, 0.5, 16 | cells/s |
| | `SAFE_SECONDS`, `HUNTER_REPATH_SECONDS` | 1.5, 0.25 | s |
| Chomper | `COLS`, `REMOVE_CHANCE` | 21, 0.62 | tiles (rows follow the screen); share of corridors removed when a maze is generated (more = bigger walls) |
| | `LIVES`, `EXTRA_LIFE_SCORE` | 3, 10000 | count, points |
| | `PLAYER_SPEED`, `CHASER_SPEED`, `CHASER_SPEED_FACTOR`, `EYES_SPEED` | 7.6, 7.3, 0.82/0.94/1.04, 15 | tiles/s; chaser factor per difficulty |
| | `FRIGHT_SECONDS`, `FRIGHT_LOSS_PER_LEVEL`, `FRIGHT_MIN` | 8/6.5/5, 0.5, 1.5 | s pale after a power pellet |
| | `MODE_SECONDS`, `RELEASE_SECONDS` | see file | scatter/chase timetable; when each chaser leaves the nest |
| | `PELLET_POINTS`, `POWER_POINTS`, `CHASER_POINTS`, `BONUS_POINTS`, `BONUS_SECONDS` | 10, 50, 200 (doubling), 100, 9 | points, s |
| Tank Battle | `LIVES`, `ENEMIES_PER_STAGE`, `MAX_ON_FIELD` | 3, 20, 3/4/5 | count; enemies at once per difficulty |
| | `PLAYER_SPEED`, `ENEMY_SPEED`, `ENEMY_SPEED_FACTOR` | 5.2; 3.0/5.6/3.8/3.2; 0.8/1/1.12 | half-block cells/s; per enemy kind (basic, fast, power, armour); per difficulty |
| | `SHELL_SPEED`, `SHELL_SPEED_FAST`, `PLAYER_RELOAD`, `ENEMY_RELOAD` | 13, 20, 0.3, 1.6/1.4/1.0/1.3 | cells/s, s |
| | `ROAM_SECONDS`, `HUNT_SECONDS` | 20/12/7, 14/10/7 | s an enemy roams, then hunts the player, before it heads for the base (each enemy x 0.7-1.3) |
| | `FOCUS`, `TURN_CHANCE`, `RANDOM_FIRE_PER_SECOND`, `BASE_SIGHT` | 0.3/0.45/0.6, 0.12, 0.3/0.7/1.0, 9 | how often a hunter takes the shortest way; turn chance per cell; random shots/s; cells |
| | `POINTS`, `BONUS_POINTS` | 100/200/300/400, 500 | points per enemy kind; per bonus |
| | `SPAWN_SECONDS`, `SPAWN_EVERY_SECONDS`, `SPAWN_SHIELD_SECONDS`, `RESPAWN_SECONDS` | 1, 3, 3, 1.2 | s |
| | `HELMET_SECONDS`, `CLOCK_SECONDS`, `SHOVEL_SECONDS`, `BONUS_SECONDS`, `CLEAR_SECONDS` | 10, 8, 15, 12, 2.5 | s |
| Tank Arena | `SIZE`, `VIEW_WIDTH`, `NEST_RADIUS` | 3600, 760, 520 | world units; width of the view across the screen |
| | `TANK_RADIUS`, `TANK_SPEED`, `GRIP`, `RECOIL` | 24, 165, 6, 9 | units, units/s, how quickly speed follows the stick, push per shot |
| | `BULLET_SPEED`, `BULLET_SECONDS`, `RELOAD_SECONDS` | 270, 2.0, 0.6 | units/s, s, s (stats change all three) |
| | `XP_SCALE`, `XP_POWER` | 3.2, 2.35 | experience for level L = scale x (L - 1)^power |
| | `KILL_SHARE`, `KILL_MIN_XP` | 0.5, 40 | share of the victim's score, minimum |
| | `SPAWN_SHIELD_SECONDS`, `QUIET_SECONDS`, `SHAPE_RESPAWN_SECONDS` | 8, 12, 0.35 | s |
| | `BOTS`, `START_BOT_LEVEL`, `BOT_LEVEL_LEAD`, `BOT_RESPAWN_SECONDS`, `BOT_SPAWN_DISTANCE` | 5/7/9, 3/6/8, -4/0/4, 6, 1100 | per difficulty; s; units |
| | `AIM_NOISE`, `LEAD`, `PLAYER_FOCUS`, `FIGHT_HEALTH`, `FLEE_HEALTH` | 1.8/0.8/0.35, 0/0.6/1, 1.4/1/0.85, 0.6/0.45/0.3, 0.3 | bot skill per difficulty |
| | `MERCY_LEVEL`, `ANGER_SECONDS` | 8/5/3, 6 | bots leave a smaller player alone unless shot; s a hit bot hunts its shooter |

Enemy ship statistics are the `STAT_*` tables at the bottom of `games/pirates/PiratesWorld.kt`.
Tower-defence enemy kinds are `ENEMY_HP`, `ENEMY_SPEED` and `ENEMY_GOLD` at the bottom of
`games/towers/TowersWorld.kt`; Star Guard enemy kinds are `RADIUS`, `BASE_HP` and `COINS` at the
bottom of `games/invaders/InvadersWorld.kt` (indexed by the `K_` constants there; the distance the
ship is held above the finger is `FINGER_LIFT` in `InvadersScreen.kt`). Tank Arena classes (barrels,
view, speed) are in `games/arena/ArenaClasses.kt`; shape values (`SHAPE_HP`, `SHAPE_XP`, sizes and
contact damage) and the bot stat builds are at the bottom of `games/arena/ArenaWorld.kt`.
Reversi and Checkers follow fixed rules and have no settings.

## 3. Appearance (rebuild)

| What | File |
|---|---|
| Light and dark palettes (background, surfaces, text, accent, good/bad) | `ui/theme/Palette.kt` -> `Palette.LIGHT`, `Palette.DARK` |
| Piece/team colors, sea and island colors | `ui/theme/Palette.kt` -> `GameColors` |
| Card color and order of each game on the home screen | `games/Games.kt` |
| Window color before the first frame, launcher icon background | `res/values/colors.xml`, `res/values-night/colors.xml` |
| Launcher icon | `res/drawable/ic_launcher_foreground.xml` (+ `_monochrome`) |

Sizes are written in dp/sp inside the screens (`ui.dp(...)`, `ui.sp(...)`); touch targets are at
least 48 dp.

## 4. Texts (rebuild)

`res/values/strings.xml` (English) and `res/values-bg/strings.xml` (Bulgarian). Both files must
contain the same keys. Game names are `game_*`, the how-to-play cards are `help_*`. In a `help_*` text a line that
starts with `# ` is shown as a heading and a line that starts with `- ` as a list item.
To add a language: add `res/values-xx/strings.xml`, add `"xx"` to `resourceConfigurations` in
`app/build.gradle.kts`, and add the choice in `SettingsScreen.kt` and `AndroidHost.languageChanged`.

## 5. Identity and build (controlled changes, not switches)

`app/build.gradle.kts`: `applicationId` (never change after the first release), `versionCode`,
`versionName`, `minSdk` 26, `targetSdk` 35, packaged languages. Root `build.gradle.kts`: plugin
versions. `gradle/wrapper/gradle-wrapper.properties`: Gradle version.

## 6. Local, not committed

| File | Content |
|---|---|
| `signing\release.jks` | Release key, created by `build-release.bat` on the first release |
| `signing\keystore.properties` | Key location (relative to `signing`), alias and passwords (template: `keystore.properties.example`) |
| `signing\release-cert.sha256` | Copy of the certificate fingerprint, so the folder describes itself |
| `build-local.bat` | `JAVA_HOME`, `ANDROID_HOME`, `APK_SIGNER`, `ANDROID_SERIAL`, `POCKETARCADE_SIGNING_DIR` (template: `build-local.example.bat`) |

Committed on purpose: `scripts\release-cert.sha256`, the SHA-256 of the release certificate. It is public
(anyone can read it from the APK) and makes `build-release.bat` refuse to create a second key.
