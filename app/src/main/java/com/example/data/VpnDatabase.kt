package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(entities = [VpnProfile::class], version = 1, exportSchema = false)
abstract class VpnDatabase : RoomDatabase() {
    abstract fun vpnProfileDao(): VpnProfileDao

    companion object {
        @Volatile
        private var INSTANCE: VpnDatabase? = null

        fun getDatabase(context: Context): VpnDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    VpnDatabase::class.java,
                    "vpn_database"
                )
                .fallbackToDestructiveMigration()
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Insert some sample educational configurations on first launch
                        INSTANCE?.let { database ->
                            CoroutineScope(Dispatchers.IO).launch {
                                val dao = database.vpnProfileDao()
                                dao.insertProfile(
                                    VpnProfile(
                                        name = "US PPTP Secure",
                                        server = "us.pptpvpn.net",
                                        username = "vpn_user_us",
                                        password = "securepass123",
                                        mppeEnabled = true,
                                        dnsServer = "8.8.8.8",
                                        lastUsed = System.currentTimeMillis()
                                    )
                                )
                                dao.insertProfile(
                                    VpnProfile(
                                        name = "EU PPTP Fast",
                                        server = "eu.pptpvpn.org",
                                        username = "vpn_user_eu",
                                        password = "fastpass456",
                                        mppeEnabled = true,
                                        dnsServer = "1.1.1.1",
                                        lastUsed = 0L
                                    )
                                )
                            }
                        }
                    }
                })
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
