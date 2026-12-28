package lat.pam.muslimculture.data.repository

import android.os.Handler
import android.os.Looper
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import lat.pam.muslimculture.BuildConfig
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

enum class AccountDeletionFailureStage {
    PRE_LOCK_FAILURE,
    AMBIGUOUS
}

class AccountDeletionException(
    val stage: AccountDeletionFailureStage,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class FirebaseAuthRepository(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    val currentUser: FirebaseUser?
        get() = firebaseAuth.currentUser

    fun addAuthStateListener(
        onUserChanged: (FirebaseUser?) -> Unit
    ): FirebaseAuth.AuthStateListener {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            onUserChanged(auth.currentUser)
        }

        firebaseAuth.addAuthStateListener(listener)
        return listener
    }

    fun removeAuthStateListener(
        listener: FirebaseAuth.AuthStateListener
    ) {
        firebaseAuth.removeAuthStateListener(listener)
    }

    fun register(
        email: String,
        password: String,
        onResult: (Result<FirebaseUser>) -> Unit
    ) {
        firebaseAuth
            .createUserWithEmailAndPassword(email.trim(), password)
            .addOnCompleteListener { task ->
                handleAuthResult(task, onResult)
            }
    }

    fun signIn(
        email: String,
        password: String,
        onResult: (Result<FirebaseUser>) -> Unit
    ) {
        firebaseAuth
            .signInWithEmailAndPassword(email.trim(), password)
            .addOnCompleteListener { task ->
                handleAuthResult(task, onResult)
            }
    }

    fun signOut() {
        firebaseAuth.signOut()
    }

    /**
     * Re-authenticates the current user with their password and then invokes the
     * server-side `deleteAccount` callable Cloud Function.
     *
     * Does NOT call `user.delete()` on the client. Local Room/DataStore data is preserved.
     * On backend confirmation, signs out so the app returns to persistent local identity.
     */
    fun reauthenticateAndDeleteAccount(
        password: String,
        requestId: String,
        recoveryToken: String,
        signOutOnSuccess: Boolean = true,
        onRequestDispatched: () -> Unit = {},
        onResult: (Result<Unit>) -> Unit
    ) {
        val user = firebaseAuth.currentUser
        val email = user?.email

        if (user == null || email.isNullOrBlank()) {
            onResult(
                Result.failure(
                    AccountDeletionException(
                        AccountDeletionFailureStage.PRE_LOCK_FAILURE,
                        "Tidak ada akun aktif yang dapat dihapus."
                    )
                )
            )
            return
        }

        if (password.isBlank()) {
            onResult(
                Result.failure(
                    AccountDeletionException(
                        AccountDeletionFailureStage.PRE_LOCK_FAILURE,
                        "Password wajib diisi untuk verifikasi."
                    )
                )
            )
            return
        }

        val credential = EmailAuthProvider.getCredential(email, password)
        user.reauthenticate(credential).addOnCompleteListener { reauthTask ->
            if (!reauthTask.isSuccessful) {
                onResult(
                    Result.failure(
                        AccountDeletionException(
                            AccountDeletionFailureStage.PRE_LOCK_FAILURE,
                            reauthTask.exception?.localizedMessage
                                ?: "Verifikasi password gagal.",
                            reauthTask.exception
                        )
                    )
                )
                return@addOnCompleteListener
            }

            user.getIdToken(true).addOnCompleteListener { tokenTask ->
                if (!tokenTask.isSuccessful) {
                    onResult(
                        Result.failure(
                            AccountDeletionException(
                                AccountDeletionFailureStage.PRE_LOCK_FAILURE,
                                tokenTask.exception?.localizedMessage
                                    ?: "Gagal memperoleh token autentikasi.",
                                tokenTask.exception
                            )
                        )
                    )
                    return@addOnCompleteListener
                }

                val idToken = tokenTask.result?.token
                if (idToken.isNullOrBlank()) {
                    onResult(
                        Result.failure(
                            AccountDeletionException(
                                AccountDeletionFailureStage.PRE_LOCK_FAILURE,
                                "Token autentikasi tidak valid."
                            )
                        )
                    )
                    return@addOnCompleteListener
                }

                callDeleteAccountFunction(
                    endpoint = deletionEndpoint(),
                    idToken = idToken,
                    expectedUid = user.uid,
                    requestId = requestId,
                    recoveryToken = recoveryToken,
                    onRequestDispatched = onRequestDispatched
                ) { result ->
                    if (result.isSuccess && signOutOnSuccess) {
                        firebaseAuth.signOut()
                    }
                    mainHandler.post {
                        onResult(result)
                    }
                }
            }
        }
    }

    /** Retries a persisted ambiguous deletion with the current cached token. */
    fun retryAccountDeletion(
        expectedUid: String,
        requestId: String,
        recoveryToken: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        val user = firebaseAuth.currentUser
        if (user == null || user.uid != expectedUid) {
            onResult(Result.failure(AccountDeletionException(
                AccountDeletionFailureStage.AMBIGUOUS,
                "Sesi akun untuk rekonsiliasi penghapusan belum tersedia."
            )))
            return
        }

        user.getIdToken(false).addOnCompleteListener { tokenTask ->
            if (!tokenTask.isSuccessful) {
                onResult(Result.failure(AccountDeletionException(
                    AccountDeletionFailureStage.AMBIGUOUS,
                    tokenTask.exception?.localizedMessage
                        ?: "Token sesi tidak tersedia untuk rekonsiliasi penghapusan."
                )))
                return@addOnCompleteListener
            }
            val idToken = tokenTask.result?.token
            if (idToken.isNullOrBlank()) {
                onResult(Result.failure(AccountDeletionException(
                    AccountDeletionFailureStage.AMBIGUOUS,
                    "Token sesi kosong untuk rekonsiliasi penghapusan."
                )))
                return@addOnCompleteListener
            }
            callDeleteAccountFunction(
                endpoint = deletionEndpoint(),
                idToken = idToken,
                expectedUid = expectedUid,
                requestId = requestId,
                recoveryToken = recoveryToken
            ) { result -> mainHandler.post { onResult(result) } }
        }
    }

    /** Verifies an opaque deletion request without requiring a Firebase session. */
    fun verifyAccountDeletion(
        requestId: String,
        recoveryToken: String,
        onResult: (Result<Boolean>) -> Unit
    ) {
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(functionEndpoint("verifyDeletionRecovery"))
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                val request = JSONObject()
                    .put("requestId", requestId)
                    .put("recoveryToken", recoveryToken)
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(request.toString()) }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    onResult(Result.failure(Exception("Verifikasi status penghapusan gagal (HTTP $code).")))
                } else {
                    onResult(Result.success(JSONObject(body).optString("status") == "completed"))
                }
            } catch (e: Exception) {
                onResult(Result.failure(e))
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun deletionEndpoint(): String {
        return functionEndpoint("deleteAccount")
    }

    private fun functionEndpoint(name: String): String {
        val projectId = firebaseAuth.app.options.projectId ?: "muslim-culture"
        return if (BuildConfig.USE_FUNCTIONS_EMULATOR) {
            "http://${BuildConfig.FUNCTIONS_EMULATOR_HOST}:${BuildConfig.FUNCTIONS_EMULATOR_PORT}/$projectId/us-central1/$name"
        } else {
            "https://us-central1-$projectId.cloudfunctions.net/$name"
        }
    }

    private fun callDeleteAccountFunction(
        endpoint: String,
        idToken: String,
        expectedUid: String,
        requestId: String,
        recoveryToken: String,
        onRequestDispatched: () -> Unit = {},
        onComplete: (Result<Unit>) -> Unit
    ) {
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                // Persist the in-flight phase before opening the request so a
                // process death cannot lose knowledge of an accepted deletion.
                onRequestDispatched()
                val url = URL(endpoint)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }

                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(JSONObject().put("data", JSONObject()
                        .put("requestId", requestId)
                        .put("recoveryToken", recoveryToken)).toString())
                    writer.flush()
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (code in 200..299) {
                    if (body.isBlank()) {
                        onComplete(
                            Result.failure(
                                AccountDeletionException(
                                    AccountDeletionFailureStage.AMBIGUOUS,
                                    "Respons server penghapusan akun kosong."
                                )
                            )
                        )
                        return@execute
                    }

                    val json = try {
                        JSONObject(body)
                    } catch (e: Exception) {
                        onComplete(
                            Result.failure(
                                AccountDeletionException(
                                    AccountDeletionFailureStage.AMBIGUOUS,
                                    "Format respons server penghapusan akun tidak valid.",
                                    e
                                )
                            )
                        )
                        return@execute
                    }

                    if (json.has("error") && !json.isNull("error")) {
                        val errorObj = json.optJSONObject("error")
                        val status = errorObj?.optString("status").orEmpty()
                        val message = errorObj?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                            ?: "Penghapusan akun gagal di server."
                        val stage = if (status == "UNAUTHENTICATED" || status == "FAILED_PRECONDITION") {
                            AccountDeletionFailureStage.PRE_LOCK_FAILURE
                        } else {
                            AccountDeletionFailureStage.AMBIGUOUS
                        }
                        onComplete(Result.failure(AccountDeletionException(stage, message)))
                        return@execute
                    }

                    val payload = json.optJSONObject("result")
                        ?: json.optJSONObject("data")

                    if (payload == null) {
                        onComplete(
                            Result.failure(
                                AccountDeletionException(
                                    AccountDeletionFailureStage.AMBIGUOUS,
                                    "Respons callable tidak memiliki objek result/data."
                                )
                            )
                        )
                        return@execute
                    }

                    val success = payload.optBoolean("success", false)
                    val returnedUid = payload.optString("uid", "")

                    if (!success) {
                        onComplete(
                            Result.failure(
                                AccountDeletionException(
                                    AccountDeletionFailureStage.AMBIGUOUS,
                                    "Server tidak mengonfirmasi keberhasilan penghapusan akun."
                                )
                            )
                        )
                        return@execute
                    }

                    if (returnedUid != expectedUid) {
                        onComplete(
                            Result.failure(
                                AccountDeletionException(
                                    AccountDeletionFailureStage.AMBIGUOUS,
                                    "UID respons server tidak sesuai dengan akun aktif."
                                )
                            )
                        )
                        return@execute
                    }

                    onComplete(Result.success(Unit))
                } else {
                    val errorObj = try {
                        JSONObject(body).optJSONObject("error")
                    } catch (_: Exception) {
                        null
                    }
                    val status = errorObj?.optString("status").orEmpty()
                    val parsedMessage = errorObj?.optString("message")
                    val message = parsedMessage?.takeIf { it.isNotBlank() }
                        ?: "Gagal menghapus akun (HTTP $code). Pastikan Cloud Function deleteAccount sudah di-deploy."
                    val stage = if (status == "UNAUTHENTICATED" || status == "FAILED_PRECONDITION") {
                        AccountDeletionFailureStage.PRE_LOCK_FAILURE
                    } else {
                        AccountDeletionFailureStage.AMBIGUOUS
                    }
                    onComplete(Result.failure(AccountDeletionException(stage, message)))
                }
            } catch (e: Exception) {
                onComplete(
                    Result.failure(
                        AccountDeletionException(
                            AccountDeletionFailureStage.AMBIGUOUS,
                            e.localizedMessage
                                ?: "Gagal menghubungi server penghapusan akun.",
                            e
                        )
                    )
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun handleAuthResult(
        task: Task<AuthResult>,
        onResult: (Result<FirebaseUser>) -> Unit
    ) {
        if (task.isSuccessful) {
            val user = task.result?.user

            if (user != null) {
                onResult(Result.success(user))
            } else {
                onResult(
                    Result.failure(
                        Exception("Data pengguna tidak ditemukan.")
                    )
                )
            }
        } else {
            onResult(
                Result.failure(
                    task.exception
                        ?: Exception("Autentikasi gagal.")
                )
            )
        }
    }
}
