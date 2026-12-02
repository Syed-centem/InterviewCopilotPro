package com.interviewcopilot.feature.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

object ResumeDocumentParser {

    suspend fun extractText(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val name = queryDisplayName(context, uri).lowercase()
            val isPdf = mime.contains("pdf") || name.endsWith(".pdf")

            if (isPdf) {
                PDFBoxResourceLoader.init(context.applicationContext)
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    PDDocument.load(stream).use { doc ->
                        val stripper = PDFTextStripper()
                        stripper.getText(doc).trim()
                    }
                } ?: error("Unable to open PDF stream")
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream)).readText().trim()
                } ?: error("Unable to open text stream")
            }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx).orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }
}
