package com.kompanion.memorykeep.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kompanion.memorykeep.data.model.*
import java.io.BufferedReader
import java.io.InputStreamReader

@Database(
    entities = [
        MemoryNode::class,
        MemoryEdge::class,
        StreamMessage::class,
        ConstantMilestone::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MemoryKeepDatabase : RoomDatabase() {

    abstract fun memoryKeepDao(): MemoryKeepDao

    companion object {
        @Volatile
        private var INSTANCE: MemoryKeepDatabase? = null

        fun getDatabase(context: Context): MemoryKeepDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    MemoryKeepDatabase::class.java,
                    "memorykeep_database"
                )
                .fallbackToDestructiveMigration()
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        initializeDomainSchema(context, db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        initializeDomainSchema(context, db)
                    }
                })
                .build()
                INSTANCE = instance
                instance
            }
        }

        private fun initializeDomainSchema(context: Context, db: SupportSQLiteDatabase) {
            try {
                val assetManager = context.assets
                val inputStream = assetManager.open("domain_schema.sql")
                val reader = BufferedReader(InputStreamReader(inputStream))
                val sqlContent = reader.use { it.readText() }
                
                val statements = sqlContent.split(";")
                for (statement in statements) {
                    val cleanStatement = statement.trim()
                    if (cleanStatement.isNotEmpty()) {
                        db.execSQL(cleanStatement)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
