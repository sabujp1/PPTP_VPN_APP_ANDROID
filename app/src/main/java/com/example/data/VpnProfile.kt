package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vpn_profiles")
data class VpnProfile(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val server: String,
    val username: String,
    val password: String,
    val mppeEnabled: Boolean = true,
    val dnsServer: String = "8.8.8.8",
    val lastUsed: Long = 0L
)
