package com.example.xephinh

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaPlayer
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.Toast
import java.util.*
import kotlin.math.min

class MainActivity : AppCompatActivity(), GameView.GameListener {
    private lateinit var gameView: GameView
    private lateinit var scoreTextView: TextView
    private lateinit var timerTextView: TextView
    private lateinit var upcomingPiecesLayout: LinearLayout
    private lateinit var dbHelper: DatabaseHelper
    private lateinit var username: String
    private val handler = Handler(Looper.getMainLooper())
    private var timeInSeconds = 0L
    private val timerRunnable = object : Runnable {
        override fun run() {
            timeInSeconds++
            val minutes = timeInSeconds / 60
            val seconds = timeInSeconds % 60
            timerTextView.text = "Thời gian: ${String.format("%02d:%02d", minutes, seconds)}"
            handler.postDelayed(this, 1000)
        }
    }

    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        username = intent.getStringExtra("USERNAME") ?: "Guest"
        dbHelper = DatabaseHelper(this)

        gameView = findViewById(R.id.gameView)
        scoreTextView = findViewById(R.id.scoreTextView)
        timerTextView = findViewById(R.id.timerTextView)
        upcomingPiecesLayout = findViewById(R.id.upcomingPiecesLayout)

        gameView.setGameListener(this)
        gameView.setUpcomingPiecesLayout(upcomingPiecesLayout)
        gameView.startGame()

        // Start timer
        handler.post(timerRunnable)

        // Set button listeners
        findViewById<Button>(R.id.leftButton).setOnClickListener { gameView.movePiece(-1) }
        findViewById<Button>(R.id.rightButton).setOnClickListener { gameView.movePiece(1) }
        findViewById<Button>(R.id.rotateButton).setOnClickListener { gameView.rotatePiece() }
        findViewById<Button>(R.id.downButton).setOnClickListener { gameView.dropPiece() }
    }

    override fun onScoreChanged(score: Int) {
        runOnUiThread { scoreTextView.text = "Điểm: $score" }
    }

    override fun onGameOver() {
        runOnUiThread {
            Toast.makeText(this, "Thua rồi huhu! Chơi lại nhé", Toast.LENGTH_SHORT).show()
            val finalScore = scoreTextView.text.toString().replace("Điểm: ", "").toInt()
            dbHelper.saveHighScore(username, finalScore)
            handler.removeCallbacks(timerRunnable)
            timeInSeconds = 0L
            timerTextView.text = "Thời gian: 00:00"

            // Chuyển sang GameOverActivity
            val intent = Intent(this, GameOverActivity::class.java)
            intent.putExtra("FINAL_SCORE", finalScore)
            intent.putExtra("USERNAME", username)
            startActivity(intent)
            finish() // Đóng MainActivity
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        gameView.cleanup()
        handler.removeCallbacks(timerRunnable)
    }
}

class PiecePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {
    private var tetromino: GameView.Tetromino? = null
    private val paint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    private var cellSize = 0f

    fun setTetromino(tetromino: GameView.Tetromino?) {
        this.tetromino = tetromino
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = minOf(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec)) / 4
        setMeasuredDimension(size * 4, size * 4)
        cellSize = size.toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        tetromino?.let { piece ->
            paint.color = piece.color
            paint.setShadowLayer(10f, 0f, 0f, piece.color)
            piece.shape.forEachIndexed { i, row ->
                row.forEachIndexed { j, value ->
                    if (value == 1) {
                        val x = j * cellSize + 2
                        val y = i * cellSize + 2
                        val rect = RectF(x, y, x + cellSize - 4, y + cellSize - 4)
                        canvas.drawRoundRect(rect, 8f, 8f, paint)
                    }
                }
            }
            paint.clearShadowLayer()
        }
    }
}

class GameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {
    private var particles = mutableListOf<Particle>()
    private lateinit var mediaPlayer: MediaPlayer
    private lateinit var clearSound: MediaPlayer
    private lateinit var gameOverSound: MediaPlayer
    private lateinit var explosionSound: MediaPlayer
    private lateinit var dropSound: MediaPlayer
    private val board = Array(20) { Array(10) { 0 } }
    private var currentPiece: Tetromino? = null
    private val upcomingPieces = LinkedList<Tetromino>()
    private var pieceX = 0
    private var pieceY = 0
    private var score = 0
    private var isGameOver = false
    private var gameListener: GameListener? = null
    private val paint = Paint()
    private var cellSize = 0f
    private var offsetX = 0f
    private var offsetY = 0f
    private var gameAreaWidth = 0f
    private lateinit var handler: Handler
    private val updateRunnable = object : Runnable {
        override fun run() {
            if (!isGameOver && currentPiece != null) {
                if (canMove(pieceX, pieceY + 1)) {
                    pieceY++
                } else {
                    placePiece()
                }
                invalidate()
                handler.postDelayed(this, 1000) // 1000ms = 1 giây
            }
        }
    }
    private lateinit var upcomingPiecesLayout: LinearLayout

    init {
        paint.style = Paint.Style.FILL
        paint.isAntiAlias = true
        handler = Handler(Looper.getMainLooper())
        initializeSounds()
        repeat(3) { upcomingPieces.add(Tetromino.random()) }
    }

    fun setUpcomingPiecesLayout(layout: LinearLayout) {
        upcomingPiecesLayout = layout
        updateUpcomingPiecesLayout()
    }

