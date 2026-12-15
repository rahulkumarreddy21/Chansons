package com.auralis.player

import android.app.Application
import androidx.room.Room
import com.auralis.player.data.PlayerDatabase
import com.auralis.player.data.AppearancePreferences
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class AuralisApp : Application() {
    val appearance by lazy { AppearancePreferences(this) }
    val database by lazy { Room.databaseBuilder(this, PlayerDatabase::class.java, "auralis.db")
        .addMigrations(object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE playback_state_new (`key` INTEGER NOT NULL PRIMARY KEY, trackUri TEXT, trackId TEXT, title TEXT, artist TEXT, artwork TEXT, positionMs INTEGER NOT NULL, queueJson TEXT NOT NULL, shuffle INTEGER NOT NULL, repeatMode INTEGER NOT NULL)")
                db.execSQL("INSERT INTO playback_state_new (`key`, trackUri, trackId, title, artist, artwork, positionMs, queueJson, shuffle, repeatMode) SELECT `key`, trackUri, trackId, title, artist, artwork, positionMs, '[]', shuffle, repeatMode FROM playback_state")
                db.execSQL("DROP TABLE playback_state")
                db.execSQL("ALTER TABLE playback_state_new RENAME TO playback_state")
            }
        }, object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN audioFormat TEXT NOT NULL DEFAULT 'mp32'")
            }
        }, object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS local_library (trackId TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, artwork TEXT, uri TEXT NOT NULL, durationMs INTEGER NOT NULL, folder TEXT, addedAt INTEGER NOT NULL)")
            }
        }).build() }
}
