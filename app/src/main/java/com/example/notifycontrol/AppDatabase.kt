package com.example.notifycontrol

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1,2) {
    override fun migrate(db : SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE rules ADD COLUMN muteDurationMs INTEGER")
    }
}

val MIGRATION_2_3 = object : Migration(2,3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `seenSources` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `conversationId` TEXT, `conversationLabel` TEXT, `senderName` TEXT, `lastSeen` INTEGER NOT NULL, `seenKey` TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_seenSources_seenKey` ON `seenSources` (`seenKey`)")
    }
}

@Database(entities = [Rule::class, SeenSource::class], version = 3, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao
    abstract fun seenSourceDao(): SeenSourceDao

    //Equivalent of static member
    companion object {

        //Volatile = multiple threads may read this variable
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase {

            //If instance of database is already set, return it, otherwise run synchronized block
            //Synchronized is a lock (like a mutex)
            return instance ?: synchronized(this) {
                //Doubled-checked locking (A thread could've waited for the lock while another creates the database, so check if null again, if so, build it
                instance ?: Room.databaseBuilder( //Builds database
                    context.applicationContext,
                    AppDatabase::class.java,
                    "notifycontrol.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it}
            }
        }
    }
}