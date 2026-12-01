# Changelog

## 1.3.0 (versionCode 4) - 2026-12-01

Five more games (20 in total), a reworked Atoms, and fixes from the third play test.

Every game:

- Score, time and coin chips no longer blink at every change. They pulse only at events that
  matter: a new level or wave, a cleared wave, an extra life, a big combo or chain.
- A game that ended with 0 points no longer reports "New personal best".
- Multi-touch: games can now follow two fingers at once (used by the two tank games).
- Fixed: a game that checks its end condition every frame restarted the wait for the result card
  every frame, so the card never appeared. Cell Wars was affected: it never ended even with every
  cell taken. The result card now comes once, after the usual short pause.

Per game:

- Atoms:
  - An atom picked up with a minus can be sacrificed: tap the middle and it turns into a plus
    (a red ring and a plus badge show when this is possible). An unused minus still becomes a
    plus the same way.
  - Dark plus and neutrino are now part of every longer game: the first dark plus is dealt as
    soon as the score reaches 250, the first neutrino at 500; afterwards both turn up by chance
    (1.2.0: 750 and 1500, only by chance).
  - No aiming arrow: the piece goes exactly where you tap.
  - Fusion: the new element forms where the plus was, under it, while the two neighbours melt
    into it; no more flight to the ring. All fusion steps are faster.
  - Pairs that are ready to fuse around a plus are joined by soft arcs behind the ring, one per
    link of the chain; the arcs overlap.
- Star Guard: on Normal the enemies pause longer between attacks (factor 1.3 instead of 1.0) and
  the spray, bomb and saucer patterns have fewer bullets. Measured with the test pilot on Normal:
  13.8 enemy bullets on screen on average instead of 18.6. Easy (1.6 instead of 1.35) and Hard
  (0.8 instead of 0.75) were thinned out a little as well. A dodging test pilot still reaches
  waves 7-10 on Normal.
- Towers: the gold text appears only for a destroyed boss, not for every enemy.

New games:

