package com.vislupus.pocketarcade.games

import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.engine.GameInfo
import com.vislupus.pocketarcade.games.arena.ArenaScreen
import com.vislupus.pocketarcade.games.atoms.AtomsScreen
import com.vislupus.pocketarcade.games.blocks.BlocksScreen
import com.vislupus.pocketarcade.games.cells.CellsScreen
import com.vislupus.pocketarcade.games.chomp.ChompScreen
import com.vislupus.pocketarcade.games.checkers.CheckersScreen
import com.vislupus.pocketarcade.games.dots.DotsScreen
import com.vislupus.pocketarcade.games.flood.FloodScreen
import com.vislupus.pocketarcade.games.gomoku.GomokuScreen
import com.vislupus.pocketarcade.games.hex.HexScreen
import com.vislupus.pocketarcade.games.invaders.InvadersScreen
import com.vislupus.pocketarcade.games.xonix.XonixScreen
import com.vislupus.pocketarcade.games.masyu.MasyuScreen
import com.vislupus.pocketarcade.games.pirates.PiratesScreen
import com.vislupus.pocketarcade.games.reversi.ReversiScreen
import com.vislupus.pocketarcade.games.same.SameScreen
import com.vislupus.pocketarcade.games.slice.SliceScreen
import com.vislupus.pocketarcade.games.tanks.TanksScreen
import com.vislupus.pocketarcade.games.towers.TowersScreen
import com.vislupus.pocketarcade.games.untangle.UntangleScreen
import com.vislupus.pocketarcade.ui.theme.GameColors

/** Registry of all games, in home-screen order. Add a game here and it appears on the home grid. */
object Games {
    val BLOCKS = GameInfo("blocks", R.string.game_blocks, R.string.help_blocks, GameColors.PURPLE, R.string.label_score) { BlocksScreen() }

    val SAME = GameInfo("same", R.string.game_same, R.string.help_same, GameColors.RED, R.string.label_score) { SameScreen() }

    val DOTS = GameInfo("dots", R.string.game_dots, R.string.help_dots, GameColors.YELLOW, R.string.label_score) { DotsScreen() }

    val UNTANGLE = GameInfo("untangle", R.string.game_untangle, R.string.help_untangle, GameColors.PINK, R.string.label_level) { UntangleScreen() }

    val HEX = GameInfo("hex", R.string.game_hex, R.string.help_hex, GameColors.ORANGE, R.string.label_score) { HexScreen() }

    val MASYU = GameInfo("masyu", R.string.game_masyu, R.string.help_masyu, GameColors.GREEN, R.string.label_solved) { MasyuScreen() }

    val SLICE = GameInfo("slice", R.string.game_slice, R.string.help_slice, GameColors.TEAL, R.string.label_score) { SliceScreen() }

    val CELLS = GameInfo("cells", R.string.game_cells, R.string.help_cells, GameColors.BLUE, R.string.label_level) { CellsScreen() }

    val PIRATES = GameInfo("pirates", R.string.game_pirates, R.string.help_pirates, GameColors.SEA, R.string.label_wave) { PiratesScreen() }

    val GOMOKU = GameInfo("gomoku", R.string.game_gomoku, R.string.help_gomoku, GameColors.ORANGE, R.string.label_wins) { GomokuScreen() }
    val REVERSI = GameInfo("reversi", R.string.game_reversi, R.string.help_reversi, GameColors.GREEN, R.string.label_wins) { ReversiScreen() }
    val CHECKERS = GameInfo("checkers", R.string.game_checkers, R.string.help_checkers, GameColors.RED, R.string.label_wins) { CheckersScreen() }
    val ATOMS = GameInfo("atoms", R.string.game_atoms, R.string.help_atoms, GameColors.PURPLE, R.string.label_score) { AtomsScreen() }
    val FLOOD = GameInfo("flood", R.string.game_flood, R.string.help_flood, GameColors.PURPLE, R.string.label_solved) { FloodScreen() }
    val CHOMP = GameInfo("chomp", R.string.game_chomp, R.string.help_chomp, GameColors.GREEN, R.string.label_score) { ChompScreen() }
    val XONIX = GameInfo("xonix", R.string.game_xonix, R.string.help_xonix, GameColors.TEAL, R.string.label_score) { XonixScreen() }
    val INVADERS = GameInfo("invaders", R.string.game_invaders, R.string.help_invaders, GameColors.BLUE, R.string.invaders_coins) { InvadersScreen() }
    val TANKS = GameInfo("tanks", R.string.game_tanks, R.string.help_tanks, GameColors.ORANGE, R.string.label_score) { TanksScreen() }
    val ARENA = GameInfo("arena", R.string.game_arena, R.string.help_arena, GameColors.PINK, R.string.label_score) { ArenaScreen() }
    val TOWERS = GameInfo("towers", R.string.game_towers, R.string.help_towers, GameColors.YELLOW, R.string.towers_mission) { TowersScreen() }

    val ALL: List<GameInfo> = listOf(BLOCKS, SAME, DOTS, FLOOD, UNTANGLE, HEX, MASYU, SLICE, XONIX, CHOMP, CELLS, PIRATES, GOMOKU, REVERSI, CHECKERS, ATOMS, TOWERS, INVADERS, TANKS, ARENA)
}
