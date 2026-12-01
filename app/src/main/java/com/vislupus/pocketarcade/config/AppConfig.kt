package com.vislupus.pocketarcade.config

/**
 * Single entry point for behavior defaults. Everything here is a build-time default
 * (change, then rebuild). Colors live in ui/theme/Palette.kt, texts in the res/values and res/values-bg strings.xml files.
 * See CONFIG.md for the meaning, unit and valid range of each value.
 */
object AppConfig {
    // ---- General -------------------------------------------------------------------------
    /** 0 = follow system, 1 = light, 2 = dark. */
    const val DEFAULT_THEME_MODE = 0

    /** 0 = follow system, 1 = English, 2 = Bulgarian. */
    const val DEFAULT_LANGUAGE = 0

    /** Index into [TEXT_SCALES]. */
    const val DEFAULT_TEXT_SIZE = 1
    val TEXT_SCALES = floatArrayOf(0.88f, 1f, 1.15f)

    /** Combined (system x in-app) font scale is clamped to this range. */
    const val MIN_TEXT_SCALE = 0.8f
    const val MAX_TEXT_SCALE = 1.6f
    const val DEFAULT_HAPTICS = true
    const val DEFAULT_SHOW_MISTAKES = true

    /** Longest simulated step per frame, seconds. Protects physics after a long pause. */
    const val MAX_FRAME_DT = 0.05f
    const val SCREEN_FADE_SECONDS = 0.16f

    /** Pause between the last move of a game and its result card, so the ending can be watched. */
    const val RESULT_DELAY_SECONDS = 0.9f

    /** Board games: shortest pause before the computer answers, so its move reads as a separate beat. */
    const val BOARD_REPLY_SECONDS = 0.45f

    /** Time a dialog needs to pop in, milliseconds. */
    const val DIALOG_POP_MS = 170L

    /** Length of the vibration for game events, milliseconds (button ticks follow the system). */
    const val HAPTIC_CONFIRM_MS = 22L
    const val HAPTIC_STRONG_MS = 65L
    const val TOAST_MS = 1800L

    /** Strength of the light sheen on tiles and buttons, 0 (flat) to about 60 (glossy). */
    const val SHEEN_ALPHA = 26

    /** Bump when a saved-state layout changes incompatibly; older saves are then discarded. */
    const val SAVE_VERSION = 2

    /** Wall-clock budget for one AI hint search, milliseconds. */
    const val HINT_BUDGET_MS = 250L

    // ---- Blocks --------------------------------------------------------------------------
    object Blocks {
        const val COLS = 10
        const val ROWS = 20

        /** Pieces shown in the preview column. */
        const val NEXT_COUNT = 3
        const val LINES_PER_LEVEL = 10

        /** Points for 1..4 lines at once, multiplied by the level. */
        val LINE_SCORES = intArrayOf(100, 300, 500, 800)
        const val SOFT_DROP_POINTS = 1
        const val HARD_DROP_POINTS = 2

        /** Time a resting piece can still be moved, seconds. */
        const val LOCK_DELAY_SECONDS = 0.5f
        const val MAX_LOCK_RESETS = 15

        /** Fastest gravity, seconds per row. */
        const val MIN_GRAVITY_SECONDS = 0.05f

        /** A downward swipe faster than this (cells per second) drops the piece instantly. */
        const val HARD_DROP_FLICK_CELLS_PER_SECOND = 28f

        /** Row-clear animation: total seconds, and the share of it in which the full rows flash before the stack drops. */
        const val CLEAR_SECONDS = 0.34f
        const val CLEAR_FLASH_SHARE = 0.45f
    }

    // ---- Same ----------------------------------------------------------------------------
    object Same {
        const val COLS = 10
        const val ROWS = 14
        const val MAX_UNDO = 60
    
        /** Animation: seconds a removed cluster pops before the rest moves; fall and slide speed in cells per second (base plus extra per cell still to go). */
        const val POP_SECONDS = 0.13f
        const val FALL_BASE_SPEED = 7f
        const val FALL_EXTRA_SPEED = 5f
    }

    // ---- Dots ----------------------------------------------------------------------------
    object Dots {
        /** Board sizes offered by the Size option: columns and rows (6 x 6 is the classic). */
        val COLS = intArrayOf(6, 6, 6, 7)
        val ROWS = intArrayOf(6, 8, 10, 10)

