package com.vex.multispace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Renders a QR code from the payload itself, so the code on screen is always the exact string the
 * screen shows underneath it. Nothing is fetched or cached.
 */
@Composable
fun QrCode(
  content: String,
  description: String,
  modifier: Modifier = Modifier,
  size: Dp = 240.dp,
) {
  val matrix =
    remember(content) {
      runCatching {
        QRCodeWriter().encode(
          content,
          BarcodeFormat.QR_CODE,
          QR_PIXELS,
          QR_PIXELS,
          mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8"),
        )
      }.getOrNull()
    } ?: return

  Canvas(
    modifier =
      modifier
        .size(size)
        .semantics { contentDescription = description },
  ) {
    drawRect(Color.White, size = this.size)
    val cell = this.size.minDimension / matrix.width
    for (y in 0 until matrix.height) {
      for (x in 0 until matrix.width) {
        if (matrix.get(x, y)) {
          drawRect(
            color = Color.Black,
            topLeft = Offset(x * cell, y * cell),
            size = Size(cell, cell),
          )
        }
      }
    }
  }
}

private const val QR_PIXELS = 512
