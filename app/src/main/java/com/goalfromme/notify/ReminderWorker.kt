package com.goalfromme.notify

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/** Trabajo programado que muestra el aviso de la recompensa diaria o de las misiones cuando llega su hora. */
class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val kind = Kind.of(inputData.getString("kind")) ?: return Result.success()
        Notifier.fire(applicationContext, kind)
        return Result.success()
    }
}