        /** Falling speed of new dots in cells per second: base plus extra per cell still to fall. */
        const val FALL_BASE_SPEED = 5.5f
        const val FALL_EXTRA_SPEED = 3.8f

        /** Seconds the cleared dots take to pop before the rest falls, and the landing bounce. */
        const val POP_SECONDS = 0.14f
        const val BOUNCE_SECONDS = 0.16f
    }

    // ---- Untangle ------------------------------------------------------------------------
    object Untangle {
        /** Points on level 1; each level adds one point up to MAX_POINTS. */
        const val START_POINTS = 6
        const val MAX_POINTS = 32
        const val MAX_LEVEL = 999

        /** Line density: 1.5 is sparse and easy, 2.5 is close to a full triangulation. */
        const val EDGES_PER_POINT = 1.9f
        const val HINT_MOVE_SECONDS = 0.45f
    }

    // ---- Hex Link ------------------------------------------------------------------------
    object Hex {
        /** Board radius in cells; 3 gives the classic 37-cell board. */
        const val RADIUS = 3

        /** A same-color group scores once its total value reaches this. */
        const val LINK_MIN_VALUE = 3

        /** Points to fill an element gauge at level 0, and the growth factor per level. */
        const val GAUGE_BASE = 12
        const val GAUGE_GROWTH = 1.45f

        /** Merge panels that can be held per element. */
        const val MAX_MERGE_PANELS = 3
    }

    // ---- Pearls (Masyu rules) ------------------------------------------------------------
    object Masyu {
        /** Board sizes offered by the Size option (square boards). */
        val SIZES = intArrayOf(6, 8, 10)

        /** Pearls are thinned to about this share of the cells (never below what keeps one solution). */
        const val PEARL_DENSITY = 0.2f

        /** Loops tried before giving up on a guaranteed-unique puzzle. */
        const val MAX_ATTEMPTS = 80

        /** Search nodes allowed per uniqueness proof; a puzzle that needs more is rejected. */
        const val SOLVER_NODE_BUDGET = 6000

        /** While thinning pearls, a removal is kept only if the puzzle stays provable within this many nodes. */
        const val MAX_SEARCH_NODES = 24

        /** 0 = long corridors, 1 = heavily branching loops. */
        const val LOOP_BRANCHING = 0.5f

        /** Up to this share of the board is cut out of the loop so that some cells stay empty. */
        const val LOOP_CORNER_CUTS = 0.12f
        const val MAX_UNDO = 200
/** Seconds the light needs to run around a solved loop before the result card appears. */
        const val SOLVED_RUN_SECONDS = 1.3f

                const val HINT_FLASH_MS = 1600L
    }

    // ---- Slice --------------------------------------------------------------------------
    object Slice {
        const val LIVES = 3

        /** Goal on level 1 (share of the original area, percent); one point lower each level. */
        const val START_GOAL_PERCENT = 24
        const val MIN_GOAL_PERCENT = 8

        /** Cuts on level 1; one more per level up to +6. Easy gets 2 more, Hard 1 fewer. */
        const val START_CUTS = 6

        /** Field units: the arena is 100 wide. Speeds in units per second. */
        const val CREATURE_RADIUS = 3.2f
        const val CREATURE_SPEED = 20f
        const val CREATURE_SPEED_PER_LEVEL = 1.2f

        /** Time the blade needs to cross the arena, seconds. */
        const val BLADE_SECONDS = 0.32f

        /** How strongly creatures keep apart from each other for Easy, Normal, Hard. */
        val SPREAD_FORCE = floatArrayOf(0f, 25f, 60f)

        /** From this level creatures multiply every SPLIT_SECONDS (Easy, Normal, Hard). */
        val SPLIT_FROM_LEVEL = intArrayOf(9, 6, 4)
        const val SPLIT_SECONDS = 7f
    }

    // ---- Cell Wars -----------------------------------------------------------------------
    object Cells {
        /** Per cell size (small, medium, large): unit capacity and units produced per second. */
        val CAPACITY = floatArrayOf(30f, 50f, 80f)
        val PRODUCTION = floatArrayOf(0.6f, 0.9f, 1.3f)

        /** Seconds between two drops on one link, and drop speed in field widths per second. */
        const val EMIT_SECONDS = 0.45f
        const val DROP_SPEED = 0.28f

