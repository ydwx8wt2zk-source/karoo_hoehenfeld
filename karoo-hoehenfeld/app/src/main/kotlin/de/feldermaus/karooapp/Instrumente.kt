/*
 * Datei: Instrumente.kt
 * Version: 1.9.0
 * Geändert: 01.01.2027 17:34
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// verlauf sind die letzten zehn Minuten, regen ist die Stärke von 0 bis 3 für je fünf Minuten
data class Instrumente(val zonenzeit: List<Int> = emptyList(), val hoehenbild: Hoehenbild? = null, val verlauf: List<Verlaufspunkt> = emptyList(), val regen: List<Int>? = null, val farbig: Boolean = false, val licht: Lichtstufe? = null, val menue: Boolean = false, val verkehr: Verkehr = Verkehr(), val neben: Map<Messfeld, Nebenwert> = emptyMap(), val wechsel: Wechsel? = null, val profil: Profilstand? = null) {
	companion object {
		val VORSCHAU = Instrumente(listOf(12, 44, 36, 9, 3), Hoehenbild(listOf(120, 124, 131, 128, 135, 146, 142, 148, 155, 168, 160, 152, 157, 149, 140), 0.5f, 120.0), verlauf(), listOf(0, 0, 0, 0, 0, 0, 1, 2, 3, 2, 1, 0), wechsel = Wechsel.Berg(3_400.0, 5.2, false), profil = Profilstand(true, listOf(Profilmarke.Berg(0.57f, 0.72f, 1, 2, 700.0, 1_500.0, 6.8, 48, emptyList()), Profilmarke.Regen(0.86f, 25, 2)), null))
		private fun verlauf() = listOf(24, 23, 22, 21, 23, 25, 26, 25, 25, 24, 23, 22, 24, 25, 27, 28, 27, 26, 27, 28, 30, 29, 29, 28, 27, 29, 30, 29, 30, 31, 32, 31, 31, 30, 29, 28, 30, 31, 29, 28).mapIndexed { index, kmh -> Verlaufspunkt(kmh, (135 + 14 * sin(index / 5.0) + index * 0.4).roundToInt()) }
	}
}
