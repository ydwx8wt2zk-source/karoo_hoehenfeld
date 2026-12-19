/*
 * Datei: HalteDataType.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 19:39
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class HalteDataType(
	@Suppress("unused") private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "halte") {

	private data class Stand(val halte: Haltestand, val sorten: Set<Haltesorte>, val nacht: Boolean)

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))
		if (!config.preview) Halte.seiteAuf()

		val (breite, hoehe) = config.viewSize
		val filterKlicks = if (config.preview) emptyMap() else HalteReceiver.filter(context)
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val halte = if (config.preview) VORSCHAU.copy(halte = VORSCHAU.halte.take(HalteAnsicht.zeilen(breite, hoehe))) else gerundet(Halte.stand(context, HalteAnsicht.zeilen(breite, hoehe)))
				val stand = Stand(halte, Einstellungen.haltesorten(context), istNacht(context))
				if (stand != letzterStand) {
					emitter.updateView(HalteAnsicht.bauen(context, breite, hoehe, halte, stand.sorten, stand.nacht, filterKlicks) { if (config.preview) null else HalteReceiver.ort(context, it) })
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Halte: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			if (!config.preview) Halte.seiteZu()
		}
	}

	// Nur sichtbare Änderungen zeichnen
	private fun gerundet(stand: Haltestand) = stand.copy(halte = stand.halte.map { it.copy(meter = (it.meter / 100).roundToInt() * 100.0) })

	companion object {
		private fun halt(sorte: Haltesorte, name: String, meter: Double, lage: String, zeit: Zeitangabe) = Halt(Haltort(name, sorte, name, 51.9, 8.4, ""), meter, lage, null, zeit)

		// Beispiel für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = Haltestand(
			listOf(
				halt(Haltesorte.CAFE, "Café am Markt", 2_400.0, "150 m abseits", Zeitangabe("offen bis 18:00", Zeitton.GRUEN, true)),
				halt(Haltesorte.WASSER, "Friedhof", 4_100.0, "an der Route", Zeitangabe("Wasserhahn möglich", Zeitton.GRAU, null)),
				halt(Haltesorte.BAECKER, "Bäckerei Lange", 6_800.0, "300 m abseits", Zeitangabe("schließt in 20 Min.", Zeitton.ORANGE, true)),
				halt(Haltesorte.WC, "WC Stadtpark", 7_200.0, "an der Route", Zeitangabe("Zeiten unbekannt", Zeitton.GRAU, null)),
				halt(Haltesorte.MARKT, "Supermarkt", 11_500.0, "900 m abseits", Zeitangabe("geschlossen", Zeitton.ROT, false)),
			),
			null,
		)
	}
}

class HalteReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		val sorte = Haltesorte.entries.getOrNull(intent.getIntExtra(SORTE, -1))
		if (sorte != null) {
			Einstellungen.haltesorteUmschalten(context, sorte)
			return
		}
		val name = intent.getStringExtra(NAME) ?: return
		Halte.oeffnen(intent.getDoubleExtra(LAT, 0.0), intent.getDoubleExtra(LNG, 0.0), name)
	}

	companion object {
		private const val SORTE = "sorte"
		private const val NAME = "name"
		private const val LAT = "lat"
		private const val LNG = "lng"
		private const val ERSTE_NUMMER = 300
		private const val ORT_NUMMER = 310

		fun filter(context: Context): Map<Haltesorte, PendingIntent> = Haltesorte.entries.associateWith { sorte ->
			klick(context, ERSTE_NUMMER + sorte.ordinal, Intent(context, HalteReceiver::class.java).putExtra(SORTE, sorte.ordinal))
		}

		// Die Adresse macht jeden Ort eindeutig, sonst führte ein Tipp auf eine alte Zeile zum falschen Ziel
		fun ort(context: Context, ort: Haltort): PendingIntent {
			val intent = Intent(context, HalteReceiver::class.java).setData(Uri.parse("halt:${ort.id}"))
			return klick(context, ORT_NUMMER, intent.putExtra(NAME, ort.name).putExtra(LAT, ort.lat).putExtra(LNG, ort.lng))
		}

		private fun klick(context: Context, nummer: Int, intent: Intent): PendingIntent = PendingIntent.getBroadcast(context, nummer, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
	}
}