- **Flood**: flood-it puzzle. Pick colours to grow the region from the top-left corner until it
  covers the board. Board 10-22 cells, 4-8 colours; the move limit comes from a built-in solver
  plus 6 / 3 / 1 spare moves (Easy / Normal / Hard). Hint (the solver's next colour) and undo.
- **Xonix** is back as its own game (in 1.0.0 it was called Land Grab; Slice replaced it in
  1.1.0): win land from the sea while balls bounce around and hunters run on land. The field is
  as tall as the screen allows; claimed land fills in with a wave from where you closed the
  trail. Records of 1.0.0 show again because the game keeps its old id.
- **Chomper** (a maze chase): eat every pellet in a generated maze while four chasers with their
  own tactics hunt you; power pellets turn them pale so you can eat them. Swipe to steer.
- **Tank Battle**: defend your headquarters against 20 enemy tanks per stage on a generated map
  of bricks, steel, water and trees. Pad and fire button (two fingers), four enemy kinds, six
  bonuses (shield, freeze, steel walls, upgrade stars, bomb, extra tank).
- **Tank Arena**: a free-for-all arena. Shoot shapes for experience, level up to 45, spend 33
  points on eight stats, pick one of 18 tank classes at levels 15, 30 and 45, and survive 5 / 7 / 9
  bot tanks that do the same. Two thumb sticks, stats panel, class cards, leaderboard and map.

Chomper and Tank Battle are modelled on classic arcade games; the characters, the headquarters
emblem and all drawings are this project's own.

Build scripts:

- `build-release.bat` asks nothing. Release signing now lives in the folder `signing`
  (`release.jks` and `keystore.properties`), which is ignored by Git and easy to back up or move.
  On its first run the script moves the key and passwords of older versions into it and the
  certificate fingerprint from `build-local.bat` into `signing\release-cert.sha256` and into the
  committed file `scripts\release-cert.sha256`.
  A brand-new project gets a key with a random password automatically. A key is never replaced:
  if `scripts\release-cert.sha256` exists but no key is found, the script stops.
- The APK is named after the version: `dist\PocketArcade-1.3.0.apk` (before: `dist\app-release.apk`).
  `install-release.bat` installs the newest one.
- `create-keystore.bat` is gone; `build-release.bat` does its job.

Data and compatibility:

- Database schema unchanged (version 1) and `AppConfig.SAVE_VERSION` unchanged (2): records,
  settings and unfinished games of 1.2.0 are kept.
- No new permissions.
- Unit tests: 67 (52 in 1.2.0).
- Release APK: 356,202 bytes, signed with the release key recorded in `scripts\release-cert.sha256`.

Updating an existing project folder: copy the new files over the old folder, delete
`create-keystore.bat`, and run `build-release.bat`; it moves `release.jks`, `keystore.properties`
and the fingerprint into place by itself.

## 1.2.0 (versionCode 3) - 2026-11-30

Animations everywhere, a reworked tower defence and shooter, and fixes from the second play test.

Every game:

- Moves now play out instead of happening at once: removed pieces pop, the rest falls or slides
  into place, points rise from where they were earned, score chips pulse when they change.
- The result card waits a moment so the last move can be watched; dialogs pop in.
- Board games: the computer answers as a separate beat, never before your move has settled.
- Vibration for game events (a cleared square, a capture, a hit, a finished game) now drives the
  vibrator directly, because the system "touch feedback" that 1.1.0 relied on is off or barely
  noticeable on many phones. This is why the app now declares the `VIBRATE` permission (granted
  at install, no prompt). Button ticks still follow the system setting. The in-app Vibration
  switch turns both off.

Per game:

- Blocks: full rows flash and shrink before the stack drops; a landing piece glows; an instant
  drop leaves streaks and dips the well; level-up banner; the stack greys out at the end.
- Same: three beats - the cluster pops, tiles fall, columns close up; fireworks for an empty board.
- Dots: falling speed set between 1.0.0 and 1.1.0; cleared dots pop first, new ones land with a
  small bounce; a square washes the board in its color.
- Untangle: a new knot unfolds from the middle; a freed line glows green; solved boards ripple.
- Hex Link: panels pop in, linked groups pulse in a wave, points fly to the gauge, the gauge
  fills and hands out its merge panel, merged panels fly into the target cell.
- Pearls: segments grow from where you draw and fade when erased; pearls drop in; a light runs
  once round the finished loop.
- Slice: sparks along the cut, pieces drift apart and show their percentage, arenas grow in.
- Cell Wars: a ring, sparks and a bump whenever a cell changes owner; cells pop up at the start.
- Island Fleet: gold rises from every sunk ship; "Wave cleared" beat before the harbor opens;
  bought upgrades answer with a ring and coins.
- Gomoku: stones drop onto the board; the winning row is drawn through.
- Reversi: discs turn over one after another, starting next to the new disc.
- Checkers: pieces travel hop by hop, captured pieces pop when jumped, kings are crowned.
- Atoms: fusions are replayed step by step - the neighbours are pulled into the plus, the new
  element bursts out, the ring closes, chains continue faster with x2, x3... The light spot on
  atoms is gone (rim light and shadow stay), so it no longer mixes with the letters.
- Towers:
  - Fifth tower: Rockets - homing rockets with a smoke trail and an explosion that hurts
    everything near it and leaves a scorch mark.
  - The old Blaster is now Pulse: no projectile, a shock ring around the tower.
  - Each tower has its own drawing, a turret that aims and recoils, and its own kind of shot
    (bullets, beam, ring, ice shard, rocket). A line above the bar says what the chosen tower does.
  - Frozen enemies turn icy blue with a frost rim; hit enemies flash; destroyed ones burst and
    show their gold.
  - New Move button: relocate a tower for free; it needs 1.5 s to set up.
  - Entrance and exit are marked; boss waves are announced.
- Star Guard:
  - Control fixed: the finger position is the target itself, the ship is held just above the
    finger, nothing can drift, and the whole field can be reached (1.1.0 moved the ship 1.25
    times as far as the finger and kept it out of the upper half).
  - Five new enemy kinds: pinwheel (turning spray), bomber (bombs that burst into a ring), beam
    crystal (marks a column, then fires down it), splitter and its chasers.
  - Four different bosses in a shuffled order per run: Saucer, Carrier, Core, Twins; boss bar.

Data and compatibility:

- Database schema unchanged (version 1) and `AppConfig.SAVE_VERSION` unchanged (2): records,
  settings, level progress and unfinished games of 1.1.0 are kept.
- New permission: `android.permission.VIBRATE`.

Updating an existing project folder: unpack over the old folder (no files were removed in this
version), or unpack into a new folder and copy `release.jks`, `keystore.properties` and
`build-local.bat` into it.

Not built or run on Android by the author of this change; see "Verification status" in `README.md`.

## 1.1.0 (versionCode 2) - 2026-11-30

Six new games, one game replaced, and many changes asked for after the first play test.

New games (15 in total):

- **Towers**: tower defence drawn with squares, triangles, circles and hexagons. Four tower
  types, upgrades to level 4, selling, a new generated road for every mission.
- **Star Guard**: space shooter. Three lives, a hull bar, weapon levels 1-12 (shots per volley),
  gifts (weapon, repair, shield, double coins, extra life), a boss every fifth wave. A hit lowers
  the hull and the weapon level.
- **Gomoku**, **Reversi**, **Checkers**: against an Easy / Normal / Hard AI or a second player on
  the same phone, with hints and undo.
- **Atoms**: fuse atoms on a ring with plus, minus, dark plus and neutrino pieces.
- **Slice** replaces Land Grab: cut pieces off polygon arenas (ten generated shapes) while
  creatures bounce inside.

Changes to the existing games:

- Blocks: a downward flick can no longer move the piece sideways (the gesture locks to one axis).
- Same: the preview of what a tap will remove is now optional (eye button), off by default.
- Dots: new dots fall more slowly; strong vibration when a square clears a color; new Size
  option (6 x 6, 6 x 8, 6 x 10, 7 x 10).
- Hex Link: captions over the gauges and the tray, a marked merge token at each gauge and a
  one-time tip explain where merge panels come from.
- Cell Wars: maps now have visible roads that never cross; streams run in separate lanes; each
  stream has an X button to stop it; the range circle is gone; maps and the number of opponents
  (1-5) are generated anew every time; the field follows the screen shape.
- Island Fleet: the sea fills the whole play area; the harbor is a panel with the gold shown at
  the top and two captioned groups ("your ships" and "island and fort"), each row with its effect,
  level and price.

Everywhere:

- Detailed how-to-play texts for all games, with headings and lists, in English and Bulgarian.
- The result card has a "Look at the board" button; a "Result" button brings the card back.
- "Next level / puzzle / mission" buttons use an arrow instead of the restart icon.
- Tiles, buttons and pieces have a soft highlight and rounded shading.
- One or two buttons under a long text stay visible while the text scrolls.

Data and compatibility:

- Database schema unchanged (version 1). Records and settings are kept when 1.1.0 is installed
  over 1.0.0 with the same signing key.
- `AppConfig.SAVE_VERSION` is now 2: games left unfinished in 1.0.0 are not continued (they start
  fresh); records and level progress (Untangle level, Cell Wars level, solved Pearls) are not
  affected.
- Land Grab records stay in the database but are no longer shown.

Updating an existing project folder:

- Either unpack 1.1.0 into a new folder and copy `release.jks`, `keystore.properties` and
  `build-local.bat` from the old folder into it (the same key is required to install over 1.0.0),
- or unpack over the old folder and then delete
  `app\src\main\java\com\vislupus\pocketarcade\games\xonix` (Land Grab was removed; its old
  files no longer compile).

Not built or run on Android by the author of this change; see "Verification status" in `README.md`.

## 1.0.0 (versionCode 1) - 2026-11-29

First version.

- Home screen with nine games: Blocks, Same, Dots, Untangle, Hex Link, Pearls, Land Grab,
  Cell Wars, Island Fleet.
- AI opponents with Easy / Normal / Hard in Land Grab, Cell Wars and Island Fleet.
- AI hints in Blocks, Same, Dots, Untangle, Hex Link, Pearls and Cell Wars.
- Pearls puzzles are generated on the device and proven to have exactly one solution.
- Settings: theme (system / light / dark), language (system / English / Bulgarian), text size,
  vibration, mistake highlighting, reset settings, delete records.
- Personal bests and unfinished games are stored in a private SQLite database (schema version 1).
- Windows scripts: `build-release.bat`, `run-dev.bat`, `test.bat`, `install-release.bat`,
  `create-keystore.bat`.

Not yet verified on a device or with a real Android build; see "Verification status" in
`README.md`.
