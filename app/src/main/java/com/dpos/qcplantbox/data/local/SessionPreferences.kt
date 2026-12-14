package com.dpos.qcplantbox.data.local

import android.content.Context
import androidx.core.content.edit

data class CachedUserSession(
    val userId: String,
    val email: String,
    val fullName: String,
    val role: String,
    val status: String
) {
    val isAdmin: Boolean get() = role == "admin" && status == "approved"
    val isApproved: Boolean get() = status == "approved"
    val isPending: Boolean get() = status == "pending"
    val isRevoked: Boolean get() = status == "revoked"
}

class SessionPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("qc_plantbox_session", Context.MODE_PRIVATE)

    fun saveSession(session: CachedUserSession) {
        prefs.edit {
            putString(KEY_USER_ID, session.userId)
            putString(KEY_EMAIL, session.email)
            putString(KEY_FULL_NAME, session.fullName)
            putString(KEY_ROLE, session.role)
            putString(KEY_STATUS, session.status)
            remove(KEY_REVOKED_NOTICE)
        }
    }

    fun getSession(): CachedUserSession? {
        val id = prefs.getString(KEY_USER_ID, null) ?: return null
        return CachedUserSession(
            userId = id,
            email = prefs.getString(KEY_EMAIL, "") ?: "",
            fullName = prefs.getString(KEY_FULL_NAME, "") ?: "",
            role = prefs.getString(KEY_ROLE, "user") ?: "user",
            status = prefs.getString(KEY_STATUS, "pending") ?: "pending"
        )
    }

    fun markRevokedAndClearSession(notice: String) {
        prefs.edit {
            remove(KEY_USER_ID)
            remove(KEY_EMAIL)
            remove(KEY_FULL_NAME)
            remove(KEY_ROLE)
            remove(KEY_STATUS)
            putString(KEY_REVOKED_NOTICE, notice)
        }
    }

    fun clearAllSession() {
        prefs.edit {
            remove(KEY_USER_ID)
            remove(KEY_EMAIL)
            remove(KEY_FULL_NAME)
            remove(KEY_ROLE)
            remove(KEY_STATUS)
        }
    }

    fun getRevokedNotice(): String? = prefs.getString(KEY_REVOKED_NOTICE, null)

    fun clearRevokedNotice() {
        prefs.edit { remove(KEY_REVOKED_NOTICE) }
    }

    fun setLastSuccessfulSync(timestampMillis: Long) {
        prefs.edit { putLong(KEY_LAST_SYNC, timestampMillis) }
    }

    fun getLastSuccessfulSync(): Long = prefs.getLong(KEY_LAST_SYNC, 0L)

    companion object {
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_ROLE = "role"
        private const val KEY_STATUS = "status"
        private const val KEY_REVOKED_NOTICE = "revoked_notice"
        private const val KEY_LAST_SYNC = "last_sync"
    }
}
