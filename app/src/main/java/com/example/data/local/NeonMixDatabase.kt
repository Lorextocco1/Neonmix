package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderEntity::class,
        SongEntity::class,
        GoogleAccountEntity::class,
        ArtistChannelEntity::class,
        ArtistSubPlaylistEntity::class,
        ArtistSubPlaylistSongEntity::class,
        NavidromeAccountEntity::class,
        NavidromeTrackEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class NeonMixDatabase : RoomDatabase() {
    abstract fun neonMixDao(): NeonMixDao

    companion object {
        @Volatile
        private var INSTANCE: NeonMixDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN fileModifiedAt INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `google_account` (
                        `id` INTEGER NOT NULL,
                        `email` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `photoUrl` TEXT,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `matchedChannelsCount` INTEGER NOT NULL,
                        `createdPlaylistsCount` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artist_channels` (
                        `artistKey` TEXT NOT NULL,
                        `channelId` TEXT NOT NULL,
                        `channelTitle` TEXT NOT NULL,
                        `avatarUrl` TEXT,
                        `bannerUrl` TEXT,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`artistKey`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artist_sub_playlists` (
                        `playlistId` TEXT NOT NULL,
                        `artistKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `thumbnailUrl` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artist_sub_playlist_songs` (
                        `rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `playlistId` TEXT NOT NULL,
                        `artistKey` TEXT NOT NULL,
                        `songDocumentUri` TEXT NOT NULL,
                        `position` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN favoriteOrder INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `navidrome_account` (
                        `id` INTEGER NOT NULL,
                        `serverUrl` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `subsonicSalt` TEXT NOT NULL,
                        `subsonicToken` TEXT NOT NULL,
                        `serverVersion` TEXT NOT NULL,
                        `trackCount` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `navidrome_tracks` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `streamUrl` TEXT NOT NULL,
                        `coverArtUrl` TEXT,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `favoriteOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE navidrome_tracks ADD COLUMN recentOrder INTEGER NOT NULL DEFAULT 2147483647",
                )
            }
        }

        fun getInstance(context: Context): NeonMixDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NeonMixDatabase::class.java,
                    "neonmix_catalog.db",
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
