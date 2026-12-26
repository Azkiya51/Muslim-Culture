package lat.pam.muslimculture.data.repository

import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.android.gms.tasks.Task

class FirebaseAuthRepository(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance()
) {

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
