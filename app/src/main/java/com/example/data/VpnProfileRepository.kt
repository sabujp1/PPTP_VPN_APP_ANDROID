package com.example.data

import kotlinx.coroutines.flow.Flow

class VpnProfileRepository(private val vpnProfileDao: VpnProfileDao) {
    val allProfiles: Flow<List<VpnProfile>> = vpnProfileDao.getAllProfiles()

    suspend fun getProfileById(id: Int): VpnProfile? {
        return vpnProfileDao.getProfileById(id)
    }

    suspend fun insert(profile: VpnProfile): Long {
        return vpnProfileDao.insertProfile(profile)
    }

    suspend fun update(profile: VpnProfile) {
        vpnProfileDao.updateProfile(profile)
    }

    suspend fun delete(profile: VpnProfile) {
        vpnProfileDao.deleteProfile(profile)
    }

    suspend fun updateLastUsed(id: Int) {
        vpnProfileDao.updateLastUsed(id, System.currentTimeMillis())
    }
}
