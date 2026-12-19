/*
 * Datei: MenuTest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 18:05
 */
package de.fulland.hoehenfeld

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class MenuTest {
	// Im Test gibt es keinen Dienst des Karoo, die Verbindung kommt nie zustande
	@Before
	fun ohneKaroo() {
		shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable("KarooSystem")
	}

	private fun speichern(name: String, ansicht: View) {
		ansicht.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
		ansicht.layout(0, 0, 480, 800)
		val bild = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
		ansicht.draw(Canvas(bild))
		val datei = File("build/vorschau/$name.png")
		datei.parentFile?.mkdirs()
		datei.outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	@Test
	fun menu() {
		val app = Robolectric.buildActivity(MainActivity::class.java).setup().get()
		val inhalt = app.findViewById<View>(R.id.menu_kopf).parent as View
		fun titel() = app.findViewById<TextView>(R.id.menu_titel).text.toString()
		speichern("e0", inhalt)
		for ((nummer, seite) in Menuseite.entries.withIndex()) {
			app.findViewById<View>(seite.zeile).performClick()
			assertEquals(app.getString(seite.titel), titel())
			assertEquals(View.VISIBLE, app.findViewById<View>(seite.inhalt).visibility)
			assertEquals(View.GONE, app.findViewById<View>(R.id.seite_menu).visibility)
			speichern("e${nummer + 1}", inhalt)
			@Suppress("DEPRECATION")
			app.onBackPressed()
			assertEquals("KarooApp", titel())
		}
		assertFalse(app.isFinishing)
		@Suppress("DEPRECATION")
		app.onBackPressed()
		assertTrue(app.isFinishing)
	}

	@Test
	fun wetterdauer() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.WETTER.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		assertEquals("Wetter", app.findViewById<TextView>(R.id.menu_titel).text.toString())
		val wert = app.findViewById<TextView>(R.id.wetterdauer_wert)
		assertEquals("10 Sekunden", wert.text.toString())
		app.findViewById<View>(R.id.wetterdauer_plus).performClick()
		assertEquals(15, Einstellungen.wetterdauer(app))
		repeat(10) { app.findViewById<View>(R.id.wetterdauer_plus).performClick() }
		assertEquals(0, Einstellungen.wetterdauer(app))
		assertEquals("bis zum Antippen", wert.text.toString())
		repeat(10) { app.findViewById<View>(R.id.wetterdauer_minus).performClick() }
		assertEquals("5 Sekunden", wert.text.toString())
	}
}
