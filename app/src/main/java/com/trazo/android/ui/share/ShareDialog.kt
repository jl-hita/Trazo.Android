package com.trazo.android.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.trazo.android.R
import com.trazo.android.diagnostics.Diagnostics
import com.trazo.android.ui.common.ChipGroup
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

private const val WIDTH = 1080
private const val MARGIN = 88f

/** Draws the card. It always has the dark look of the brand, whatever theme the app is in. */
internal fun renderCard(content: CardContent, vertical: Boolean): Bitmap {
    val height = if (vertical) 1920 else WIDTH
    val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), Paint().apply {
        shader = LinearGradient(
            0f, 0f, WIDTH * 0.6f, height.toFloat(),
            intArrayOf(0xFF2B5585.toInt(), 0xFF152238.toInt(), 0xFF0B0F17.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    })

    fun fill(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
    fun text(size: Float, color: Long, bold: Boolean = false, spacing: Float = 0f, centred: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toInt()
        textSize = size
        letterSpacing = spacing
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (centred) textAlign = Paint.Align.CENTER
    }
    // Shrinks to fit before cutting: a long figure or name should still be read whole.
    fun line(value: String, x: Float, y: Float, paint: TextPaint, width: Float) {
        val needed = paint.measureText(value)
        // Text does not scale exactly with its size: aim a little under the width, or it is still cut.
        if (needed > width) paint.textSize *= (width * 0.95f / needed).coerceAtLeast(0.45f)
        canvas.drawText(TextUtils.ellipsize(value, paint, width, TextUtils.TruncateAt.END).toString(), x, y, paint)
    }
    fun hexagon(x: Float, y: Float, radius: Float, paint: Paint) = canvas.drawPath(Path().apply {
        for (i in 0..5) {
            val angle = Math.toRadians(60.0 * i - 90)
            val px = x + radius * cos(angle).toFloat()
            val py = y + radius * sin(angle).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }, paint)

    // Two slanted strokes in the corner: the trace of the brand.
    fun stroke(offset: Float, color: Long) = canvas.drawPath(Path().apply {
        moveTo(WIDTH - 260f + offset, 0f); lineTo(WIDTH - 170f + offset, 0f)
        lineTo(WIDTH - 340f + offset, 270f); lineTo(WIDTH - 430f + offset, 270f); close()
    }, fill(color))
    stroke(60f, 0x40FFFFFF)
    stroke(220f, 0x22FFFFFF)

    val inner = WIDTH - 2 * MARGIN
    val top = if (vertical) 200f else 112f
    canvas.drawText("TRAZO", MARGIN, top, text(52f, 0xFFF2F6FC, bold = true, spacing = 0.18f))
    canvas.drawText("STRENGTH, ENGINEERED.", MARGIN, top + 42f, text(22f, 0xFF8FC1F5, bold = true, spacing = 0.2f))

    var y = top + if (vertical) 220f else 142f
    line(content.headline, MARGIN, y, text(70f, 0xFFF2F6FC, bold = true), inner)
    content.date?.let { line(it, MARGIN, y + 54f, text(34f, 0xFFC3D2E6), inner) }

    // The first figure is the one the card is about.
    content.figures.firstOrNull()?.let { hero ->
        // Alone on the card, the badge takes the middle of the free space.
        val alone = content.figures.size == 1 && content.names.isEmpty()
        val centre = if (vertical) { if (alone) 1100f else 960f } else { if (alone) 650f else 520f }
        val radius = if (vertical) 300f else 205f
        hexagon(WIDTH / 2f, centre, radius, fill(0x1FFFFFFF))
        hexagon(WIDTH / 2f, centre, radius * 0.86f, fill(0x22FFFFFF))
        hexagon(WIDTH / 2f, centre, radius, fill(0x8F8FC1F5).apply { style = Paint.Style.STROKE; strokeWidth = 6f })
        val number = text(if (vertical) 190f else 140f, 0xFFFFFFFF, bold = true, centred = true)
        line(hero.value, WIDTH / 2f, centre + number.textSize * 0.2f, number, radius * 1.6f)
        line(hero.label, WIDTH / 2f, centre + radius * 0.48f, text(34f, 0xFFC3D2E6, centred = true), radius * 1.4f)
    }

    val rest = content.figures.drop(1)
    y = if (vertical) 1360f else 770f
    if (rest.isNotEmpty()) {
        val gap = 24f
        val tile = (inner - gap * (rest.size - 1)) / rest.size
        rest.forEachIndexed { index, figure ->
            val x = MARGIN + index * (tile + gap)
            canvas.drawRoundRect(x, y, x + tile, y + 150f, 28f, 28f, fill(0x1FFFFFFF))
            line(figure.value, x + tile / 2, y + 78f, text(60f, 0xFFF2F6FC, bold = true, centred = true), tile - 32f)
            line(figure.label, x + tile / 2, y + 122f, text(28f, 0xFFC3D2E6, centred = true), tile - 32f)
        }
        y += 150f
    }

    y += 62f
    val name = text(34f, 0xFFF2F6FC)
    // A square card has room for two rows of names; a tall one lists them all.
    content.names.take(if (vertical) content.names.size else 2).forEach {
        if (y < height - 30f) {
            hexagon(MARGIN + 10f, y - 11f, 11f, fill(0xFF7FD6A8))
            line(it, MARGIN + 40f, y, TextPaint(name), inner - 40f)
        }
        y += 50f
    }
    return bitmap
}

/** Writes the card to the app's cache and hands it to the app the user picks; nothing else leaves the phone. */
private fun send(context: Context, bitmap: Bitmap) {
    val folder = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(folder, "trazo.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".share", file)
    val intent = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(intent, null))
}

/** Preview of the card with what it says under the user's control. */
@Composable
fun ShareDialog(source: ShareSource, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var dates by rememberSaveable { mutableStateOf(true) }
    var names by rememberSaveable { mutableStateOf(false) }
    var loads by rememberSaveable { mutableStateOf(false) }
    var vertical by rememberSaveable { mutableStateOf(false) }
    val options = ShareOptions(dates, names, loads, vertical)
    val bitmap = remember(source, options) { renderCard(cardOf(source, options), vertical) }
    val failed = stringResource(R.string.xp_share_failed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.xp_share_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(
                    bitmap.asImageBitmap(), contentDescription = source.headline,
                    modifier = Modifier.heightIn(max = 320.dp).align(Alignment.CenterHorizontally)
                )
                Text(stringResource(R.string.xp_share_choose), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                val square = stringResource(R.string.xp_share_square)
                val tall = stringResource(R.string.xp_share_story)
                ChipGroup(listOf("square", "tall"), setOf(if (vertical) "tall" else "square"), { if (it == "tall") tall else square }, { vertical = it == "tall" })
                if (source.date != null) Choice(stringResource(R.string.xp_share_dates), dates) { dates = it }
                if (source.names.isNotEmpty()) Choice(stringResource(R.string.xp_share_names), names) { names = it }
                if (source.figures.any { it.load }) Choice(stringResource(R.string.xp_share_loads), loads) { loads = it }
            }
        },
        confirmButton = {
            TrazoButton(onClick = {
                runCatching { send(context, bitmap) }.onFailure {
                    Diagnostics.report(it)
                    Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) }
        },
        dismissButton = { TrazoLink(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_close)) } }
    )
}

@Composable
private fun Choice(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = MinTouch), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = onChange)
    }
}
