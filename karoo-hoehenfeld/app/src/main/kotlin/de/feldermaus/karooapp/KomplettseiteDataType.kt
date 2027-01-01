/*
 * Datei: KomplettseiteDataType.kt
 * Version: 1.27.0
 * Geändert: 01.01.2027 17:32
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KomplettseiteDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "komplettseite") {

	private data class Stand(val werte: SeitenWerte, val nacht: Boolean, val abbiegen: Abbiegehinweis?, val anstieg: Anstiegslage?, val schnell: SchnellStand?, val instrumente: Instrumente)

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		if (!config.preview) Seitendaten.anmelden(karooSystem)

		val klick = if (config.preview) null else VerpflegungReceiver.klick(context)
		val nebenKlicks = if (config.preview) null else NebenwertReceiver.klicks(context)
		val anstiegKlick = if (config.preview) null else AnstiegReceiver.klick(context)
		val schnellKlicks = if (config.preview) null else SchnellReceiver.klicks(context)
		val lichtKlicks = if (config.preview) null else LichtReceiver.klicks(context)

		// Der Karoo nimmt höchstens eine Aktualisierung pro Sekunde an
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val licht = if (config.preview) null else Licht.anzeige(System.currentTimeMillis()).takeIf { it.lage == Lichtlage.DA }
				val werte = if (config.preview) SeitenWerte.VORSCHAU else Seitendaten.werte(context, licht)
				val verkehr = Radarverkehr.stand(System.currentTimeMillis(), Einstellungen.radarGrenze(context))
				// Kommt ein Auto, hat die Straße Vorrang
				if (verkehr.autos.isNotEmpty()) Lichtmenue.schliessen()
				val routenbild = if (config.preview) null else Abbiegen.hoehenbild()
				val hoehenbild = routenbild ?: if (config.preview) null else Fahrtverlauf.hoehenbild()
				val instrumente = if (config.preview) {
					Instrumente.VORSCHAU.copy(farbig = true)
				} else {
					Instrumente(Fahrtverlauf.zonenzeit(), hoehenbild, Fahrtverlauf.tempo(), Regenstreifen.stufen(System.currentTimeMillis()), farbig = true, licht = licht?.stufe, menue = licht != null && Lichtmenue.offen(System.currentTimeMillis()), verkehr = verkehr, neben = Messfeld.entries.associateWith { feld -> Einstellungen.nebenwert(context, feld) }, wechsel = Wechselfeld.stand(context, System.currentTimeMillis()), profil = Profilmarken.stand(context, System.currentTimeMillis(), hoehenbild, routenbild != null, werte.geschwindigkeit))
				}
				if (!config.preview) Abbiegeleiste.eigeneSeite = System.currentTimeMillis()
				val stand = Stand(werte, istNacht(context), if (config.preview) null else Abbiegen.hinweis(context), if (config.preview) null else Abbiegen.anstieg(), if (config.preview) null else Schnellzugriff.stand(context, System.currentTimeMillis()), instrumente)
				if (stand != letzterStand) {
					emitter.updateView(
						SeitenAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.werte, stand.nacht, klick, stand.abbiegen, stand.anstieg, anstiegKlick, stand.schnell, schnellKlicks, stand.instrumente, lichtKlicks, nebenKlicks),
					)
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Komplettseite: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			if (!config.preview) Seitendaten.abmelden()
		}
	}
}
