/*
 * Datei: Datenstroeme.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:59
 */
package de.fulland.hoehenfeld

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

// Werte der Erweiterung Headwind
fun KarooSystemService.headwind(typeId: String, beiWert: (Double?) -> Unit): String {
	return wert(DataType.dataTypeId("karoo-headwind", typeId), DataType.Field.SINGLE, beiWert)
}

fun istNacht(context: Context): Boolean {
	return context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}
