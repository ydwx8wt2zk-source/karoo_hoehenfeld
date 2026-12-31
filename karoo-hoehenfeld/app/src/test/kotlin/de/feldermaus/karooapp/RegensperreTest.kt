/*
 * Datei: RegensperreTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RegensperreTest {
	private var entsperrt = 0
	private val ansicht = Sperransicht(RuntimeEnvironment.getApplication()) { entsperrt++ }.apply { layout(0, 0, 480, 800) }

	private fun beruehren(art: Int, x: Float, y: Float) {
		val zeit = SystemClock.uptimeMillis()
		val ereignis = MotionEvent.obtain(zeit, zeit, art, x, y, 0)
		// Jede Berührung wird geschluckt, nichts kommt bei der Seite darunter an
		assertTrue(ansicht.onTouchEvent(ereignis))
		ereignis.recycle()
	}

	private fun ziehen(von: Float, bis: Float, y: Float = 734f) {
		beruehren(MotionEvent.ACTION_DOWN, von, y)
		beruehren(MotionEvent.ACTION_MOVE, (von + bis) / 2, y)
		beruehren(MotionEvent.ACTION_MOVE, bis, y)
		beruehren(MotionEvent.ACTION_UP, bis, y)
	}

	private fun speichern(name: String) {
		val bild = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
		bild.eraseColor(Color.LTGRAY)
		ansicht.draw(Canvas(bild))
		val datei = File("build/vorschau/$name.png")
		datei.parentFile?.mkdirs()
		datei.outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	@Test
	fun entsperrenNurMitDemSchieber() {
		// Der Schieber ist verborgen, Wischen bewirkt nichts
		ziehen(66f, 460f)
		assertEquals(0, entsperrt)
		// Tropfen irgendwo holen ihn nicht hervor
		beruehren(MotionEvent.ACTION_DOWN, 200f, 400f)
		beruehren(MotionEvent.ACTION_UP, 200f, 400f)
		ziehen(66f, 460f)
		assertEquals(0, entsperrt)
		speichern("r1")
		beruehren(MotionEvent.ACTION_DOWN, 440f, 40f)
		beruehren(MotionEvent.ACTION_UP, 440f, 40f)
		speichern("r2")
		// Zu kurz gezogen oder daneben angefasst
		ziehen(66f, 250f)
		ziehen(300f, 470f)
		assertEquals(0, entsperrt)
		beruehren(MotionEvent.ACTION_DOWN, 66f, 734f)
		beruehren(MotionEvent.ACTION_MOVE, 420f, 734f)
		speichern("r3")
		beruehren(MotionEvent.ACTION_UP, 420f, 734f)
		assertEquals(1, entsperrt)
	}

	@Test
	fun schieberVerschwindet() {
		beruehren(MotionEvent.ACTION_DOWN, 440f, 40f)
		beruehren(MotionEvent.ACTION_UP, 440f, 40f)
		ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
		ziehen(66f, 460f)
		assertEquals(0, entsperrt)
	}

	@Test
	fun ohneErlaubnis() {
		Regensperre.sperren(RuntimeEnvironment.getApplication())
		Regensperre.entsperren()
		ShadowLooper.idleMainLooper()
	}
}
