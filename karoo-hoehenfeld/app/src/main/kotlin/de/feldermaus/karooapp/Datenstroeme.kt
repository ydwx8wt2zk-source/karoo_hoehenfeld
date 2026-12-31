/*
 * Datei: Datenstroeme.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.content.res.Configuration
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState

// Gemeinsame Zugriffe der Datenfelder auf die Werte des Karoo
fun KarooSystemService.daten(typeId: String, beiDaten: (DataPoint?) -> Unit): String {
	return addConsumer(OnStreamState.StartStreaming(typeId)) { event: OnStreamState ->
		beiDaten((event.state as? StreamState.Streaming)?.dataPoint)
	}
}

fun KarooSystemService.wert(typeId: String, fieldId: String, beiWert: (Double?) -> Unit): String {
	return daten(typeId) { punkt ->
		beiWert((punkt?.values?.get(fieldId) ?: punkt?.singleValue)?.takeIf { it.isFinite() })
	}
}

// Leistung in allen einstellbaren Mittelungen, damit eine Änderung sofort gilt
fun KarooSystemService.leistung(beiWert: (sekunden: Int, watt: Double?) -> Unit): List<String> = listOf(
	wert(DataType.Type.SMOOTHED_3S_AVERAGE_POWER, DataType.Field.SMOOTHED_3S_AVERAGE_POWER) { beiWert(3, it) },
	wert(DataType.Type.SMOOTHED_10S_AVERAGE_POWER, DataType.Field.SMOOTHED_10S_AVERAGE_POWER) { beiWert(10, it) },
	wert(DataType.Type.SMOOTHED_30S_AVERAGE_POWER, DataType.Field.SMOOTHED_30S_AVERAGE_POWER) { beiWert(30, it) },
)

// Werte der Erweiterung Headwind
fun KarooSystemService.headwind(typeId: String, beiWert: (Double?) -> Unit): String {
	return wert(DataType.dataTypeId("karoo-headwind", typeId), DataType.Field.SINGLE, beiWert)
}

fun istNacht(context: Context): Boolean {
	return context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}
