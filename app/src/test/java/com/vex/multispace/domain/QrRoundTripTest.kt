package com.vex.multispace.domain

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.vex.multispace.domain.model.ProvisioningText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The setup screen draws the QR code from this exact payload. This encodes it the same way the
 * screen does and reads it back, so the code a user scans is proven to carry the right string.
 */
class QrRoundTripTest {
  private val payload =
    ProvisioningText.deviceOwnerQrJson(
      adminComponent = "com.vex.multispace/com.vex.multispace.admin.MultiSpaceAdminReceiver",
      apkUrl = "https://example.com/multispace-1.0.0-debug.apk",
      checksum = "dGhpcy1pcy1hLWNoZWNrc3Vt",
    )

  @Test
  fun `the qr payload survives a real encode and decode`() {
    val matrix =
      QRCodeWriter().encode(
        payload,
        BarcodeFormat.QR_CODE,
        512,
        512,
        mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8"),
      )
    val source = MatrixLuminanceSource(matrix)
    val result = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)))
    assertEquals(payload, result.text)
  }

  /** Straight conversion of a module matrix into the black and white pixels a scanner sees. */
  private class MatrixLuminanceSource(
    private val matrix: com.google.zxing.common.BitMatrix,
  ) : LuminanceSource(matrix.width, matrix.height) {
    override fun getRow(
      y: Int,
      row: ByteArray?,
    ): ByteArray {
      val width = matrix.width
      val out = if (row == null || row.size < width) ByteArray(width) else row
      for (x in 0 until width) {
        out[x] = if (matrix.get(x, y)) 0 else 0xFF.toByte()
      }
      return out
    }

    override fun getMatrix(): ByteArray {
      val width = matrix.width
      val height = matrix.height
      val out = ByteArray(width * height)
      var i = 0
      for (y in 0 until height) {
        for (x in 0 until width) {
          out[i++] = if (matrix.get(x, y)) 0 else 0xFF.toByte()
        }
      }
      return out
    }
  }
}
