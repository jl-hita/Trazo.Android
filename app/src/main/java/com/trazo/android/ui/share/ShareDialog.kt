package com.trazo.android.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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

private const val WIDTH = 1080
private const val MARGIN = 88f

/** Draws the card. It always has the dark look of the brand, whatever theme the app is in. */
internal fun renderCard(content: CardContent, vertical: Boolean): Bitmap {
    val height = if (vertical) 1920 else WIDTH
    val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(0xFF0D1119.toInt())

    fun fill(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
    fun text(size: Float, color: Long, bold: Boolean = false, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toInt()
        textSize = size
        letterSpacing = spacing
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    fun line(value: String, x: Float, y: Float, paint: TextPaint, width: Float) =
        canvas.drawText(TextUtils.ellipsize(value, paint, width, TextUtils.TruncateAt.END).toString(), x, y, paint)

    // Two slanted strokes in the corner: the trace of the brand.
    fun stroke(offset: Float, color: Long) = canvas.drawPath(Path().apply {
        moveTo(WIDTH - 300f + offset, 0f); lineTo(WIDTH - 240f + offset, 0f)
        lineTo(WIDTH - 420f + offset, 300f); lineTo(WIDTH - 480f + offset, 300f); close()
    }, fill(color))
    stroke(120f, 0xFF3B6EA8)
    stroke(220f, 0xFF25456B)

    var y = if (vertical) 300f else 150f
    canvas.drawText("TRAZO", MARGIN, y, text(56f, 0xFFE8EDF5, bold = true, spacing = 0.18f))
    canvas.drawText("STRENGTH, ENGINEERED.", MARGIN, y + 46f, text(24f, 0xFF8291A6, bold = true, spacing = 0.2f))
    y += if (vertical) 260f else 170f

    val headline = text(72f, 0xFFE8EDF5, bold = true)
    line(content.headline, MARGIN, y, headline, WIDTH - 2 * MARGIN)
    content.date?.let { line(it, MARGIN, y + 58f, text(36f, 0xFFAAB6C7), WIDTH - 2 * MARGIN) }
    y += 130f

    val tile = (WIDTH - 2 * MARGIN - 32f) / 2
    content.figures.chunked(2).forEach { row ->
        row.forEachIndexed { index, figure ->
            val x = MARGIN + index * (tile + 32f)
            canvas.drawRoundRect(x, y, x + tile, y + 176f, 20f, 20f, fill(0xFF131B27))
            canvas.drawRect(x, y + 32f, x + 6f, y + 144f, fill(0xFF6D9BD2))
            line(figure.value, x + 36f, y + 92f, text(68f, 0xFFE8EDF5, bold = true), tile - 56f)
            line(figure.label, x + 36f, y + 142f, text(30f, 0xFFAAB6C7), tile - 56f)
        }
        y += 208f
    }

    y += 30f
    val name = text(36f, 0xFF8FB0D6)
    content.names.forEach {
        if (y < height - 60f) line(it, MARGIN, y, name, WIDTH - 2 * MARGIN)
        y += 52f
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
