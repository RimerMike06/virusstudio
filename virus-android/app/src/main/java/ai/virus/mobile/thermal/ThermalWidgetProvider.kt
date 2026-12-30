package ai.virus.mobile.thermal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.widget.RemoteViews
import ai.virus.mobile.MainActivity
import ai.virus.mobile.R
import kotlin.math.roundToInt

class ThermalWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ThermalWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val celsius = if (tenths >= 0) tenths / 10f else null
            val status = when {
                celsius == null -> "Температура недоступна"
                celsius >= 48f -> "ВНИМАНИЕ: нагрев"
                celsius >= 43f -> "Повышенная температура"
                else -> "Температура в норме"
            }
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.virus_thermal_widget)
                views.setTextViewText(
                    R.id.thermal_temperature,
                    celsius?.let { "${it.roundToInt()} °C" } ?: "— °C"
                )
                views.setTextViewText(R.id.thermal_status, status)
                views.setTextViewText(R.id.thermal_source, "Температура батареи • обновление Android")
                val intent = Intent(context, MainActivity::class.java)
                val pending = PendingIntent.getActivity(
                    context, 7100 + id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.thermal_widget_root, pending)
                manager.updateAppWidget(id, views)
            }
        }
    }
}