    private fun updateUpcomingPiecesLayout() {
        upcomingPiecesLayout.removeAllViews()
        upcomingPieces.forEach { tetromino ->
            val previewView = PiecePreviewView(context).apply {
                setTetromino(tetromino)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(8, 8, 8, 8)
                }
            }
            upcomingPiecesLayout.addView(previewView)
        }
    }

    fun startGame() {
        board.forEach { row -> Arrays.fill(row, 0) }
        score = 0
        isGameOver = false
        gameListener?.onScoreChanged(0)
        upcomingPieces.clear()
        repeat(3) { upcomingPieces.add(Tetromino.random()) }
        spawnNewPiece()
        mediaPlayer.start()
        particles.clear()
        handler.post(updateRunnable) // Bắt đầu tự động rớt
        invalidate()
    }

    private fun spawnNewPiece() {
        currentPiece = upcomingPieces.removeFirst()
        upcomingPieces.add(Tetromino.random())
        pieceX = board[0].size / 2 - currentPiece!!.shape[0].size / 2
        pieceY = 0

        if (!canMove(pieceX, pieceY)) {
            isGameOver = true
            gameOverSound.start()
            gameListener?.onGameOver()
        } else {
            updateUpcomingPiecesLayout()
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Tính cellSize dựa trên chiều rộng của GameView (10 cột)
        cellSize = w / 10f  // Chia cho 10 để bảng chiếm toàn bộ chiều rộng
        // Đảm bảo chiều cao đủ cho 20 hàng, nếu không thì điều chỉnh cellSize
        if (cellSize * 20 > h) {
            cellSize = h / 20f  // Nếu chiều cao không đủ, ưu tiên chiều cao
        }
        // Đặt offsetX và offsetY để bảng sát khung
        offsetX = 0f
        offsetY = 0f  // Loại bỏ offsetY để bảng sát đỉnh
        gameAreaWidth = w.toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Vẽ lưới
        paint.color = Color.argb(200, 66, 165, 245)  // Tăng alpha từ 50 lên 200 để rõ nét hơn
        paint.strokeWidth = 3f  // Tăng độ dày đường kẻ từ 1f lên 3f
        for (i in 0 until 20) {
            for (j in 0 until 10) {
                val x = offsetX + j * cellSize
                val y = offsetY + i * cellSize
                canvas.drawLine(x, y, x + cellSize, y, paint)  // Đường ngang
                canvas.drawLine(x, y, x, y + cellSize, paint)  // Đường dọc
            }
        }

        // Vẽ các khối trên bảng
        for (i in 0 until 20) {
            for (j in 0 until 10) {
                if (board[i][j] != 0) {
                    val x = offsetX + j * cellSize
                    val y = offsetY + i * cellSize
                    paint.color = when (board[i][j]) {
                        1 -> Color.rgb(0, 240, 240)
                        2 -> Color.rgb(0, 0, 240)
                        3 -> Color.rgb(240, 160, 0)
                        4 -> Color.rgb(240, 240, 0)
                        5 -> Color.rgb(0, 240, 0)
                        6 -> Color.rgb(160, 0, 240)
                        7 -> Color.rgb(240, 0, 0)
                        else -> Color.TRANSPARENT
                    }
                    val rect = RectF(x + 2, y + 2, x + cellSize - 2, y + cellSize - 2)
                    paint.setShadowLayer(10f, 0f, 0f, paint.color)
                    canvas.drawRoundRect(rect, 8f, 8f, paint)
                    paint.clearShadowLayer()
                }
            }
        }

        // Vẽ khối hiện tại
        currentPiece?.let { piece ->
            paint.color = piece.color
            piece.shape.forEachIndexed { i, row ->
                row.forEachIndexed { j, value ->
                    if (value == 1) {
                        val x = offsetX + (pieceX + j) * cellSize
                        val y = offsetY + (pieceY + i) * cellSize
                        val rect = RectF(x + 2, y + 2, x + cellSize - 2, y + cellSize - 2)
                        paint.setShadowLayer(10f, 0f, 0f, paint.color)
                        canvas.drawRoundRect(rect, 8f, 8f, paint)
                        paint.clearShadowLayer()
                    }
                }
            }
        }

        // Vẽ hiệu ứng particle
        particles.forEach { particle ->
            paint.color = particle.color
            paint.alpha = particle.alpha
            canvas.drawCircle(particle.x, particle.y, particle.size, paint)
        }

        particles = particles.filter { particle ->
            particle.update()
            particle.isAlive()
        }.toMutableList()

        if (particles.isNotEmpty()) {
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                when {
                    y < height / 3 -> rotatePiece()
                    x < width / 2 -> movePiece(-1)
                    else -> movePiece(1)
                }
            }
        }
        return true
    }

    fun movePiece(dx: Int) {
        if (canMove(pieceX + dx, pieceY)) {
            pieceX += dx
            invalidate()
        }
    }

    fun rotatePiece() {
        currentPiece?.let { piece ->
            val rotated = piece.getRotated()
            if (canMove(pieceX, pieceY, rotated.shape)) {
                currentPiece = rotated
                invalidate()
            }
        }
    }

    private fun canMove(newX: Int, newY: Int, shape: Array<Array<Int>> = currentPiece!!.shape): Boolean {
        shape.forEachIndexed { i, row ->
            row.forEachIndexed { j, value ->
                if (value == 1) {
                    val x = newX + j
                    val y = newY + i
                    if (y < 0 || y >= board.size || x < 0 || x >= board[0].size || (y >= 0 && board[y][x] != 0)) {
                        return false
                    }
                }
            }
        }
        return true
    }

    fun setGameListener(listener: GameListener) {
        gameListener = listener
    }

    fun dropPiece() {
        dropSound.start()
        while (canMove(pieceX, pieceY + 1)) {
            pieceY++
        }
        placePiece()
        handler.removeCallbacks(updateRunnable) // Dừng tự động khi người dùng nhấn drop
        spawnNewPiece() // Tạo khối mới sau khi drop
        handler.post(updateRunnable) // Tiếp tục tự động rớt
        invalidate()
    }

    private fun placePiece() {
        currentPiece?.shape?.forEachIndexed { i, row ->
            row.forEachIndexed { j, value ->
                if (value == 1) {
                    val x = pieceX + j
                    val y = pieceY + i
                    if (y >= 0) board[y][x] = currentPiece!!.colorId
                }
            }
        }

        val rowsCleared = clearFullRows()
        if (rowsCleared > 0) {
            score += rowsCleared * 100
            gameListener?.onScoreChanged(score)
        }

        spawnNewPiece()
    }

    private fun createExplosionParticles(row: Int) {
        val particlesPerBlock = 5
        for (col in 0 until 10) {
            val color = board[row][col]
            if (color != 0) {
                val baseX = offsetX + col * cellSize + cellSize / 2
                val baseY = offsetY + row * cellSize + cellSize / 2
                repeat(particlesPerBlock) {
                    val angle = Random().nextFloat() * 2 * Math.PI.toFloat()
                    val speed = 5f + Random().nextFloat() * 5
                    particles.add(
                        Particle(
                            x = baseX,
                            y = baseY,
                            dx = (speed * Math.cos(angle.toDouble())).toFloat(),
                            dy = (speed * Math.sin(angle.toDouble())).toFloat(),
                            alpha = 255,
                            color = when (color) {
                                1 -> Color.rgb(0, 240, 240)
                                2 -> Color.rgb(0, 0, 240)
                                3 -> Color.rgb(240, 160, 0)
                                4 -> Color.rgb(240, 240, 0)
                                5 -> Color.rgb(0, 240, 0)
                                6 -> Color.rgb(160, 0, 240)
                                else -> Color.rgb(240, 0, 0)
                            },
                            size = cellSize / 3
                        )
                    )
                }
            }
        }
        explosionSound.start()
    }

    private fun initializeSounds() {
        mediaPlayer = MediaPlayer.create(context, R.raw.background_music).apply {
            isLooping = true
            setVolume(0.5f, 0.5f)
        }
        clearSound = MediaPlayer.create(context, R.raw.clear_sound)
        gameOverSound = MediaPlayer.create(context, R.raw.game_over_sound)
        explosionSound = MediaPlayer.create(context, R.raw.explosion)
        dropSound = MediaPlayer.create(context, R.raw.drop_sound)
    }

    private fun clearFullRows(): Int {
        var rowsCleared = 0
        val rowsToClear = mutableListOf<Int>()
        for (i in board.size - 1 downTo 0) {
            if (board[i].all { it != 0 }) {
                rowsToClear.add(i)
                rowsCleared++
            }
        }
        rowsToClear.forEach { row -> createExplosionParticles(row) }
        if (rowsCleared > 0) clearSound.start()
        rowsToClear.forEach { row ->
            for (j in row downTo 1) board[j] = board[j - 1]
            board[0] = Array(10) { 0 }
        }
        return rowsCleared
    }

    fun cleanup() {
        mediaPlayer.apply { stop(); release() }
        clearSound.release()
        gameOverSound.release()
        explosionSound.release()
        dropSound.release()
        handler.removeCallbacks(updateRunnable) // Dừng tự động rớt khi đóng
    }

    interface GameListener {
        fun onScoreChanged(score: Int)
        fun onGameOver()
    }

    data class Tetromino(
        val shape: Array<Array<Int>>,
        val color: Int,
        val colorId: Int
    ) {
        companion object {
            private val I_COLOR = Color.rgb(0, 240, 240)
            private val J_COLOR = Color.rgb(0, 0, 240)
            private val L_COLOR = Color.rgb(240, 160, 0)
            private val O_COLOR = Color.rgb(240, 240, 0)
            private val S_COLOR = Color.rgb(0, 240, 0)
            private val T_COLOR = Color.rgb(160, 0, 240)
            private val Z_COLOR = Color.rgb(240, 0, 0)

            fun random(): Tetromino = when ((0..6).random()) {
                0 -> createI()
                1 -> createJ()
                2 -> createL()
                3 -> createO()
                4 -> createS()
                5 -> createT()
                else -> createZ()
            }

            private fun createI() = Tetromino(arrayOf(arrayOf(1, 1, 1, 1)), I_COLOR, 1)
            private fun createJ() = Tetromino(arrayOf(arrayOf(1, 0, 0), arrayOf(1, 1, 1)), J_COLOR, 2)
            private fun createL() = Tetromino(arrayOf(arrayOf(0, 0, 1), arrayOf(1, 1, 1)), L_COLOR, 3)
            private fun createO() = Tetromino(arrayOf(arrayOf(1, 1), arrayOf(1, 1)), O_COLOR, 4)
            private fun createS() = Tetromino(arrayOf(arrayOf(0, 1, 1), arrayOf(1, 1, 0)), S_COLOR, 5)
            private fun createT() = Tetromino(arrayOf(arrayOf(0, 1, 0), arrayOf(1, 1, 1)), T_COLOR, 6)
            private fun createZ() = Tetromino(arrayOf(arrayOf(1, 1, 0), arrayOf(0, 1, 1)), Z_COLOR, 7)
        }

        fun getRotated(): Tetromino {
            val rows = shape.size
            val cols = shape[0].size
            val rotated = Array(cols) { Array(rows) { 0 } }
            for (i in shape.indices) for (j in shape[0].indices) rotated[j][rows - 1 - i] = shape[i][j]
            return Tetromino(rotated, color, colorId)
        }
    }

    data class Particle(
        var x: Float, var y: Float, var dx: Float, var dy: Float,
        var alpha: Int, val color: Int, val size: Float
    ) {
        fun update(): Particle {
            x += dx
            y += dy
            dy += 0.5f
            alpha = (alpha * 0.95).toInt()
            return this
        }

        fun isAlive() = alpha > 0
    }
}