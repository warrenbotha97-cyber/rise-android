package app.rise.wear

import android.content.ComponentName
import android.content.Context
import androidx.health.services.client.HealthServices
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.PassiveListenerConfig

// Today's step total from the watch's own sensors, saved quietly for the faces to read.
// Android pushes updates in the background, so RISE never polls (good for battery).
class StepsService : PassiveListenerService() {
    override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
        val total = dataPoints.getData(DataType.STEPS_DAILY).lastOrNull()?.value ?: return
        val store = Store(this)
        store.steps = total.toInt()
        store.stepsDate = Api.today()
    }
}

object Steps {
    // Safe to call whenever the app opens. Needs the Activity recognition permission.
    fun register(ctx: Context) {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            val cfg = PassiveListenerConfig.builder().setDataTypes(setOf(DataType.STEPS_DAILY)).build()
            HealthServices.getClient(ctx).passiveMonitoringClient
                .setPassiveListenerServiceAsync(StepsService::class.java, cfg)
        } catch (_: Throwable) {}
    }

    fun today(ctx: Context): Int {
        val s = Store(ctx)
        return if (s.stepsDate == Api.today()) s.steps else 0
    }
}
