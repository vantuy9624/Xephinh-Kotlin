package com.example.xephinh

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class GameOverActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper
    private lateinit var finalScoreTextView: TextView
    private lateinit var gameOverLeaderboardTextView: TextView
    private lateinit var playAgainButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game_over)

        dbHelper = DatabaseHelper(this)
        finalScoreTextView = findViewById(R.id.finalScoreTextView)
        gameOverLeaderboardTextView = findViewById(R.id.gameOverLeaderboardTextView)
        playAgainButton = findViewById(R.id.playAgainButton)

        // Lấy điểm số và username từ Intent
        val finalScore = intent.getIntExtra("FINAL_SCORE", 0)
        val username = intent.getStringExtra("USERNAME") ?: "Guest"
        finalScoreTextView.text = "Điểm: $finalScore"

        // Lưu điểm số vào database
        dbHelper.saveHighScore(username, finalScore)

        // Cập nhật bảng xếp hạng với Top 10
        updateLeaderboard()

        // Xử lý nút "Chơi lại"
        playAgainButton.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.putExtra("USERNAME", username)
            startActivity(intent)
            finish() // Đóng GameOverActivity
        }
    }

    private fun updateLeaderboard() {
        val highScores = dbHelper.getHighScores().take(10) // Lấy Top 10
        val leaderboardText = StringBuilder("Top 10\n")
        highScores.forEachIndexed { index, (username, score) ->
            leaderboardText.append("${index + 1}. $username: $score\n")
        }
        gameOverLeaderboardTextView.text = leaderboardText.toString()
    }
}