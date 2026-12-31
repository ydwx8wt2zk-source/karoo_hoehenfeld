/*
 * Datei: HalteDataType.kt
 * Version: 1.4.0
 * Geändert: 31.12.2026 16:23
 */
package de.feldermaus.karooapp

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

	private data class Stand(val halte: Haltestand, val sorten: Set<Haltesorte>, val nacht: Boolean, val route: Routenbild?, val info: String?)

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
				val route = if (config.preview) null else Halte.routenbild(context, HalteAnsicht.routenZeilen(context, breite, hoehe))?.let(::gerundet)
				val stand = Stand(halte, Einstellungen.haltesorten(context), istNacht(context), route, if (config.preview) null else HalteInfo.aktuell(System.currentTimeMillis()))
				if (stand != letzterStand) {
					emitter.updateView(HalteAnsicht.bauen(context, breite, hoehe, halte, stand.sorten, stand.nacht, filterKlicks, route, stand.info, if (config.preview) null else { schluessel -> HalteReceiver.info(context, schluessel) }) { if (config.preview) null else HalteReceiver.ort(context, it) })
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
	private fun gerundet(stand: Haltestand) = stand.copy(halte = stand.halte.map { it.copy(meter = (it.meter / 100).roundToInt() * 100.0) }, anstieg = stand.anstieg?.let { it.copy(meter = (it.meter / 100).roundToInt() * 100.0) })

	private fun gerundet(route: Routenbild) = route.copy(eintraege = route.eintraege.map { eintrag ->
		when (eintrag) {
			is Routeneintrag.Stopp -> eintrag.copy(halt = eintrag.halt.copy(meter = (eintrag.halt.meter / 100).roundToInt() * 100.0))
			is Routeneintrag.Berg -> eintrag.copy(meter = (eintrag.meter / 100).roundToInt() * 100.0)
			is Routeneintrag.Ziel -> eintrag.copy(meter = (eintrag.meter / 100).roundToInt() * 100.0)
		}
	})

	companion object {
		private fun halt(sorte: Haltesorte, name: String, meter: Double, lage: String, zeit: Zeitangabe) = Halt(Haltort(name, sorte, name, 51.9, 8.4, ""), meter, lage, null, zeit)

		// Beispiel für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = Haltestand(
			listOf(
				halt(Haltesorte.CAFE, "Café am Markt", 2_400.0, "+150 m", Zeitangabe("offen bis 18:00", Zeitton.GRUEN, true)),
				halt(Haltesorte.WASSER, "Friedhof", 4_100.0, "am Weg", Zeitangabe("Wasser möglich", Zeitton.GRAU, null)),
				halt(Haltesorte.BAECKER, "Bäckerei Lange", 6_800.0, "+300 m", Zeitangabe("noch 20 min offen", Zeitton.ORANGE, true)),
				halt(Haltesorte.WC, "WC Stadtpark", 7_200.0, "am Weg", Zeitangabe("Zeiten unbekannt", Zeitton.GRAU, null)),
				halt(Haltesorte.MARKT, "Supermarkt", 11_500.0, "+900 m", Zeitangabe("geschlossen", Zeitton.ROT, false)),
			),
			null,
		)

		// Beispiel mit Route: zwei Anstiege, Ziel nach 12,4 km
		fun vorschauRoute(anzahl: Int): Routenbild? {
			val halte = listOf(
				halt(Haltesorte.CAFE, "Café am Markt", 2_400.0, "am Weg", Zeitangabe("bis 18:00", Zeitton.GRUEN, true)),
				halt(Haltesorte.WASSER, "Friedhof", 4_100.0, "+50 m", Zeitangabe("Wasser", Zeitton.GRAU, null)),
				halt(Haltesorte.BAECKER, "Bäckerei Lange", 6_800.0, "+100 m", Zeitangabe("noch 20 min", Zeitton.ORANGE, true)),
				halt(Haltesorte.WC, "WC Stadtpark", 7_200.0, "am Weg", Zeitangabe("Zeiten unbekannt", Zeitton.GRAU, null)),
			)
			val anstiege = listOf(Anstieg(4_200.0, 660.0, 6.5, 43.0), Anstieg(7_000.0, 1_270.0, 3.3, 42.0))
			return HalteRoute.bauen(halte, anstiege, 0.0, 12_400.0, anzahl) { meter ->
				val km = meter / 1000
				40 + 1.5 * kotlin.math.sin(km * 2.1) + when {
					km < 4.2 -> 0.0
					km < 4.86 -> (km - 4.2) * 65
					km < 7.0 -> 43.0
					km < 8.27 -> 43 + (km - 7.0) * 33
					km < 9.0 -> 85 - (km - 8.27) * 25
					else -> 67.0
				}
			}
		}
	}
}

class HalteReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		if (intent.hasExtra(INFO)) {
			HalteInfo.umschalten(intent.getStringExtra(INFO)?.takeIf { it.isNotEmpty() }, System.currentTimeMillis())
			return
		}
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
		private const val INFO_NUMMER = 320
		private const val INFO = "info"

		// Öffnet das Infofeld zu einer Kachel; ohne Schlüssel schließt es
		fun info(context: Context, schluessel: String?): PendingIntent {
			val intent = Intent(context, HalteReceiver::class.java).setData(Uri.parse("info:${schluessel.orEmpty()}")).putExtra(INFO, schluessel.orEmpty())
			return klick(context, INFO_NUMMER, intent)
		}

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
