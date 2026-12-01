package com.vislupus.pocketarcade.games.board

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.vislupus.pocketarcade.R
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.engine.GameInfo
import com.vislupus.pocketarcade.engine.GameOption
import com.vislupus.pocketarcade.engine.GameScreen
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Job
import kotlin.math.floor

/**
 * Shared shell for two-sided board games: opponent choice (three AI levels or a second player
 * on the same phone), AI turns computed off the main thread, hints from the strongest AI,
 * a status line, the square board area and win counting.
 * Side 0 always moves first and is the human in games against the AI.
 */
abstract class BoardScreen(info: GameInfo) : GameScreen(info) {
    protected val oppOpt = GameOption(
        "opponent", R.string.opt_opponent,
        intArrayOf(R.string.diff_easy, R.string.diff_normal, R.string.diff_hard, R.string.opp_two_players), 1,
    )
    override val options: List<GameOption> get() = listOf(oppOpt)
    override val hasHint = true
    override val hasUndo = true
    override val mode: String get() = "o" + opt(oppOpt)

    protected val vsAi: Boolean get() = opt(oppOpt) < 3
    protected var thinking = false
        private set
    private var job: Job? = null
    private var ticket = 0

    /** The AI's answer waits here until the player's move has finished animating. */
    private var reply: Any? = null
    private var replyReady = false
    private var replyWait = 0f
    private var pulse = 0f

    /** Per-game animation hooks; the shell adds the pacing of the AI's reply on top. */
    protected open fun updateBoard(dt: Float) {}
    protected open fun boardAnimating(): Boolean = false

    final override fun animating(): Boolean = boardAnimating() || replyReady || thinking

    final override fun updatePlay(dt: Float) {
        updateBoard(dt)
        if (thinking) pulse += dt
        if (replyWait > 0f) replyWait -= dt
        // The reply is played as its own beat: never before the previous move has settled.
        if (replyReady && replyWait <= 0f && !boardAnimating()) {
            val move = reply
            replyReady = false
            reply = null
            thinking = false
            if (!over) {
                playMove(move)
                ui.haptic(Host.HAPTIC_TICK)
                afterMove()
            }
        }
    }

    /** Square area for the board, below the status line. */
    protected val board = RectF()
    private var statusY = 0f

    protected abstract fun turn(): Int

    /** -2 = game continues, -1 = draw, 0 or 1 = that side won. */
    protected abstract fun outcome(): Int

    /**
     * Returns a task that computes the best move for [side] at AI [level] (0..2).
     * The task runs on a worker thread, so it must work on its own copy of the position.
     */
    protected abstract fun aiTask(level: Int, side: Int): () -> Any?
    protected abstract fun playMove(move: Any?)
    protected abstract fun showHint(move: Any?)
    protected abstract fun resultDetail(): String
    protected open fun refreshStats() {}

    protected fun wins(): Int = store.getState(info.id, KEY_WINS)?.toIntOrNull() ?: 0

    protected fun cancelAi() {
        job?.cancel()
        job = null
        ticket++
        thinking = false
        replyReady = false
        reply = null
    }

    override fun onExit() = cancelAi()

    /** Call after every move (human or AI): ends the game or hands the turn to the AI. */
    protected fun afterMove() {
        refreshStats()
        val o = outcome()
        if (o != -2) {
            cancelAi()
            val title: String
            if (o == -1) {
                title = texts.get(R.string.result_draw)
            } else if (vsAi) {
                title = texts.get(if (o == 0) R.string.result_you_win else R.string.result_you_lose)
                if (o == 0) {
                    val w = wins() + 1
                    store.putState(info.id, KEY_WINS, w.toString())
                    headline(w.toLong())
                }
            } else {
                title = texts.get(if (o == 0) R.string.result_p1_wins else R.string.result_p2_wins)
            }
            finish(title, resultDetail(), -1)
            return
        }
        if (vsAi && turn() == 1) requestAi()
        app.host.invalidate()
    }

    private fun requestAi() {
        cancelAi()
        thinking = true
        pulse = 0f
        replyWait = if (motion) AppConfig.BOARD_REPLY_SECONDS else 0f
        val mine = ++ticket
        val task = aiTask(opt(oppOpt), 1)
        job = app.host.runAsync(task) { move ->
            if (mine == ticket && !over) {
                reply = move
                replyReady = true
                app.host.invalidate()
            }
        }
    }

    /** True when the human may act now. */
    protected fun humanTurn(): Boolean = !thinking && !over && (!vsAi || turn() == 0)

    override fun onHint() {
        if (!humanTurn()) return
        val mine = ++ticket
        val side = turn()
        val task = aiTask(2, side)
        job = app.host.runAsync(task) { move ->
            if (mine == ticket && !over && turn() == side) {
                if (move == null) toast(texts.get(R.string.hint_none)) else showHint(move)
                app.host.invalidate()
            }
        }
    }

    override fun layoutPlay() {
        val status = ui.sp(15f) * 2.2f
        val side = floor(minOf(play.width(), play.height() - status))
        val left = play.left + (play.width() - side) / 2f
        val top = play.top + status + (play.height() - status - side) / 2f
        board.set(left, top, left + side, top + side)
        statusY = top - status / 2f
        layoutBoard()
    }

    protected open fun layoutBoard() {}

    protected fun drawStatus(c: Canvas, color0: Int, color1: Int) {
        val pal = ui.pal
        val t = turn()
        val text = when {
            over -> ""
            thinking -> texts.get(R.string.status_thinking)
            vsAi -> texts.get(R.string.status_your_move)
            else -> texts.get(if (t == 0) R.string.status_p1 else R.string.status_p2)
        }
        if (text.isEmpty()) return
        val size = ui.sp(15f)
        val tw = ui.measure(text, size, true)
        val r = size * 0.42f
        val x = board.centerX() - (tw + r * 3f) / 2f
        // While the opponent thinks, its marker breathes.
        val k = if (thinking) 1f + 0.18f * kotlin.math.sin(pulse * 7f) else 1f
        ui.ball(c, x + r, statusY, r * k, if ((if (thinking) 1 else t) == 0) color0 else color1)
        ui.text(c, text, x + r * 3f, statusY, size, pal.text, Paint.Align.LEFT, true)
    }

    companion object {
        const val KEY_WINS = "wins"
    }
}
