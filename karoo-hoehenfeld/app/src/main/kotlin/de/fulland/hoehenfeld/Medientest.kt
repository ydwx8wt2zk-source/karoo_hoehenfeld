/*
 * Datei: Medientest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 14:02
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.media.AudioManager

// Zeigt, ob der Musik-Player des Karoo für andere Apps erreichbar ist. Liest nur, ruft nichts davon auf.
object Medientest {
	private const val TEILE = PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
	private val PAKET = Regex("hammerhead", RegexOption.IGNORE_CASE)
	private val THEMA = Regex("media|music|player|volume|companion", RegexOption.IGNORE_CASE)
	private val STROEME = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM)

	@Suppress("DEPRECATION")
	fun bericht(context: Context): String {
		val verwaltung = context.packageManager
		val pakete = verwaltung.getInstalledPackages(0).map { it.packageName }.filter { PAKET.containsMatchIn(it) }.sorted()
		val funde = pakete.mapNotNull { name ->
			val paket = try {
				verwaltung.getPackageInfo(name, TEILE)
			} catch (e: PackageManager.NameNotFoundException) {
				return@mapNotNull null
			}
			zeilen(paket) { recht -> frei(verwaltung, recht) }.takeIf { it.isNotEmpty() }?.let { "${kurz(name)} ${paket.versionName.orEmpty()}\n${it.joinToString("\n")}" }
		}
		return "${pakete.size} Karoo-Apps geprüft\n\n" + funde.joinToString("\n\n").ifEmpty { "Nichts zum Thema Musik gefunden." }
	}

	fun zeilen(paket: PackageInfo, frei: (String) -> Boolean): List<String> {
		val alle: List<ComponentInfo> = paket.services.orEmpty().toList() + paket.receivers.orEmpty().toList() + paket.providers.orEmpty().toList()
		return alle.filter { THEMA.containsMatchIn(it.name.substringAfterLast('.')) || it is ServiceInfo && THEMA.containsMatchIn(paket.packageName) }
			.map { teil ->
				val recht = when (teil) {
					is ServiceInfo -> teil.permission
					is ProviderInfo -> teil.readPermission
					is android.content.pm.ActivityInfo -> teil.permission
					else -> null
				}
				val stand = when {
					!teil.exported -> "gesperrt"
					recht == null -> "OFFEN"
					frei(recht) -> "OFFEN mit ${recht.substringAfterLast('.')}"
					else -> "geschützt"
				}
				val art = if (teil is ServiceInfo) "D" else if (teil is ProviderInfo) "P" else "E"
				"$stand · $art · ${teil.name.substringAfterLast('.')}"
			}
			.distinct()
			.sortedBy { if (it.startsWith("OFFEN")) 0 else if (it.startsWith("gesch")) 1 else 2 }
	}

	// Drückt einmal „lauter“ und nimmt eine Änderung am Karoo selbst wieder zurück
	fun lauter(context: Context): String {
		val ton = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
		val vorher = STROEME.map { ton.getStreamVolume(it) }
		ton.adjustVolume(AudioManager.ADJUST_RAISE, 0)
		Thread.sleep(400)
		val geaendert = STROEME.indices.filter { ton.getStreamVolume(STROEME[it]) != vorher[it] }
		geaendert.forEach {
			try {
				ton.setStreamVolume(STROEME[it], vorher[it], 0)
			} catch (e: SecurityException) {
				return "Der Karoo selbst wurde lauter, nicht das iPhone. Bitte am Karoo wieder leiser stellen."
			}
		}
		return if (geaendert.isEmpty()) "Befehl gesendet, am Karoo selbst hat sich nichts geändert. Ist das iPhone lauter geworden?" else "Der Karoo selbst wurde lauter, nicht das iPhone. Ist schon zurückgestellt."
	}

	private fun frei(verwaltung: PackageManager, recht: String): Boolean = try {
		@Suppress("DEPRECATION")
		val stufe = verwaltung.getPermissionInfo(recht, 0).protectionLevel and PermissionInfo.PROTECTION_MASK_BASE
		stufe == PermissionInfo.PROTECTION_NORMAL || stufe == PermissionInfo.PROTECTION_DANGEROUS
	} catch (e: PackageManager.NameNotFoundException) {
		false
	}

	private fun kurz(paket: String): String = paket.removePrefix("io.hammerhead.").removePrefix("com.hammerhead.")
}
