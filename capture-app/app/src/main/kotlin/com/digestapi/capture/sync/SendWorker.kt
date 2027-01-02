package com.digestapi.capture.sync

import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.digestapi.capture.CaptureApplication
import java.util.concurrent.TimeUnit

/** Envío en segundo plano. Sigue aunque se cierre la app o se reinicie el móvil. */
class SendWorker(context: Context, parameters: WorkerParameters, private val sender: Sender) : CoroutineWorker(context, parameters) {
    /** El que usa Android. */
    constructor(context: Context, parameters: WorkerParameters) :
        this(context, parameters, (context.applicationContext as CaptureApplication).services.sync.sender)

    override suspend fun doWork(): Result = if (sender.run()) Result.success() else Result.retry()
}

class SendSchedule(context: Context) {
    private val manager = WorkManager.getInstance(context)

    /** Empieza en cuanto haya red, o wifi. Sustituye al que hubiera: repetir un cambio a medias no lo aplica dos veces. */
    fun start(wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
        if (wifiOnly) {
            val wifi = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            constraints.setRequiredNetworkRequest(wifi, NetworkType.UNMETERED)
        } else {
            constraints.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        val work = OneTimeWorkRequestBuilder<SendWorker>().setConstraints(constraints.build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, FIRST_WAIT, TimeUnit.SECONDS).build()
        manager.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, work)
    }

    companion object {
        const val NAME = "envios"
        private const val FIRST_WAIT = 30L
    }
}