        /** Road network: longest road (field widths), roads per cell, and the tightest angle
         *  between two roads at one cell (as a cosine: 0.9 is about 26 degrees). */
        const val MAX_ROAD_LENGTH = 0.62f
        const val MAX_ROADS_PER_CELL = 4
        const val MIN_ROAD_ANGLE_COS = 0.9f
        const val START_UNITS = 20f

        /** Base number of cells; every opponent adds two and later levels a few more. */
        const val START_NODES = 5


        /** Seconds between AI decisions for Easy, Normal, Hard. */
        val THINK_SECONDS = floatArrayOf(3.2f, 1.7f, 0.9f)
        const val HINT_SECONDS = 3.5f
    }

    // ---- Island Fleet (pirates) ----------------------------------------------------------
    object Pirates {
        /** Ships under the player's command. */
        const val FLEET_SIZE = 3

        /** Player ship base statistics (sea units: the field is 84 wide and 126 tall). */
        const val SHIP_HP = 80f
        const val SHIP_SPEED = 8.5f
        const val SHIP_RANGE = 20f
        const val SHIP_DAMAGE = 8f
        const val SHIP_RELOAD = 1.5f

        /** Idle ships attack enemies that come this close on their own; 0 turns that off. */
        const val AUTO_ENGAGE_RANGE = 24f
        const val DOCK_REPAIR_PER_SECOND = 4f

        const val FORT_HP = 150f
        const val FORT_RANGE = 24f
        const val FORT_DAMAGE = 6f
        const val FORT_RELOAD = 2f
        const val WALLS_HP_PER_LEVEL = 40f
        const val TOWER_DAMAGE_PER_LEVEL = 3f

        const val SHOT_SPEED = 46f

        /** Aim error of every cannon, radians (total cone). */
        const val SHOT_SPREAD = 0.11f
        const val FIRESHIP_DAMAGE = 28f

        /**
         * Enemy strength budget per wave: BASE + wave * PER_WAVE + wave * wave * ACCELERATION
         * (raider costs 1, corsair 2, fire ship 2, galleon 4).
         */
        const val WAVE_BASE_BUDGET = 2f
        const val WAVE_BUDGET_PER_WAVE = 2f
        const val WAVE_BUDGET_ACCELERATION = 0.07f

        /** Enemy hull growth per wave (0.05 = +5 % each wave). */
        const val ENEMY_HP_GROWTH = 0.05f
        const val SPAWN_SECONDS = 2.4f
        const val WAVE_BONUS_GOLD = 20
        const val WAVE_BONUS_PER_WAVE = 5

        /** Upgrade order: hull, cannons, reload, sails, fort walls, fort tower. */
        val UPGRADE_BASE_COST = intArrayOf(40, 50, 50, 30, 45, 60)
        val UPGRADE_STEP_COST = intArrayOf(30, 35, 35, 25, 30, 40)
        const val MAX_UPGRADE_LEVEL = 5
        const val REPAIR_COST = 30
    }

    // ---- Gomoku ------------------------------------------------------------------------
    object Gomoku {
        /** Board is SIZE x SIZE crossings (15 is the standard; 13 gives larger stones). */
        const val SIZE = 15
    }

    // ---- Atoms -------------------------------------------------------------------------
    object Atoms {
        /** The game ends when the ring holds more atoms than this. */
        const val RING_LIMIT = 18
        const val START_ATOMS = 6

        /** A minus arrives every this many moves; a plus at the latest every PLUS_AT_LATEST moves. */
        const val MINUS_EVERY = 20
        const val PLUS_AT_LATEST = 5

        /** The lowest element that is dealt rises by one every this many moves. */
        const val MOVES_PER_ELEMENT_STEP = 40

        /**
         * Scores from which the dark plus and the neutrino appear (the first one is dealt as soon
         * as the score is reached), and the chance of each per dealt piece afterwards, per mille.
         */
        const val DARK_FROM_SCORE = 250L
        const val NEUTRINO_FROM_SCORE = 500L
        const val SPECIAL_PER_MILLE = 25

        /** Animation: seconds a placed piece needs to reach the ring, seconds the atoms take to melt into the new one (later links of a chain are faster), and the rest between two fusions. */
        const val PLACE_SECONDS = 0.15f
        const val FUSE_SECONDS = 0.22f
        const val FUSE_REST_SECONDS = 0.08f
    }

