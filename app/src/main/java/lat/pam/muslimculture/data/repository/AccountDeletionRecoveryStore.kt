package lat.pam.muslimculture.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID

internal enum class AccountDeletionRecoveryState {
    PREPARING,
    IN_FLIGHT,
    CONFIRMED
}

internal data class AccountDeletionRecoveryRecord(
    val state: AccountDeletionRecoveryState,
    val requestId: String,
    val recoveryToken: String
)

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

    fun begin(uid: String): AccountDeletionRecoveryRecord {
        val entropy = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val record = AccountDeletionRecoveryRecord(
            AccountDeletionRecoveryState.PREPARING,
            UUID.randomUUID().toString(),
            Base64.encodeToString(entropy, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        )
        set(uid, record)
        return record
    }

    fun set(uid: String, state: AccountDeletionRecoveryState) {
        val existing = getRecord(uid)
        if (existing != null) set(uid, existing.copy(state = state))
        else begin(uid).also { set(uid, it.copy(state = state)) }
    }

    fun set(uid: String, record: AccountDeletionRecoveryRecord) {
        require(uid.isNotBlank() && !uid.startsWith("local-"))
        check(preferences.edit().putString(uid, JSONObject()
            .put("state", record.state.name)
            .put("requestId", record.requestId)
            .put("recoveryToken", record.recoveryToken)
            .toString()).commit()) {
            "Gagal menyimpan status pemulihan penghapusan akun."
        }
    }

    fun get(uid: String): AccountDeletionRecoveryState? = getRecord(uid)?.state

    fun getRecord(uid: String): AccountDeletionRecoveryRecord? =
        preferences.getString(uid, null)?.let { raw ->
            runCatching {
                val json = JSONObject(raw)
                AccountDeletionRecoveryRecord(
                    AccountDeletionRecoveryState.valueOf(json.getString("state")),
                    json.getString("requestId"),
                    json.getString("recoveryToken")
                )
            }.getOrElse {
                // Old state-only records cannot be used for unauthenticated recovery.
                runCatching {
                    AccountDeletionRecoveryRecord(
                        AccountDeletionRecoveryState.valueOf(raw),
                        UUID.randomUUID().toString(),
                        ""
                    )
                }.getOrNull()
            }
        }

    fun pending(): Map<String, AccountDeletionRecoveryState> =
        preferences.all.mapNotNull { (uid, value) ->
            getRecord(uid)?.let { uid to it.state }
        }.toMap()

    fun clear(uid: String) {
        preferences.edit().remove(uid).commit()
    }
}
