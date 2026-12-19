/*
 * Datei: LightMode.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 14:39
 */
package io.hammerhead.datamodels.timeseriesData.models

import android.os.Parcel
import android.os.Parcelable

// Platzhalter für die gleichnamige Klasse des Karoo. Er liest nur den Klassennamen und den Text, deshalb muss beides genau so bleiben.
class LightMode(private val modus: String) : Parcelable {
	override fun writeToParcel(ziel: Parcel, flags: Int) = ziel.writeString(modus)

	override fun describeContents(): Int = 0

	companion object {
		@JvmField
		val CREATOR = object : Parcelable.Creator<LightMode> {
			override fun createFromParcel(quelle: Parcel): LightMode = LightMode(quelle.readString().orEmpty())

			override fun newArray(anzahl: Int): Array<LightMode?> = arrayOfNulls(anzahl)
		}
	}
}
