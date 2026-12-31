/*
 * Datei: EinzelfeldTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class EinzelfeldTest {
	private val context = RuntimeEnvironment.getApplication()

	@Test
	fun alleFelderInJederGroesse() {
		val groessen = listOf(240 to 150, 480 to 150, 160 to 120)
		for ((nacht, name) in listOf(false to "ka_tag", true to "ka_nacht")) {
			val stand = EinzelStand.VORSCHAU.copy(nacht = nacht)
			val bogen = Bitmap.createBitmap(240 + 480 + 160 + 16, Einzelfeld.entries.size * 156, Bitmap.Config.ARGB_8888)
			val leinwand = Canvas(bogen).apply { drawColor(Color.DKGRAY) }
			Einzelfeld.entries.forEachIndexed { reihe, feld ->
				var x = 0f
				for ((breite, hoehe) in groessen) {
					val bild = EinzelAnsicht.bild(context, feld, breite, hoehe, stand)
					assertEquals(breite, bild.width)
					assertEquals(hoehe, bild.height)
					leinwand.drawBitmap(bild, x, reihe * 156f, null)
					x += breite + 8f
				}
			}
			File("build/vorschau").mkdirs()
			File("build/vorschau/$name.png").outputStream().use { bogen.compress(Bitmap.CompressFormat.PNG, 100, it) }
		}
	}
}
