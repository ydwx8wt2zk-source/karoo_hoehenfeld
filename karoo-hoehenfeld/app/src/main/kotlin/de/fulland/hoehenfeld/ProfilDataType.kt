/*
 * Datei: ProfilDataType.kt
 * Version: 1.2.0
 * Geändert: 19.12.2026 11:36
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnNavigationState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlin.math.sin

class ProfilDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "hoehenprofil") {

	private class Speicher {
		@Volatile
		var route: Route? = null

		@Volatile
		var abseits = false

		@Volatile
		var rest: Double? = null

		// Abseits der Route bleibt die letzte bekannte Stelle stehen
		var position: Double? = null
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)
		val klick = if (config.preview) null else ProfilReceiver.klick(context)

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Triple<ProfilWerte?, Boolean, Abbiegehinweis?>? = null
		executor.scheduleWithFixedDelay({
			try {
				val werte = if (config.preview) VORSCHAU else aktuell(speicher, Einstellungen.reichweite(context))
				val stand = Triple(werte, istNacht(context), if (config.preview) null else Abbiegen.hinweis())
				if (stand != letzterStand) {
					emitter.updateView(ProfilAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, werte, stand.second, klick, stand.third))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Höhenprofil: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun aktuell(speicher: Speicher, reichweite: Reichweite): ProfilWerte? {
		val route = speicher.route ?: return null
		val rest = speicher.rest
		if (rest != null && !speicher.abseits) speicher.position = (route.laenge - rest).coerceIn(0.0, route.laenge)
		return Profil.ausschnitt(route, speicher.position ?: 0.0, reichweite)?.let { it.copy(wind = Abbiegen.windstreifen(it.start, it.km * 1000)) }
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		return listOf(
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { speicher.rest = it },
			karooSystem.addConsumer { event: OnNavigationState ->
				val alt = speicher.route
				when (val zustand = event.state) {
					is OnNavigationState.NavigationState.NavigatingRoute -> {
						speicher.route = route(zustand.routeElevationPolyline, zustand.routeDistance, zustand.climbs)
						speicher.abseits = zustand.rejoinPolyline != null || zustand.rejoinDistance != null
					}
					is OnNavigationState.NavigationState.NavigatingToDestination -> {
						speicher.route = route(zustand.elevationPolyline, null, zustand.climbs)
						speicher.abseits = false
					}
					else -> speicher.route = null
				}
				if (alt != speicher.route) speicher.position = null
			},
		)
	}

	private fun route(polyline: String?, laenge: Double?, anstiege: List<OnNavigationState.NavigationState.Climb>): Route? {
		val punkte = polyline?.let { Profil.dekodieren(it) }?.takeIf { it.size >= 2 } ?: return null
		return Route(punkte, laenge ?: punkte.last().meter, anstiege.map { Anstieg(it.startDistance, it.length, it.grade, it.totalElevation) })
	}

	companion object {
		// Beispielroute für die Seitenbearbeitung auf dem Karoo
		val BEISPIEL = Route(
			(0..800).map {
				val km = it / 10.0
				HoehenPunkt(km * 1000, 180 + 14 * sin(km / 1.1) + 160 * exp(-((km - 6.4) / 1.7) * ((km - 6.4) / 1.7)) + 120 * exp(-((km - 52) / 9) * ((km - 52) / 9)))
			},
			80_000.0,
			listOf(Anstieg(3_400.0, 2_800.0, 5.2, 146.0)),
		)
		private val VORSCHAU = Profil.ausschnitt(BEISPIEL, 0.0, Reichweite.KM10)
	}
}

// Schaltet beim Antippen die gezeigte Entfernung weiter
class ProfilReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Einstellungen.reichweiteSetzen(context, Einstellungen.reichweite(context).naechste())
	}

	companion object {
		fun klick(context: Context): PendingIntent {
			return PendingIntent.getBroadcast(
				context,
				1,
				Intent(context, ProfilReceiver::class.java),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
