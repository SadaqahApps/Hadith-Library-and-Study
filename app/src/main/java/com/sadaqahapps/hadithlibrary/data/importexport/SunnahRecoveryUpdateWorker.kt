package com.sadaqahapps.hadithlibrary.data.importexport

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sadaqahapps.hadithlibrary.HadithLibraryApp
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Background worker that checks the fixed trusted GitHub Release (`sunnah-recovery-latest`)
 * for newly signed Sunnah.com recovery patches, verifies publisher authenticity and integrity,
 * and imports unapplied patches atomically without requiring an APK rebuild or user button.
 */
open class SunnahRecoveryUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    protected open fun resolveInstaller(): SunnahBundleInstaller {
        val app = applicationContext as? HadithLibraryApp
            ?: throw IllegalStateException("SunnahRecoveryUpdateWorker requires HadithLibraryApp context.")
        return app.sunnahBundleInstaller
    }

    override suspend fun doWork(): Result {
        val installer = resolveInstaller()
        return runRecoveryCheck(installer, RECOVERY_MANIFEST_URL)
    }

    companion object {
        const val RECOVERY_MANIFEST_URL =
            "https://github.com/SadaqahApps/Hadith-Library-and-Study/releases/download/sunnah-recovery-latest/manifest.json"
        const val WORK_TAG = "sunnah_recovery_update"
        private const val TAG = "SunnahRecoveryWorker"
        private val HTTP_ERROR_REGEX = Regex("^HTTP\\s+(\\d{3})\\b")

        internal suspend fun runRecoveryCheck(
            installer: SunnahBundleInstaller,
            manifestUrl: String = RECOVERY_MANIFEST_URL
        ): Result {
            val outcome = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
            return outcome.fold(
                onSuccess = { sync ->
                    Log.i(
                        TAG,
                        "Recovery check succeeded: applied=${sync.appliedPatches.size}, skipped=${sync.skippedPatches.size}, hadithsInserted=${sync.totalHadithsInserted}"
                    )
                    Result.success()
                },
                onFailure = { error ->
                    if (isTransientFailure(error)) {
                        Log.w(TAG, "Transient failure during recovery check; scheduling retry: ${error.localizedMessage}")
                        Result.retry()
                    } else {
                        Log.e(TAG, "Permanent failure during recovery check; will not retry: ${error.localizedMessage}")
                        Result.failure()
                    }
                }
            )
        }

        internal fun isTransientFailure(error: Throwable): Boolean {
            if (error is SecurityException ||
                error is IllegalArgumentException ||
                error is SerializationException
            ) {
                return false
            }
            if (error is IOException) {
                return true
            }
            val message = error.message.orEmpty()
            val statusCode = HTTP_ERROR_REGEX.find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (statusCode != null) {
                return statusCode == 408 || statusCode == 429 || statusCode in 500..599
            }
            return false
        }
    }
}

/**
 * Schedules idempotent periodic (daily) and startup connected background checks for signed
 * Sunnah.com recovery patches using WorkManager.
 */
object SunnahRecoveryUpdateScheduler {
    const val UNIQUE_PERIODIC_WORK_NAME = "sunnah_recovery_periodic_sync"
    const val UNIQUE_STARTUP_WORK_NAME = "sunnah_recovery_startup_sync"
    const val PERIODIC_INTERVAL_HOURS = 24L
    const val INITIAL_BACKOFF_MINUTES = 15L

    fun schedule(context: Context) {
        schedule(WorkManager.getInstance(context.applicationContext))
    }

    internal fun schedule(workManager: WorkManager) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<SunnahRecoveryUpdateWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setInitialDelay(PERIODIC_INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INITIAL_BACKOFF_MINUTES,
                TimeUnit.MINUTES
            )
            .addTag(SunnahRecoveryUpdateWorker.WORK_TAG)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicRequest
        )

        val startupRequest = OneTimeWorkRequestBuilder<SunnahRecoveryUpdateWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INITIAL_BACKOFF_MINUTES,
                TimeUnit.MINUTES
            )
            .addTag(SunnahRecoveryUpdateWorker.WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_STARTUP_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            startupRequest
        )
    }
}
