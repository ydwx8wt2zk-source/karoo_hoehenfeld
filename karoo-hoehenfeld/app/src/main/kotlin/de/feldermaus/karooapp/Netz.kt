/*
 * Datei: Netz.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.HttpResponseState
import io.hammerhead.karooext.models.OnHttpResponse
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

// status 0 bedeutet, dass keine Verbindung zustande kam
class Antwort(val status: Int, val text: String = "", val warten: Long? = null) {
	val ok: Boolean
		get() = status in 200..299

	val keinEmpfang: Boolean
		get() = status <= 0
}

interface Netz {
	fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort
}

// Anfragen über WLAN oder über das gekoppelte Handy, wartet auf die Antwort
class KarooNetz(private val karooSystem: KarooSystemService) : Netz {
	override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
		val antworten = ArrayBlockingQueue<Antwort>(1)
		val anfrage = OnHttpResponse.MakeHttpRequest(
			method = methode,
			url = adresse,
			headers = kopf,
			body = if (methode == "GET") null else inhalt.orEmpty().toByteArray(),
			waitForConnection = false,
		)
		val id = karooSystem.addConsumer(anfrage, onError = { antworten.offer(Antwort(0)) }) { event: OnHttpResponse ->
			(event.state as? HttpResponseState.Complete)?.let { antworten.offer(lesen(it)) }
		}
		return try {
			antworten.poll(ZEITLIMIT, TimeUnit.SECONDS) ?: Antwort(0)
		} finally {
			karooSystem.removeConsumer(id)
		}
	}

	private fun lesen(antwort: HttpResponseState.Complete): Antwort {
		val warten = antwort.headers.entries.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }?.value?.trim()?.toLongOrNull()
		val text = try {
			entpacken(antwort.body ?: ByteArray(0))
		} catch (e: Exception) {
			return Antwort(0)
		}
		return Antwort(antwort.statusCode, text, warten)
	}

	companion object {
		private const val ZEITLIMIT = 25L

		fun entpacken(daten: ByteArray): String {
			val gepackt = daten.size > 2 && daten[0] == 0x1F.toByte() && daten[1] == 0x8B.toByte()
			return String(if (gepackt) GZIPInputStream(daten.inputStream()).use { it.readBytes() } else daten, Charsets.UTF_8)
		}
	}
}
