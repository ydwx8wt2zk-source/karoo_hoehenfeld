/*
 * Datei: EinzelDataType.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.widget.RemoteViews
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Ein Baustein der Komplettseite als eigenes Datenfeld, die Messwerte teilen sich alle Felder
class EinzelDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
	private val feld: Einzelfeld,
) : DataTypeImpl(extension, feld.kennung) {

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))
		if (!config.preview) Seitendaten.anmelden(karooSystem)
		val nebenKlicks = if (config.preview) null else NebenwertReceiver.klicks(context)
		val lichtKlicks = if (config.preview) null else LichtReceiver.klicks(context)
		val pauseKlick = if (config.preview) null else VerpflegungReceiver.klick(context)

		// Antippen schaltet wie auf der Komplettseite
		fun klick(): PendingIntent? = when (feld) {
			Einzelfeld.WATT -> nebenKlicks?.get(Messfeld.WATT)
			Einzelfeld.PULS -> nebenKlicks?.get(Messfeld.PULS)
			Einzelfeld.KADENZ -> nebenKlicks?.get(Messfeld.KADENZ)
			Einzelfeld.RADAR -> lichtKlicks?.get(Lichtaktion.WEITER)
			Einzelfeld.VERPFLEGUNG -> pauseKlick
			else -> null
		}

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: EinzelStand? = null
		executor.scheduleWithFixedDelay({
			try {
				val jetzt = System.currentTimeMillis()
				val licht = if (config.preview) null else Licht.anzeige(jetzt).takeIf { it.lage == Lichtlage.DA }
				val stand = if (config.preview) {
					EinzelStand.VORSCHAU.copy(nacht = istNacht(context))
				} else {
					EinzelStand(
						werte = Seitendaten.werte(context, licht),
						nacht = istNacht(context),
						neben = Messfeld.entries.associateWith { Einstellungen.nebenwert(context, it) },
						licht = licht?.stufe,
						abbiegen = if (feld == Einzelfeld.TEMPO) Abbiegen.hinweis(context) else null,
						anstieg = if (feld == Einzelfeld.GIPFEL || feld == Einzelfeld.PROFIL) Abbiegen.anstieg() else null,
						hoehenbild = if (feld == Einzelfeld.PROFIL) Abbiegen.hoehenbild() ?: Fahrtverlauf.hoehenbild() else null,
					)
				}
				if (stand != letzterStand) {
					val bild = EinzelAnsicht.bild(context, feld, config.viewSize.first, config.viewSize.second, stand)
					val views = RemoteViews(context.packageName, R.layout.field_karte).apply {
						setImageViewBitmap(R.id.karte, bild)
						klick()?.let { setOnClickPendingIntent(R.id.karte, it) }
					}
					emitter.updateView(views)
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Einzelfeld ${feld.kennung}: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			if (!config.preview) Seitendaten.abmelden()
		}
	}
}