    // ---- Towers (tower defence) --------------------------------------------------------
    object Towers {
        /** Grid columns; the number of rows follows the screen height. */
        const val COLS = 8
        const val LIVES = 15
        const val START_GOLD = 90

        /** Waves per mission: BASE_WAVES + mission number (at most +8). */
        const val BASE_WAVES = 8
        const val WAVE_PAUSE_SECONDS = 7f
        const val WAVE_BONUS = 12

        /** Per tower type (gun, sniper, pulse, frost, rocket): price, damage, range in cells, reload seconds. */
        val COST = intArrayOf(30, 55, 60, 45, 90)
        val DAMAGE = floatArrayOf(5f, 24f, 8f, 2f, 17f)
        val RANGE = floatArrayOf(2.3f, 4.2f, 1.9f, 2.2f, 3.4f)
        val RELOAD = floatArrayOf(0.45f, 1.5f, 1.0f, 0.9f, 2.6f)
        const val MAX_LEVEL = 4

        /** Projectile speeds in cells per second: gun bullet, frost shard, rocket at full speed. */
        const val BULLET_SPEED = 15f
        const val SHARD_SPEED = 9f
        const val ROCKET_SPEED = 9.5f

        /** Radius of a rocket explosion and of a frost cloud, in cells. */
        const val BLAST_RADIUS = 1.3f
        const val FROST_RADIUS = 0.95f

        /** Frost: speed factor of a slowed enemy and how long it lasts. */
        const val FROST_SLOW = 0.5f
        const val FROST_SECONDS = 1.8f

        /** Seconds a new tower needs to rise, and a moved tower needs to set up, before it fires. */
        const val BUILD_SECONDS = 0.35f
        const val MOVE_SECONDS = 1.5f

        /** Enemy toughness: base, growth per wave (linear and squared) and per mission. */
        const val BASE_HP = 12f
        const val HP_PER_WAVE = 0.3f
        const val HP_WAVE_SQUARED = 0.035f
        const val HP_PER_MISSION = 0.17f
    }

    // ---- Star Guard (space shooter) ----------------------------------------------------
    object Invaders {
        const val LIVES = 3
        const val MAX_LIVES = 5

        /** Highest weapon level = most shots fired at once. */
        const val MAX_WEAPON = 12

        /** Field units: the field is 100 wide. Speeds in units per second. */
        const val SHIP_SPEED = 300f
        const val FIRE_SECONDS = 0.24f
        const val SHOT_SPEED = 150f
        const val BULLET_SPEED = 42f
        const val DIVE_SPEED = 52f

        /** Hull points (of 100) lost per enemy bullet and per collision. */
        const val BULLET_DAMAGE = 22f
        const val RAM_DAMAGE = 38f

        /** Beams: hull points lost, seconds a column is marked before the beam fires, seconds it burns. */
        const val LASER_DAMAGE = 30f
        const val LASER_WARN_SECONDS = 0.95f
        const val LASER_FIRE_SECONDS = 0.45f

        /**
         * How long enemies wait between attacks, per difficulty (Easy, Normal, Hard), as a factor.
         * Higher means fewer bullets on screen. 1.2.0 used 1.35, 1.0 and 0.75.
         */
        val FIRE_PAUSE = floatArrayOf(1.6f, 1.3f, 0.8f)

        /** Seconds before a dropped bomb bursts into a ring of bullets. */
        const val BOMB_FUSE_SECONDS = 1.35f

        /** Chance in percent that a destroyed enemy drops a gift, and how fast gifts fall. */
        const val GIFT_PERCENT = 16
        const val GIFT_FALL_SPEED = 24f
        const val SHIELD_SECONDS = 8f
        const val DOUBLE_SECONDS = 12f

        /** Enemy toughness added per wave, a boss every BOSS_EVERY waves, coins per cleared wave x wave. */
        const val HP_PER_WAVE = 0.1f
        const val BOSS_EVERY = 5
        const val WAVE_BONUS = 5
    }
// ---- Xonix ------------------------------------------------------------------------
    object Xonix {
        /** Columns of the field; the rows follow the screen between MIN_ROWS and MAX_ROWS (ROWS before the layout is known). */
        const val COLS = 36
        const val ROWS = 56
        const val MIN_ROWS = 40
        const val MAX_ROWS = 72

