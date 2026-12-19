/*
 * Datei: Gruppendienst.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 16:51
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class Nachricht(val art: String, val text: String, val symbol: Int) {
	VERLOREN("verloren", "Hab dich verloren", R.drawable.ic_map_pin_question),
	STURZ("sturz", "Bin gestürzt", R.drawable.ic_alert_triangle),
	LANGSAMER("langsamer", "Mach mal langsamer", R.drawable.ic_arrow_big_down_lines),
	HUNGER("hunger", "Ich hab Hunger", R.drawable.ic_apple),
	KLO("klo", "Ich muss aufs Klo", R.drawable.ic_toilet_paper),
	GUT("gut", "Alles gut", R.drawable.ic_thumb_up),
	;

	companion object {
		fun lesen(art: String): Nachricht? = entries.firstOrNull { it.art == art }
	}
}

data class Ort(val lat: Double, val lng: Double, val kurs: Double? = null)

// Wird als Hinweis eingeblendet; dringend klingt lauter und bleibt stehen
data class Gruppenmeldung(val kennung: String, val symbol: Int, val titel: String, val text: String, val nachricht: Nachricht? = null, val gut: Boolean = false)

data class Treffpunkt(val name: String, val ort: Ort, val zeit: Long)

// Sendet und holt Nachrichten der Gruppe, kennt weder Anzeige noch Zeitplan
class Gruppendienst(private val context: Context, private val netz: Netz) {
	private class Auftrag(val nachricht: Nachricht, val ort: Ort?, val zeit: Long)

	private val offen = ArrayDeque<Auftrag>()
	private val bestaetigt = mutableMapOf<Long, Int>()
	private var empfangFehlt = false

	@Volatile
	var eigenerOrt: Ort? = null

	// Letzter Ort eines Mitfahrers, der Hilfe braucht oder verloren ging
	@Volatile
	var treffpunkt: Treffpunkt? = null
		private set

	@Volatile
	var mitglieder: List<String> = emptyList()
		private set

	@Synchronized
	fun senden(nachricht: Nachricht, jetzt: Long): List<Gruppenmeldung> {
		offen.addLast(Auftrag(nachricht, eigenerOrt, jetzt))
		return abgleichen(jetzt)
	}

	// Schickt Wartendes und holt Neues, ohne Empfang bleibt die Nachricht zehn Minuten in der Warteschlange
	@Synchronized
	fun abgleichen(jetzt: Long): List<Gruppenmeldung> {
		val meldungen = mutableListOf<Gruppenmeldung>()
		while (offen.isNotEmpty() && jetzt - offen.first().zeit > WARTEN_MS) {
			val verfallen = offen.removeFirst()
			meldungen += Gruppenmeldung("gesendet", R.drawable.ic_wifi_off, "Nicht gesendet", verfallen.nachricht.text)
		}
		do {
			val auftrag = offen.firstOrNull()
			val antwort = anfragen(auftrag, jetzt)
			when {
				antwort.ok -> {
					if (auftrag != null) offen.removeFirst()
					empfangFehlt = false
					meldungen += auswerten(JSONObject(antwort.text), auftrag, jetzt)
				}
				antwort.status in 400..499 -> {
					if (auftrag != null) {
						offen.removeFirst()
						meldungen += Gruppenmeldung("gesendet", R.drawable.ic_alert_triangle, "Nicht gesendet", fehler(antwort))
					}
					return meldungen
				}
				else -> {
					if (auftrag != null && !empfangFehlt) meldungen += Gruppenmeldung("gesendet", R.drawable.ic_wifi_off, "Kein Empfang", "Wird weiter versucht: ${auftrag.nachricht.text}")
					empfangFehlt = auftrag != null
					return meldungen
				}
			}
		} while (offen.isNotEmpty())
		return meldungen
	}

	// Prüft die Einstellungen und liefert einen Text für die App
	@Synchronized
	fun pruefen(jetzt: Long): String {
		val antwort = anfragen(null, jetzt)
		return when {
			antwort.ok -> {
				auswerten(JSONObject(antwort.text), null, jetzt)
				if (mitglieder.isEmpty()) "Verbunden. Von den anderen ist gerade niemand da." else "Verbunden. Dabei: ${mitglieder.joinToString(", ")}"
			}
			antwort.keinEmpfang -> "Keine Verbindung zum Server."
			else -> fehler(antwort)
		}
	}

	private fun anfragen(auftrag: Auftrag?, jetzt: Long): Antwort {
		val inhalt = JSONObject()
			.put("code", Gruppeneinstellung.code(context))
			.put("name", Gruppeneinstellung.name(context))
			.put("geraet", Gruppeneinstellung.geraet(context))
			.put("seit", Gruppeneinstellung.letzte(context))
		if (auftrag != null) {
			inhalt.put("aktion", "senden").put("art", auftrag.nachricht.art)
			auftrag.ort?.let { inhalt.put("lat", it.lat).put("lng", it.lng) }
		}
		return netz.senden("POST", ADRESSE, mapOf("Content-Type" to "application/json"), inhalt.toString())
	}

	private fun auswerten(daten: JSONObject, gesendet: Auftrag?, jetzt: Long): List<Gruppenmeldung> {
		val meldungen = mutableListOf<Gruppenmeldung>()
		val ersterAbruf = Gruppeneinstellung.letzte(context) == 0L
		mitglieder = daten.optJSONArray("mitglieder")?.let { liste -> (0 until liste.length()).map { liste.getString(it) } }.orEmpty()

		if (gesendet != null) {
			bestaetigt[daten.optLong("gesendet")] = 0
			val text = gesendet.nachricht.text + if (mitglieder.isEmpty()) ". Gerade ist niemand erreichbar." else ""
			meldungen += Gruppenmeldung("gesendet", R.drawable.ic_send, "Gesendet", text, gut = mitglieder.isNotEmpty())
		}
		daten.optJSONArray("eigene").objekte().forEach { eigene ->
			val id = eigene.optLong("id")
			val bekannt = bestaetigt[id] ?: return@forEach
			val namen = eigene.optJSONArray("angekommen")?.let { liste -> (0 until liste.length()).map { liste.getString(it) } }.orEmpty()
			if (namen.size > bekannt) {
				bestaetigt[id] = namen.size
				val text = Nachricht.lesen(eigene.optString("art"))?.text.orEmpty()
				meldungen += Gruppenmeldung("angekommen", R.drawable.ic_thumb_up, "Angekommen", "$text: bei ${namen.joinToString(", ")}", gut = true)
			}
		}
		daten.optJSONArray("nachrichten").objekte().forEach { eintrag ->
			val nachricht = Nachricht.lesen(eintrag.optString("art")) ?: return@forEach
			val alter = eintrag.optLong("alter")
			val ort = if (eintrag.isNull("lat") || eintrag.isNull("lng")) null else Ort(eintrag.optDouble("lat"), eintrag.optDouble("lng"))
			val name = eintrag.optString("name")
			if (ort != null && (nachricht == Nachricht.STURZ || nachricht == Nachricht.VERLOREN)) treffpunkt = Treffpunkt(name, ort, jetzt - alter * 1000)
			// Wer neu dazukommt, soll nicht die ganze letzte Stunde nachlesen
			if (ersterAbruf && nachricht != Nachricht.STURZ && alter > 300) return@forEach
			val lage = listOfNotNull(ort?.let { Lage.text(eigenerOrt, it) }, if (alter >= 90) "vor ${(alter / 60.0).roundToInt()} Min." else null)
			// Der Karoo kürzt die kleine Überschrift, deshalb steht die Nachricht im großen Text
			meldungen += Gruppenmeldung("nachricht-${eintrag.optLong("id")}", nachricht.symbol, name, (listOf(nachricht.text) + lage).joinToString("\n"), nachricht)
		}
		Gruppeneinstellung.letzteSetzen(context, daten.optLong("letzte"))
		return meldungen
	}

	private fun fehler(antwort: Antwort): String = try {
		JSONObject(antwort.text).getString("fehler")
	} catch (e: JSONException) {
		"Der Server antwortet nicht richtig (${antwort.status})."
	}

	private fun JSONArray?.objekte(): List<JSONObject> = this?.let { liste -> (0 until liste.length()).mapNotNull { liste.optJSONObject(it) } }.orEmpty()

	private companion object {
		const val ADRESSE = "https://karoo.fulland.bike/"
		const val WARTEN_MS = 10 * 60_000L
	}
}

// Entfernung und Richtung aus Sicht des Fahrers
object Lage {
	fun text(eigen: Ort?, ziel: Ort): String? {
		if (eigen == null) return null
		val nord = (ziel.lat - eigen.lat) * 111_195
		val ost = (ziel.lng - eigen.lng) * 111_195 * cos(Math.toRadians(eigen.lat))
		val meter = hypot(nord, ost)
		if (meter < 50) return "Ganz in deiner Nähe"
		val entfernung = if (meter < 975) "${(meter / 50).roundToInt() * 50} m" else "${Format.dezimal(meter / 1000)} km"
		val kurs = eigen.kurs ?: return "$entfernung entfernt"
		val winkel = Strecke.winkel(Math.toDegrees(atan2(ost, nord)) - kurs)
		return entfernung + when {
			abs(winkel) <= 60 -> " vor dir"
			abs(winkel) >= 120 -> " hinter dir"
			winkel > 0 -> " rechts von dir"
			else -> " links von dir"
		}
	}
}

object Gruppeneinstellung {
	// Ohne leicht verwechselbare Zeichen wie 0 und O
	private const val ZEICHEN = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
	private const val CODE = "code"
	private const val NAME = "name"
	private const val GERAET = "geraet"
	private const val LETZTE = "letzte"

	fun code(context: Context): String = speicher(context).getString(CODE, "").orEmpty()

	fun name(context: Context): String = speicher(context).getString(NAME, "").orEmpty()

	fun eingerichtet(context: Context): Boolean = code(context).isNotEmpty() && name(context).isNotEmpty()

	fun setzen(context: Context, name: String, code: String) {
		val neu = code.trim().uppercase()
		val bearbeiten = speicher(context).edit().putString(NAME, name.trim().take(20)).putString(CODE, neu)
		if (neu != code(context)) bearbeiten.remove(LETZTE)
		bearbeiten.apply()
	}

	fun letzte(context: Context): Long = speicher(context).getLong(LETZTE, 0)

	fun letzteSetzen(context: Context, id: Long) {
		speicher(context).edit().putLong(LETZTE, id).apply()
	}

	// Zufällige Kennung, damit niemand seine eigenen Nachrichten bekommt
	@Synchronized
	fun geraet(context: Context): String {
		speicher(context).getString(GERAET, null)?.let { return it }
		val neu = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
		speicher(context).edit().putString(GERAET, neu).apply()
		return neu
	}

	fun neuerCode(): String = SecureRandom().let { zufall -> (1..8).map { ZEICHEN[zufall.nextInt(ZEICHEN.length)] }.joinToString("") }

	private fun speicher(context: Context): SharedPreferences = context.getSharedPreferences("gruppe", Context.MODE_PRIVATE)
}
