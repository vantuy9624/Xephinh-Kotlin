package com.example.xephinh

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "TetrisDB"
        private const val DATABASE_VERSION = 1
        private const val TABLE_USERS = "users"
        private const val TABLE_SCORES = "scores"
        private const val KEY_ID = "id"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_SCORE = "score"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createUsersTable = """
            CREATE TABLE $TABLE_USERS (
                $KEY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_USERNAME TEXT UNIQUE,
                $KEY_PASSWORD TEXT
            )
        """.trimIndent()
        db.execSQL(createUsersTable)

        val createScoresTable = """
            CREATE TABLE $TABLE_SCORES (
                $KEY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_USERNAME TEXT,
                $KEY_SCORE INTEGER,
                FOREIGN KEY ($KEY_USERNAME) REFERENCES $TABLE_USERS($KEY_USERNAME)
            )
        """.trimIndent()
        db.execSQL(createScoresTable)

        android.util.Log.d("DatabaseHelper", "Tables created: $TABLE_USERS and $TABLE_SCORES")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_USERS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SCORES")
        onCreate(db)
    }

    fun registerUser(username: String, password: String): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(KEY_USERNAME, username)
            put(KEY_PASSWORD, password)
        }
        val result = db.insert(TABLE_USERS, null, values)
        android.util.Log.d("DatabaseHelper", "Insert user result: $result, username: $username")
        db.close()
        return result != -1L
    }

    fun loginUser(username: String, password: String): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_USERS,
            arrayOf(KEY_USERNAME),
            "$KEY_USERNAME = ? AND $KEY_PASSWORD = ?",
            arrayOf(username, password),
            null, null, null
        )
        val exists = cursor.count > 0
        android.util.Log.d("DatabaseHelper", "Login result: $exists, username: $username")
        cursor.close()
        db.close()
        return exists
    }

    fun saveHighScore(username: String, score: Int) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(KEY_USERNAME, username)
            put(KEY_SCORE, score)
        }
        val result = db.insert(TABLE_SCORES, null, values)
        android.util.Log.d("DatabaseHelper", "Insert score result: $result, username: $username, score: $score")
        if (result != -1L) {
            db.execSQL("""
                DELETE FROM $TABLE_SCORES
                WHERE $KEY_ID NOT IN (
                    SELECT $KEY_ID FROM $TABLE_SCORES
                    ORDER BY $KEY_SCORE DESC
                    LIMIT 10
                )
            """.trimIndent())
        }
        db.close()
    }

    fun getHighScores(): List<Pair<String, Int>> {
        val scores = mutableListOf<Pair<String, Int>>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_SCORES,
            arrayOf(KEY_USERNAME, KEY_SCORE),
            null, null, null, null,
            "$KEY_SCORE DESC",
            "10"
        )
        while (cursor.moveToNext()) {
            val username = cursor.getString(cursor.getColumnIndexOrThrow(KEY_USERNAME))
            val score = cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SCORE))
            scores.add(Pair(username, score))
        }
        cursor.close()
        db.close()
        return scores
    }
}