        /** Thickness of the starting land frame, cells. */
        const val BORDER = 2
        const val LIVES = 3

        /** Share of the sea that must be claimed to finish a level. */
        const val TARGET_PERCENT = 75

        /** Speeds in cells per second. Balls get faster each level up to the maximum. */
        const val PLAYER_SPEED = 15f
        const val BALL_SPEED = 8f
        const val BALL_SPEED_PER_LEVEL = 0.5f
        const val BALL_SPEED_MAX = 16f

        /** Invulnerability after a level starts or a life is lost, seconds. */
        const val SAFE_SECONDS = 1.5f

        /** How often land hunters recompute their route to the player, seconds. */
        const val HUNTER_REPATH_SECONDS = 0.25f
    }

// ---- Flood --------------------------------------------------------------------------
    object Flood {
        /** Moves allowed on top of what the built-in solver needs, per difficulty (Easy, Normal, Hard). */
        val SPARE_MOVES = intArrayOf(6, 3, 1)

        /** The colour wave: seconds per cell of distance from the corner, and the longest a wave may take. */
        const val WAVE_STEP_SECONDS = 0.025f
        const val WAVE_MAX_SECONDS = 0.45f
    }

// ---- Chomp (maze chase) -------------------------------------------------------------
    object Chomp {
        /** Maze columns (junctions every 3 tiles); the rows follow the screen. */
        const val COLS = 21

        /** Chance that a corridor is removed while the maze is generated (more = bigger walls). */
        const val REMOVE_CHANCE = 0.62f
        const val LIVES = 3
        const val EXTRA_LIFE_SCORE = 10_000L

        /** Speeds in tiles per second. Chasers: base x factor per difficulty, growing a little per level. */
        const val PLAYER_SPEED = 7.6f
        const val CHASER_SPEED = 7.3f
        val CHASER_SPEED_FACTOR = floatArrayOf(0.82f, 0.94f, 1.04f)
        const val EYES_SPEED = 15f

        /** Pale time after a power pellet per difficulty, how much it shrinks per level, and its minimum. */
        val FRIGHT_SECONDS = floatArrayOf(8f, 6.5f, 5f)
        const val FRIGHT_LOSS_PER_LEVEL = 0.5f
        const val FRIGHT_MIN = 1.5f

        /** Scatter, chase, scatter, chase... seconds; after the table the chasers chase for good. */
        val MODE_SECONDS = floatArrayOf(7f, 20f, 7f, 20f, 5f, 20f, 5f)

        /** When each chaser hatches after a life starts (seconds, x 1.4 on Easy, x 0.7 on Hard). */
        val RELEASE_SECONDS = floatArrayOf(0.5f, 2.5f, 6f, 10f)

        /** Points. A chaser is worth 200, then 400, 800, 1600 within one power pellet. */
        const val PELLET_POINTS = 10
        const val POWER_POINTS = 50
        const val CHASER_POINTS = 200
        const val BONUS_POINTS = 100
        const val BONUS_SECONDS = 9f

        /** Pauses: before a life starts, the caught animation, the cleared-maze animation. */
        const val READY_SECONDS = 1.6f
        const val DEATH_SECONDS = 1.3f
        const val CLEAR_SECONDS = 1.6f
    }

    object Tanks {
        /** Tank lives at the start (a star upgrade is lost with a life). */
        const val LIVES = 3

        /** Enemy tanks per stage and how many may be on the field at once per difficulty. */
        const val ENEMIES_PER_STAGE = 20
        val MAX_ON_FIELD = intArrayOf(3, 4, 5)

        /** Speeds in half-block cells per second. Enemy kinds: basic, fast, power, armour. */
        const val PLAYER_SPEED = 5.2f
        val ENEMY_SPEED = floatArrayOf(3.0f, 5.6f, 3.8f, 3.2f)
        val ENEMY_SPEED_FACTOR = floatArrayOf(0.8f, 1f, 1.12f)
        const val SHELL_SPEED = 13f
        const val SHELL_SPEED_FAST = 20f

        /** Seconds between shots: the player, and each enemy kind (x 0.8..1.3 at random). */
        const val PLAYER_RELOAD = 0.3f
        val ENEMY_RELOAD = floatArrayOf(1.6f, 1.4f, 1.0f, 1.3f)

