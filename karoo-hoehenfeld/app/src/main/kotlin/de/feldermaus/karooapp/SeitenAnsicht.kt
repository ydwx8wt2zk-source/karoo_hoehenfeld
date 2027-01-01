/*
 * Datei: SeitenAnsicht.kt
 * Version: 1.21.0
 * Geändert: 01.01.2027 16:43
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Rahmen der Komplettseite: die farbige Darstellung oder der Schnellzugriff
object SeitenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	const val GETRENNT = "getrennt"

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: SeitenWerte, nacht: Boolean, pauseKlick: PendingIntent? = null, abbiegen: Abbiegehinweis? = null, anstieg: Anstiegslage? = null, anstiegKlick: PendingIntent? = null, schnell: SchnellStand? = null, schnellKlicks: Map<SchnellAktion, PendingIntent>? = null, instrumente: Instrumente = Instrumente(farbig = true), lichtKlicks: Map<Lichtaktion, PendingIntent>? = null, nebenKlicks: Map<Messfeld, PendingIntent>? = null): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val views = RemoteViews(context.packageName, R.layout.field_komplettseite)
		views.setInt(R.id.seite, "setBackgroundColor", SeitenFarben.linie(nacht))
		val ganz = if (schnell != null) {
			SchnellAnsicht.bauen(context, schnell, nacht, faktor, schnellKlicks)
		} else {
			FarbAnsicht.bauen(context, breite, hoehe, werte, instrumente, nacht, abbiegen, anstieg, pauseKlick, anstiegKlick, schnellKlicks?.get(SchnellAktion.OEFFNEN), lichtKlicks, nebenKlicks)
		}
		views.removeAllViews(R.id.rund)
		views.addView(R.id.rund, ganz)
		return views
	}

	fun axsText(teil: AkkuTeil?): String = when {
		teil == null -> Format.LEER
		teil.stufe <= Akkustufe.OK -> "Alle gut"
		else -> teil.kurzname ?: teil.stufe.text
	}

	fun passendeGroesse(text: String, groesse: Float, maxBreite: Float, stil: Int): Float {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Typeface.create(Typeface.DEFAULT, stil)
			Zahlenschrift.fuer(this, text)
			textSize = groesse
		}
		val gemessen = paint.measureText(text)
		return if (gemessen > maxBreite) groesse * maxBreite / gemessen else groesse
	}
}
