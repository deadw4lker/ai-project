package com.voiceguard.app.report

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Exports a formatted complaint report to a temporary PDF inside `cacheDir/reports/`
 * and returns a shareable [FileProvider] URI.
 */
object ReportPdfExporter {

  suspend fun createReportPdfUri(
    context: Context,
    complaintText: String
  ): Result<Uri> = withContext(Dispatchers.IO) {
    runCatching {
      val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
      val pdfFile = File(reportsDir, "VoiceGuard_Report_${System.currentTimeMillis()}.pdf")

      val document = PdfDocument()
      val pageWidth = 595 // A4 width in PostScript points
      val pageHeight = 842 // A4 height
      val margin = 40f
      val maxLineWidth = pageWidth - margin * 2

      val titlePaint = Paint().apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 13f
        isAntiAlias = true
      }
      val bodyPaint = Paint().apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        textSize = 10.5f
        isAntiAlias = true
      }

      val wrappedLines = wrapLines(complaintText, bodyPaint, maxLineWidth)
      var pageNumber = 1
      var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
      var y = margin + 16f

      wrappedLines.forEachIndexed { idx, line ->
        if (y > pageHeight - margin) {
          document.finishPage(page)
          pageNumber += 1
          page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
          y = margin + 16f
        }
        val paint = if (idx == 0) titlePaint else bodyPaint
        page.canvas.drawText(line, margin, y, paint)
        y += 16f
      }
      document.finishPage(page)

      FileOutputStream(pdfFile).use { out ->
        document.writeTo(out)
      }
      document.close()

      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        pdfFile
      )
    }
  }

  private fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
    val out = mutableListOf<String>()
    for (rawLine in text.lines()) {
      if (rawLine.isEmpty()) {
        out.add("")
        continue
      }
      var remaining = rawLine
      while (remaining.isNotEmpty()) {
        val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
        if (count >= remaining.length) {
          out.add(remaining)
          break
        }
        val splitAt = remaining.lastIndexOf(' ', count).let { if (it > 0) it else count }
        out.add(remaining.substring(0, splitAt).trimEnd())
        remaining = remaining.substring(splitAt).trimStart()
      }
    }
    return out
  }
}