        /**
         * Enemy behaviour per difficulty: seconds an enemy roams, then seconds it hunts the player
         * before it heads for the headquarters (each enemy x 0.7..1.3), how often a hunter follows
         * the shortest way when it turns, the chance per cell of turning while the way ahead is
         * open, and random shots per second.
         */
        val ROAM_SECONDS = floatArrayOf(20f, 12f, 7f)
        val HUNT_SECONDS = floatArrayOf(14f, 10f, 7f)
        val FOCUS = floatArrayOf(0.3f, 0.45f, 0.6f)
        const val TURN_CHANCE = 0.12f

        /** Enemies aim at the headquarters only from this close (cells); further away they just roam and shoot. */
        const val BASE_SIGHT = 9
        val RANDOM_FIRE_PER_SECOND = floatArrayOf(0.3f, 0.7f, 1.0f)

        /** Points per enemy kind and for picking up a bonus. */
        val POINTS = intArrayOf(100, 200, 300, 400)
        const val BONUS_POINTS = 500

        /** Timers in seconds. */
        const val SPAWN_SECONDS = 1.0f
        const val SPAWN_EVERY_SECONDS = 3.0f
        const val SPAWN_SHIELD_SECONDS = 3f
        const val RESPAWN_SECONDS = 1.2f
        const val HELMET_SECONDS = 10f
        const val CLOCK_SECONDS = 8f
        const val SHOVEL_SECONDS = 15f
        const val BONUS_SECONDS = 12f
        const val CLEAR_SECONDS = 2.5f
    }

    object Arena {
        /** Arena size in world units and the width of the view across the screen. */
        const val SIZE = 3600f
        const val VIEW_WIDTH = 760f

        /** Radius of the pentagon nest in the middle. */
        const val NEST_RADIUS = 520f

        /** Tanks: radius at level 1, speed (units/s), how fast the speed follows the stick, recoil per shot. */
        const val TANK_RADIUS = 24f
        const val TANK_SPEED = 165f
        const val GRIP = 6f
        const val RECOIL = 9f

        /** Bullets: speed (units/s), lifetime (s), base reload (s). Stats change all three. */
        const val BULLET_SPEED = 270f
        const val BULLET_SECONDS = 2.0f
        const val RELOAD_SECONDS = 0.6f

        /** Experience needed for level L: XP_SCALE * (L - 1) ^ XP_POWER (level 45 is about 23 000). */
        const val XP_SCALE = 3.2f
        const val XP_POWER = 2.35f

        /** A kill gives this share of the victim's score, at least KILL_MIN_XP. */
        const val KILL_SHARE = 0.5f
        const val KILL_MIN_XP = 40

        /** Seconds: protection at the start (ends when you shoot), quiet time before fast healing, shape respawn. */
        const val SPAWN_SHIELD_SECONDS = 8f
        const val QUIET_SECONDS = 12f
        const val SHAPE_RESPAWN_SECONDS = 0.35f

        /** Bots per difficulty: how many, highest start level, level lead over the player when they come back. */
        val BOTS = intArrayOf(5, 7, 9)
        val START_BOT_LEVEL = intArrayOf(3, 6, 8)
        val BOT_LEVEL_LEAD = intArrayOf(-4, 0, 4)
        const val BOT_RESPAWN_SECONDS = 6f
        const val BOT_SPAWN_DISTANCE = 1100f

        /**
         * Bot skill per difficulty: aim wobble, how far they lead a moving target (0..1), how much
         * nearer the player seems when they pick a target (lower = more focus on you), and the
         * health share below which they stop picking fights. Below FLEE_HEALTH they run.
         */
        val AIM_NOISE = floatArrayOf(1.8f, 0.8f, 0.35f)
        val LEAD = floatArrayOf(0f, 0.6f, 1f)
        val PLAYER_FOCUS = floatArrayOf(1.4f, 1f, 0.85f)
        val FIGHT_HEALTH = floatArrayOf(0.6f, 0.45f, 0.3f)
        const val FLEE_HEALTH = 0.3f

        /** Bots leave the player alone below this level unless the player shoots them; a hit bot hunts its shooter this long. */
        val MERCY_LEVEL = intArrayOf(8, 5, 3)
        const val ANGER_SECONDS = 6f
    }

//GAMES//
}
