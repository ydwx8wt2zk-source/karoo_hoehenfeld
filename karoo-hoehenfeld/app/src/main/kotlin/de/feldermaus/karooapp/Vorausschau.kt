/*
 * Datei: Vorausschau.kt
 * Version: 1.2.0
 * Geändert: 01.01.2027 15:44
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnLocationChanged
import kotlin.math.roundToInt

// Kündigt den nächsten Anstieg an und warnt, wenn das Ziel erst im Dunkeln erreicht wird
class Vorausschau(private val context: Context, private val karooSystem: KarooSystemService) {
	private var consumer: List<String> = emptyList()
	private val abend = Abendwarnung()

	@Volatile
	private var faehrt = false

	@Volatile
	private var rest: Double? = null

	@Volatile
	private var gesamtzeit: Double? = null

	@Volatile
	private var ort: Pair<Double, Double>? = null

	fun starten() {
		consumer = listOf(
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { rest = it },
			karooSystem.wert(DataType.Type.RIDE_TIME, DataType.Field.RIDE_TIME) { gesamtzeit = it },
			karooSystem.addConsumer { stelle: OnLocationChanged ->
				ort = stelle.lat to stelle.lng
				Standort.ort = ort
				stelle.orientation?.let { Standort.kurs = it }
			},
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE, ::pruefen),
		)
	}

	fun beenden() {
		consumer.forEach { karooSystem.removeConsumer(it) }
		consumer = emptyList()
	}

	fun fahrt(laeuft: Boolean) {
		faehrt = laeuft
	}

	private fun pruefen(strecke: Double?) {
		if (!faehrt) return
		if (Einstellungen.anstiegshinweis(context)) Abbiegen.naechsterAnstieg()?.let(::anstiegMelden)
		if (!Einstellungen.lichtwarnung(context)) return
		val jetzt = System.currentTimeMillis()
		val untergang = ort?.let { Sonnenuntergang.berechnen(jetzt, it.first, it.second) }
		val ankunft = Ankunft.berechnen(jetzt, strecke, rest, gesamtzeit)
		if (abend.faellig(jetzt, ankunft, untergang, gesamtzeit)) Hinweisfenster.melden(abendhinweis(Ankunft.text(untergang, jetzt), Ankunft.text(ankunft, jetzt)))
	}

	private fun anstiegMelden(vorschau: Anstiegsvorschau) = Hinweisfenster.melden(anstiegshinweis(vorschau), bild = { maler, canvas -> profil(maler, canvas, vorschau.lage) })

	companion object {
		fun anstiegshinweis(vorschau: Anstiegsvorschau): InRideAlert {
			val lage = vorschau.lage
			val text = "${Format.kilometer(lage.laenge)} km · ${lage.hoehenmeter} Hm\nØ ${Format.dezimal(lage.steigung)} % · max ${vorschau.spitze.roundToInt()} %"
			return InRideAlert("anstieg", R.drawable.ic_mountain, "Anstieg in ${vorschau.meter} m", text, 12_000, R.color.hinweis_hell, R.color.warnung_schrift)
		}

		fun abendhinweis(untergang: String, ankunft: String): InRideAlert =
			InRideAlert("abend", R.drawable.ic_sunset_2, "Ankunft im Dunkeln", "Sonne weg um $untergang\nAm Ziel um $ankunft", 15_000, R.color.hinweis_abend, R.color.hinweis_schrift)

		// Kleines Profil rechts im Fenster
		fun profil(maler: Maler, canvas: Canvas, lage: Anstiegslage) {
			canvas.save()
			canvas.translate(294f, 0f)
			maler.paint.style = Paint.Style.FILL
			AnstiegAnsicht.form(canvas, lage, SeitenFarben.normal(false), 177f, 62f, 141f, 1f)
			canvas.restore()
		}
	}
}

// Erst wenn der Schnitt etwas aussagt, dann höchstens einmal je Stunde
class Abendwarnung {
	private var ruheBis = 0L

	@Synchronized
	fun faellig(jetzt: Long, ankunft: Long?, untergang: Long?, gesamtMs: Double?): Boolean {
		if (ankunft == null || untergang == null || (gesamtMs ?: 0.0) < EINFAHREN_MS) return false
		// Nach Sonnenuntergang ist die Warnung überflüssig, ein paar Minuten bleibt es noch hell
		if (jetzt < ruheBis || jetzt >= untergang || ankunft < untergang + DAEMMERUNG_MS) return false
		ruheBis = jetzt + STUNDE_MS
		return true
	}

	private companion object {
		const val EINFAHREN_MS = 15 * 60_000.0
		const val DAEMMERUNG_MS = 5 * 60_000L
		const val STUNDE_MS = 3_600_000L
	}
}
