package com.tagplay.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Room 2.8.5 Local-First database for TagPlay Android.
 *
 * Strictly uses suspend/Flow DAOs and KSP2 for seamless future Room 3.x migration.
 * Schemas are exported to app/schemas/ and committed to Git.
 * NEVER uses fallbackToDestructiveMigration().
 */
@Database(
    entities = [
        TagMappingEntity::class,
        ScanHistoryEntity::class,
        PlaybackResumeEntity::class,
        SafRootEntity::class,
        MediaIndexEntity::class,
    ],
    version = TagPlayDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
abstract class TagPlayDatabase : RoomDatabase() {
    abstract fun tagMappingDao(): TagMappingDao

    abstract fun scanHistoryDao(): ScanHistoryDao

    abstract fun playbackResumeDao(): PlaybackResumeDao

    abstract fun safMediaDao(): SafMediaDao

    companion object {
        const val DATABASE_NAME = "tagplay.db"
        const val SCHEMA_VERSION = 1

        fun create(context: Context): TagPlayDatabase =
            Room
                .databaseBuilder(
                    context.applicationContext,
                    TagPlayDatabase::class.java,
                    DATABASE_NAME,
                ).build()
    }
}
