package io.github.lanthanum89.kickoff

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateWidgets(context)
        // Android calls this every 30 minutes whatever else it has stopped, so it doubles as a safety net:
        // if the fetch alarm was lost, this books it again. Through the alarm, because a widget may not start the service itself.
        if (Store.settings.value.link != null) Alarms.tick(context, System.currentTimeMillis())
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = updateWidgets(context)
}

fun updateWidgets(context: Context) {
    val m = AppWidgetManager.getInstance(context)
    for (id in m.getAppWidgetIds(ComponentName(context, WidgetProvider::class.java))) {
        val o = m.getAppWidgetOptions(id)
        m.updateAppWidget(
            id,
            widget(context, o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110))
        )
    }
}

/** The biggest size, in sp up to 38, at which the number fits in this much room. Digits are about 0.6 of the size wide. */
fun numberSp(value: String, roomDp: Float): Float {
    val ems = value.sumOf { if (it == '.' || it == '-') 0.3 else 0.6 }.toFloat().coerceAtLeast(0.6f)
    return (roomDp / ems).coerceIn(18f, 38f)
}

/** The same picture as the screen, small, with the sentence beside it. */
fun widget(context: Context, widthDp: Int, heightDp: Int): RemoteViews {
    val s = Store.snapshot.value
    val settings = Store.settings.value
    val now = System.currentTimeMillis()
    val c = s.current(now)
    val p = settings.play(s, now)
    val night = sunIsDown(now)
    val v = RemoteViews(context.packageName, R.layout.widget)
    val d = context.resources.displayMetrics.density
    val w = (widthDp * d * 0.55f).toInt().coerceIn(120, 1400) // the picture has a little over half, as the layout shares it out
    val h = (heightDp * d).toInt().coerceIn(60, 1000)
    v.setImageViewBitmap(R.id.scene, bitmap(w, h) {
        drawScene(it, w.toFloat(), h.toFloat(), p, c.trend.arrow.takeIf { !c.stale }, KITS[settings.kit], Ball.entries[settings.ball], night)
    })
    v.setTextViewText(R.id.words, p.words)
    val number = settings.showNumber && !c.stale && c.reading != null
    v.setViewVisibility(R.id.number, if (number) View.VISIBLE else View.GONE)
    val arrow = c.trend.arrow.takeIf { number }
    v.setViewVisibility(R.id.arrow, if (arrow != null) View.VISIBLE else View.GONE)
    if (number) {
        v.setTextViewText(R.id.number, c.value)
        // The number shrinks to leave room for its arrow, so the two always share one line.
        val ah = 24f
        val aw = if (arrow != null) ah * arrowWidth(arrow) + 4f else 0f
        val room = widthDp * 0.45f - 16f - aw
        val sp = numberSp(c.value, room / context.resources.configuration.fontScale)
        v.setTextViewTextSize(R.id.number, TypedValue.COMPLEX_UNIT_SP, sp)
        if (arrow != null) {
            val bh = (ah * d).toInt()
            val bw = (ah * arrowWidth(arrow) * d).toInt()
            v.setImageViewBitmap(R.id.arrow, bitmap(bw, bh) { drawArrow(it, bw.toFloat(), bh.toFloat(), arrow, 0xFF1B1B1B.toInt()) })
        }
    }
    v.setOnClickPendingIntent(android.R.id.background, Alerts.open(context))
    v.setContentDescription(android.R.id.background, spoken(p, c, settings.showNumber))
    return v
}
