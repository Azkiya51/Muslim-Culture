package lat.pam.muslimculture.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProfileIdentityRepositoryTest {

    private suspend fun withStore(
        file: File,
        block: suspend (DataStore<Preferences>) -> Unit
    ) {
        val job = SupervisorJob()
        val scope = CoroutineScope(Dispatchers.IO + job)

        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { file }
            )

            block(dataStore)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun firebaseUidIsUsedWhenLoggedIn(): Unit = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val file = File(
            context.cacheDir,
            "identity_uid_${UUID.randomUUID()}.preferences_pb"
        )

        try {
            withStore(file) { dataStore ->
                val repository = ProfileIdentityRepository(
                    context,
                    dataStore
                )

                val result = repository.resolveProfileId("firebase-test-uid")

                assertEquals("firebase-test-uid", result)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun localIdentityPersistsAcrossLogoutAndReopen(): Unit = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val file = File(
            context.cacheDir,
            "identity_persistence_${UUID.randomUUID()}.preferences_pb"
        )

        try {
            lateinit var originalLocalId: String

            withStore(file) { dataStore ->
                val repository = ProfileIdentityRepository(
                    context,
                    dataStore
                )

                originalLocalId = repository.resolveProfileId(null)

                assertTrue(originalLocalId.startsWith("local-"))

                val firebaseId = repository.resolveProfileId(
                    "firebase-test-uid"
                )

                assertEquals("firebase-test-uid", firebaseId)

                val afterLogout = repository.resolveProfileId(null)

                assertEquals(originalLocalId, afterLogout)
            }

            withStore(file) { dataStore ->
                val repository = ProfileIdentityRepository(
                    context,
                    dataStore
                )

                val afterReopen = repository.resolveProfileId(null)

                assertEquals(originalLocalId, afterReopen)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun differentFirebaseUidDoesNotReplaceLocalIdentity(): Unit = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val file = File(
            context.cacheDir,
            "identity_separation_${UUID.randomUUID()}.preferences_pb"
        )

        try {
            withStore(file) { dataStore ->
                val repository = ProfileIdentityRepository(
                    context,
                    dataStore
                )

                val localId = repository.resolveProfileId(null)

                val firstAccount = repository.resolveProfileId(
                    "firebase-account-one"
                )

                val secondAccount = repository.resolveProfileId(
                    "firebase-account-two"
                )

                assertNotEquals(localId, firstAccount)
                assertNotEquals(firstAccount, secondAccount)

                assertEquals(
                    localId,
                    repository.resolveProfileId(null)
                )
            }
        } finally {
            file.delete()
        }
    }
}
