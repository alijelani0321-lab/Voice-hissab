package com.example.voicecalculator

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedBill(
    val id: Long,
    val date: String,
    val summary: String,
    val grandTotal: Double
)

class LocalDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, "voice_hisaab.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE custom_words (
                word TEXT PRIMARY KEY,
                token TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE bills_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at TEXT NOT NULL,
                summary TEXT NOT NULL,
                grand_total REAL NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS custom_words")
        db.execSQL("DROP TABLE IF EXISTS bills_history")
        onCreate(db)
    }

    fun addCustomWord(word: String, token: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("word", word.lowercase().trim())
            put("token", token.trim())
        }
        db.insertWithOnConflict("custom_words", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAllCustomWords(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val db = readableDatabase
        db.rawQuery("SELECT word, token FROM custom_words", null).use { cursor ->
            while (cursor.moveToNext()) {
                map[cursor.getString(0)] = cursor.getString(1)
            }
        }
        return map
    }

    fun saveBill(summary: String, grandTotal: Double) {
        val db = writableDatabase
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val cv = ContentValues().apply {
            put("created_at", dateStr)
            put("summary", summary)
            put("grand_total", grandTotal)
        }
        db.insert("bills_history", null, cv)
    }

    fun getBillHistory(): List<SavedBill> {
        val list = mutableListOf<SavedBill>()
        val db = readableDatabase
        db.rawQuery(
            "SELECT id, created_at, summary, grand_total FROM bills_history ORDER BY id DESC LIMIT 50",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    SavedBill(
                        id = cursor.getLong(0),
                        date = cursor.getString(1),
                        summary = cursor.getString(2),
                        grandTotal = cursor.getDouble(3)
                    )
                )
            }
        }
        return list
    }
}
