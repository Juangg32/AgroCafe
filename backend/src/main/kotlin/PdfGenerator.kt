import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

object PdfGenerator {

    fun generateDocument(
        title: String,
        subtitle: String,
        metadataLine: String,
        sections: List<Pair<String, List<String>>>,
        footerText: String = "AgroCafe Comunitaria S.A. de C.V. - Documento oficial generado electronicamente"
    ): ByteArray {
        val pageWidth = 595
        val pageHeight = 842
        val marginLeft = 48
        val contentPages = mutableListOf<String>()

        var currentStream = StringBuilder()
        var y = 0

        fun startNewPage(isFirstPage: Boolean) {
            currentStream = StringBuilder()
            // Header banner (#1B4D3E -> RGB 0.106 0.302 0.243)
            currentStream.append("0.106 0.302 0.243 rg\n")
            currentStream.append("0 ${pageHeight - 86} $pageWidth 86 re f\n")
            // Accent bar (#C67C4E -> RGB 0.776 0.486 0.306)
            currentStream.append("0.776 0.486 0.306 rg\n")
            currentStream.append("0 ${pageHeight - 91} $pageWidth 5 re f\n")

            // Header title & subtitle in white
            currentStream.append("1 1 1 rg\n")
            currentStream.append("BT /F2 17 Tf $marginLeft ${pageHeight - 36} Td (${escapePdfText(title)}) Tj ET\n")
            currentStream.append("BT /F1 10 Tf $marginLeft ${pageHeight - 56} Td (${escapePdfText(subtitle)}) Tj ET\n")
            currentStream.append("0.88 0.94 0.90 rg\n")
            currentStream.append("BT /F1 9 Tf $marginLeft ${pageHeight - 72} Td (${escapePdfText(metadataLine)}) Tj ET\n")

            y = if (isFirstPage) pageHeight - 122 else pageHeight - 118
        }

        fun finishCurrentPage(pageNum: Int) {
            // Footer line & text
            currentStream.append("0.85 0.85 0.85 RG 0.8 w $marginLeft 48 m ${pageWidth - marginLeft} 48 l S\n")
            currentStream.append("0.45 0.48 0.52 rg\n")
            currentStream.append("BT /F1 8 Tf $marginLeft 34 Td (${escapePdfText(footerText)}) Tj ET\n")
            currentStream.append("BT /F1 8 Tf ${pageWidth - 95} 34 Td (Pagina $pageNum) Tj ET\n")
            contentPages.add(currentStream.toString())
        }

        startNewPage(isFirstPage = true)

        for ((sectionTitle, rawLines) in sections) {
            val wrappedLines = rawLines.flatMap { wrapLine(it, 84) }
            val neededHeight = 28 + (wrappedLines.size * 15) + 12

            if (y - neededHeight < 70 && y < pageHeight - 150) {
                finishCurrentPage(contentPages.size + 1)
                startNewPage(isFirstPage = false)
            }

            // Section header
            currentStream.append("0.106 0.302 0.243 rg\n")
            currentStream.append("BT /F2 12 Tf $marginLeft $y Td (${escapePdfText(sectionTitle)}) Tj ET\n")
            y -= 6
            currentStream.append("0.776 0.486 0.306 RG 1.0 w $marginLeft $y m ${pageWidth - marginLeft} $y l S\n")
            y -= 18

            // Section lines
            currentStream.append("0.17 0.24 0.31 rg\n")
            for (line in wrappedLines) {
                if (y < 72) {
                    finishCurrentPage(contentPages.size + 1)
                    startNewPage(isFirstPage = false)
                    currentStream.append("0.17 0.24 0.31 rg\n")
                }
                currentStream.append("BT /F1 10 Tf $marginLeft $y Td (${escapePdfText(line)}) Tj ET\n")
                y -= 15
            }
            y -= 12
        }

        finishCurrentPage(contentPages.size + 1)

        return buildPdfBinary(contentPages, pageWidth, pageHeight)
    }

    private fun buildPdfBinary(contentPages: List<String>, pageWidth: Int, pageHeight: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) {
            out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        }

        // PDF header with binary comment
        writeAscii("%PDF-1.4\n")
        out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        val offsets = mutableListOf<Int>()
        // Object IDs:
        // 1: Catalog
        // 2: Pages
        // 3: Font F1 (Helvetica / WinAnsiEncoding)
        // 4: Font F2 (Helvetica-Bold / WinAnsiEncoding)
        // For each page i in 0 until N:
        //   pageObjId = 5 + i * 2
        //   contentObjId = 6 + i * 2

        val pageCount = contentPages.size
        val pageIds = (0 until pageCount).map { 5 + it * 2 }

        // 1: Catalog
        offsets.add(out.size())
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        // 2: Pages
        offsets.add(out.size())
        val kids = pageIds.joinToString(" ") { "$it 0 R" }
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [ $kids ] /Count $pageCount >>\nendobj\n")

        // 3: Helvetica
        offsets.add(out.size())
        writeAscii("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")

        // 4: Helvetica-Bold
        offsets.add(out.size())
        writeAscii("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>\nendobj\n")

        for (i in 0 until pageCount) {
            val pageObjId = 5 + i * 2
            val contentObjId = 6 + i * 2
            val streamBytes = contentPages[i].toByteArray(StandardCharsets.ISO_8859_1)

            // Page object
            offsets.add(out.size())
            writeAscii(
                "$pageObjId 0 obj\n" +
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageWidth $pageHeight] " +
                    "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> " +
                    "/Contents $contentObjId 0 R >>\nendobj\n"
            )

            // Content stream object
            offsets.add(out.size())
            writeAscii("$contentObjId 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n")
            out.write(streamBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        val xrefOffset = out.size()
        val totalObjects = offsets.size + 1
        writeAscii("xref\n0 $totalObjects\n")
        writeAscii("0000000000 65535 f \n")
        for (offset in offsets) {
            writeAscii(String.format("%010d 00000 n \n", offset))
        }
        writeAscii("trailer\n<< /Size $totalObjects /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")

        return out.toByteArray()
    }

    private fun wrapLine(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val result = mutableListOf<String>()
        var remaining = text
        while (remaining.length > maxChars) {
            var splitIdx = remaining.lastIndexOf(' ', maxChars)
            if (splitIdx <= 0) splitIdx = maxChars
            result.add(remaining.substring(0, splitIdx).trimEnd())
            remaining = remaining.substring(splitIdx).trimStart()
        }
        if (remaining.isNotEmpty()) result.add(remaining)
        return result
    }

    private fun escapePdfText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                '\\' -> "\\\\"
                '(' -> "\\("
                ')' -> "\\)"
                '\u2022' -> "-" // bullet
                '\u2014', '\u2013' -> "-"
                else -> {
                    val code = ch.code
                    if (code in 32..126 || code in 160..255) {
                        ch.toString()
                    } else {
                        ""
                    }
                }
            }
            sb.append(mapped)
        }
        return sb.toString()
    }
}
