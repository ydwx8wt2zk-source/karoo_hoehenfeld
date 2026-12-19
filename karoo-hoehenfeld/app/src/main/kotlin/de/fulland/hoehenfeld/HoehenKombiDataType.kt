/*
 * Datei: HoehenKombiDataType.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 06:35
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToLong

class HoehenKombiDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "hoehe-kombi") {

	private class Values {
		@Volatile
		var ascent: Double? = null

		@Volatile
		var elevation: Double? = null

		@Volatile
		var grade: Double? = null
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		val values = Values()
		val consumers = mutableListOf<String>()

		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		if (config.preview) {
			values.ascent = 1234.0
			values.elevation = 856.0
			values.grade = 6.5
		} else {
			consumers += subscribe(DataType.Type.ELEVATION_GAIN, DataType.Field.ELEVATION_GAIN) { values.ascent = it }
			consumers += subscribe(DataType.Type.PRESSURE_ELEVATION_CORRECTION, DataType.Field.PRESSURE_ELEVATION) { values.elevation = it }
			consumers += subscribe(DataType.Type.ELEVATION_GRADE, DataType.Field.ELEVATION_GRADE) { values.grade = it }
		}

		// Der Karoo nimmt höchstens eine Aktualisierung pro Sekunde an
		val executor = Executors.newSingleThreadScheduledExecutor()
		var lastTexts: List<String>? = null
		executor.scheduleWithFixedDelay({
			val texts = listOf(
				formatMeters(values.ascent),
				formatMeters(values.elevation),
				formatGrade(values.grade),
			)
			if (texts != lastTexts) {
				emitter.updateView(buildView(context, config, texts))
				lastTexts = texts
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumers.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun subscribe(typeId: String, fieldId: String, onValue: (Double?) -> Unit): String {
		return karooSystem.addConsumer(OnStreamState.StartStreaming(typeId)) { event: OnStreamState ->
			val dataPoint = (event.state as? StreamState.Streaming)?.dataPoint
			onValue(dataPoint?.values?.get(fieldId) ?: dataPoint?.singleValue)
		}
	}

	private fun buildView(context: Context, config: ViewConfig, texts: List<String>): RemoteViews {
		val density = context.resources.displayMetrics.density
		val cellWidth = config.viewSize.first / 3f - 8f * density
		val valueHeight = config.viewSize.second - 20f * density
		val textSize = fitTextSize(texts, cellWidth, valueHeight)
		val labelVisibility = if (cellWidth >= 66f * density) View.VISIBLE else View.GONE

		return RemoteViews(context.packageName, R.layout.field_combined).apply {
			setTextViewText(R.id.value_ascent, texts[0])
			setTextViewText(R.id.value_elevation, texts[1])
			setTextViewText(R.id.value_grade, texts[2])
			for (id in listOf(R.id.value_ascent, R.id.value_elevation, R.id.value_grade)) {
				setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, textSize)
			}
			for (id in listOf(R.id.label_ascent, R.id.label_elevation, R.id.label_grade)) {
				setViewVisibility(id, labelVisibility)
			}
		}
	}

	// Größte Schrift, mit der alle drei Werte in ihre Spalte passen
	private fun fitTextSize(texts: List<String>, maxWidth: Float, maxHeight: Float): Float {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
			textSize = 100f
		}
		val widest = (texts + "8888").maxOf { paint.measureText(it) }
		val byWidth = maxWidth / widest * 100f
		val lineHeight = paint.fontMetrics.descent - paint.fontMetrics.ascent
		val byHeight = maxHeight / lineHeight * 100f
		return min(byWidth, byHeight).coerceAtLeast(12f)
	}

	private fun formatMeters(value: Double?): String {
		return value?.takeIf { it.isFinite() }?.roundToLong()?.toString() ?: NO_VALUE
	}

	private fun formatGrade(value: Double?): String {
		val rounded = value?.takeIf { it.isFinite() }?.let { (it * 10).roundToLong() / 10.0 } ?: return NO_VALUE
		return String.format(Locale.getDefault(), "%.1f", rounded)
	}

	private companion object {
		const val NO_VALUE = "–"
	}
}
