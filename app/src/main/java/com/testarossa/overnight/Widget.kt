package com.testarossa.overnight

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * One widget, designed as a screenshot because that is what it is: the coin,
 * what a normal night does to it, and whether somebody is watching. No
 * blinking price — a price is what keeps people awake.
 */
class OvernightWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, render(context)) }
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, OvernightWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, render(context)) }
        }

        private fun render(context: Context): RemoteViews {
            val store = Store(context)
            val pact = store.pact
            val guard = store.guard
            val views = RemoteViews(context.packageName, R.layout.widget_overnight)
            if (pact == null) {
                views.setTextViewText(R.id.widget_coin, "Overnight")
                views.setTextViewText(R.id.widget_number, "No coin on watch tonight.")
                views.setTextViewText(R.id.widget_status, "Tap to ask whether one can be left alone.")
            } else {
                views.setTextViewText(R.id.widget_coin, "${pact.symbol}  ·  typical sleep ${Fmt.pct(pact.typicalDipPct)}")
                views.setTextViewText(
                    R.id.widget_number,
                    if (guard.active) "Guarding · wakes below ${Fmt.threshold(pact.thresholdPct)}"
                    else "Guard off · line ${Fmt.threshold(pact.thresholdPct)}",
                )
                views.setTextViewText(
                    R.id.widget_status,
                    buildString {
                        append(if (pact.signed) "Signed ${Fmt.clock(pact.signedAtUtc)}" else "Unsigned")
                        guard.lastCheckedAtUtc?.let { append("  ·  checked ${Fmt.clock(it)}") }
                        guard.lastChangePct?.let { append("  ·  ${Fmt.pct(it)} tonight") }
                        if (guard.belowLine) append("  ·  below your line")
                    },
                )
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 11,
                    Intent(context, MainActivity::class.java)
                        .putExtra(Guard.EXTRA_SCREEN, if (pact == null) "tonight" else "guard")
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            return views
        }
    }
}
