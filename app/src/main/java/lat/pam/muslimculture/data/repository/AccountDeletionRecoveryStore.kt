package lat.pam.muslimculture.data.repository

import android.content.Context
import android.content.SharedPreferences

internal enum class AccountDeletionRecoveryState {
    PREPARING,
    IN_FLIGHT,
    CONFIRMED
}

/** Persists deletion progress without persisting Firebase credentials. */
internal class AccountDeletionRecoveryStore(
    private val preferences: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(
            "account_deletion_recovery",
            Context.MODE_PRIVATE
        )
    )

    fun set(uid: String, state: AccountDeletionRecoveryState) {
        require(uid.isNotBlank() && !uid.startsWith("local-"))
        check(preferences.edit().putString(uid, state.name).commit()) {
            "Gagal menyimpan status pemulihan penghapusan akun."
        }
    }

    fun get(uid: String): AccountDeletionRecoveryState? =
        preferences.getString(uid, null)?.let {
            runCatching { AccountDeletionRecoveryState.valueOf(it) }.getOrNull()
        }

    fun pending(): Map<String, AccountDeletionRecoveryState> =
        preferences.all.mapNotNull { (uid, value) ->
            val state = (value as? String)?.let {
                runCatching { AccountDeletionRecoveryState.valueOf(it) }.getOrNull()
            }
            state?.let { uid to it }
        }.toMap()

    fun clear(uid: String) {
        preferences.edit().remove(uid).commit()
    }
}
