package com.example.notifycontrol

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Rule::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao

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
                    "notifycontrol.db").build().also { instance = it}
            }
        }
    }
}