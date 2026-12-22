package com.yugilux.jarvisvoz

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Small, on-device factual memory. Nothing is uploaded unless included in an AI prompt. */
class JarvisMemory(context: Context) : SQLiteOpenHelper(context, "jarvis_memory.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, memory_key TEXT NOT NULL UNIQUE, memory_value TEXT NOT NULL, category TEXT NOT NULL, updated_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is intentionally minimal. Future migrations must preserve saved memories.
    }

    fun remember(key: String, value: String, category: String = "fact"): String {
        val cleanKey = key.trim().take(100)
        val cleanValue = value.trim().take(1200)
        require(cleanKey.isNotBlank() && cleanValue.isNotBlank()) { "Memória vazia não foi salva." }
        val values = ContentValues().apply {
            put("memory_key", cleanKey)
            put("memory_value", cleanValue)
            put("category", category.take(40))
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("memories", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return "Memória salva no aparelho: $cleanKey."
    }

    fun search(query: String): String {
        val q = query.trim().take(100)
        val rows = readableDatabase.query(
            "memories", arrayOf("memory_key", "memory_value"),
            "memory_key LIKE ? OR memory_value LIKE ?", arrayOf("%$q%", "%$q%"),
            null, null, "updated_at DESC", "8"
        )
        rows.use {
            if (!it.moveToFirst()) return "Nenhuma memória correspondente foi encontrada."
            val items = ArrayList<String>()
            do { items.add("${it.getString(0)}: ${it.getString(1)}") } while (it.moveToNext())
            return items.joinToString("\n")
        }
    }

    fun recentForPrompt(): String {
        val rows = readableDatabase.query(
            "memories", arrayOf("memory_key", "memory_value"), null, null,
            null, null, "updated_at DESC", "12"
        )
        rows.use {
            if (!it.moveToFirst()) return "Ainda não há memórias salvas."
            val items = ArrayList<String>()
            do { items.add("- ${it.getString(0)}: ${it.getString(1)}") } while (it.moveToNext())
            return items.joinToString("\n")
        }
    }
}
