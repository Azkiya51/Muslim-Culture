package lat.pam.muslimculture.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository

class FirestoreSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val firebaseUser = FirebaseAuth.getInstance().currentUser

            // Tidak ada akun aktif: tidak ada data yang boleh diunggah.
            if (firebaseUser == null) {
                return Result.success()
            }

            val expectedUid = firebaseUser.uid

            // Perlindungan tambahan: UID tidak boleh kosong atau lokal.
            if (
                expectedUid.isBlank() ||
                expectedUid.startsWith("local-")
            ) {
                return Result.success()
            }

            val database = MuslimCultureDatabase.getInstance(
                applicationContext
            )

            val prayerRepository = PrayerRepository(database)
            val streakRepository = StreakRepository(database)

            val syncRepository = FirestoreSyncRepository(
                context = applicationContext,
                prayerRepository = prayerRepository,
                streakRepository = streakRepository
            )

            // Repository akan memeriksa kembali UID sebelum dan
            // sesudah proses upload agar data tidak tercampur akun.
            syncRepository.syncPendingData(
                profileId = expectedUid,
                expectedUid = expectedUid
            )

            Result.success()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            // Kegagalan jaringan atau Firestore dicoba kembali
            // menggunakan mekanisme backoff WorkManager.
            Result.retry()
        }
    }
}