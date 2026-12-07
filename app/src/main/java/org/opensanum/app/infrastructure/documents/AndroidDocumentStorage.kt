package org.opensanum.app.infrastructure.documents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.opensanum.app.infrastructure.persistence.SqlDocumentRepository
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.DocumentPage
import org.opensanum.domain.documents.EvidenceSpan
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.inference.ImageAttachment

internal object MlKitDocumentOcr {
    const val EXTRACTOR_VERSION = "mlkit-latin-16.0.1"

    suspend fun extract(bitmap: Bitmap): String = suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { task ->
                recognizer.close()
                if (continuation.isActive) {
                    if (task.isSuccessful) continuation.resume(task.result.text)
                    else continuation.resumeWithException(task.exception ?: IllegalStateException("OCR failed"))
                }
            }
        } catch (failure: Exception) {
            recognizer.close()
            if (continuation.isActive) continuation.resumeWithException(failure)
        }
    }
}

internal class AndroidDocumentStorage(
    private val context: Context,
    private val documentRepo: SqlDocumentRepository,
) {
    internal data class ZipImportResult(
        val archiveName: String,
        val importedDocuments: List<HealthDocument>,
        val skippedCount: Int,
        val duplicateCount: Int = 0,
        val skippedNames: List<String> = emptyList(),
    )

    private val directory = File(context.noBackupFilesDir, "documents")
    private val thumbDirectory = File(context.noBackupFilesDir, "doc_thumbs")

    fun isZipUri(uri: Uri): Boolean {
        val name = resolveDisplayName(uri).orEmpty().lowercase()
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
        return name.endsWith(".zip") || "zip" in mime
    }

    suspend fun importDocument(uri: Uri): HealthDocument = withContext(Dispatchers.IO) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Document directory unavailable")
        val displayName = resolveDisplayName(uri)
        val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val staging = File.createTempFile("import-", ".partial", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Document unavailable")
            source.use { input ->
                staging.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= MAX_DOC_BYTES) { "Document exceeds 32 MB limit" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val (ext, mime) = detectFileType(
                file = staging,
                fileName = displayName.orEmpty(),
                resolverMime = resolverMime,
            ) ?: throw IOException("Unsupported document type")

            val id = DocumentId.random()
            val target = File(directory, "${id.value}.$ext")
            ensureActive()
            if (!staging.renameTo(target)) throw IOException("Cannot publish document")

            val pages = if (mime == MIME_PDF) {
                withPdf(target) { it.pageCount.also { count -> require(count in 1..1000) } }
            } else {
                1
            }

            val doc = HealthDocument(
                id = id,
                displayName = displayName ?: "${id.value.take(8)}.$ext",
                mime = mime,
                sizeBytes = size,
                sha256 = sha256,
                pageCount = pages,
                ocrStatus = DocumentOcrStatus.PENDING,
                tags = emptyList(),
                createdAt = System.currentTimeMillis(),
            )
            documentRepo.insertDocument(doc)
            doc
        } finally {
            staging.delete()
        }
    }

    suspend fun importZipArchive(
        uri: Uri,
        onProgress: suspend (stage: String, done: Int, total: Int) -> Unit = { _, _, _ -> },
        onUnpacked: suspend (List<HealthDocument>) -> Unit = {},
    ): ZipImportResult = withContext(Dispatchers.IO) {
        val archiveName = resolveDisplayName(uri) ?: "medical-pack.zip"
        val source = context.contentResolver.openInputStream(uri) ?: throw IOException("ZIP unavailable")
        source.use { importZipStream(archiveName, it, onProgress, onUnpacked) }
    }

    suspend fun importZipStream(
        archiveName: String,
        inputStream: InputStream,
        onProgress: suspend (stage: String, done: Int, total: Int) -> Unit = { _, _, _ -> },
        onUnpacked: suspend (List<HealthDocument>) -> Unit = {},
    ): ZipImportResult = withContext(Dispatchers.IO) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Document directory unavailable")
        val folderTag = "zip:${archiveName.take(40)}"
        val existingHashes = documentRepo.listDocuments()
            .filter { folderTag in it.tags }
            .map { it.sha256 }
            .toMutableSet()

        val imported = mutableListOf<HealthDocument>()
        val skippedNames = mutableListOf<String>()
        var skipped = 0
        var duplicates = 0
        var totalBytes = 0L
        var scannedCount = 0

        val tempZip = File.createTempFile("zip-upload-", ".zip", directory)
        try {
            var archiveBytes = 0L
            tempZip.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    ensureActive()
                    val count = inputStream.read(buf)
                    if (count < 0) break
                    archiveBytes += count
                    require(archiveBytes <= MAX_ZIP_TOTAL_BYTES) { "ZIP archive exceeds 256 MB limit" }
                    out.write(buf, 0, count)
                }
                out.fd.sync()
            }

            suspend fun processZipFile(zipFile: File, parentSubDir: String?, depth: Int) {
                openZipWithFallback(zipFile).use { zip ->
                    val entries = zip.entries()
                    val buffer = ByteArray(64 * 1024)
                    while (entries.hasMoreElements()) {
                        ensureActive()
                        if (imported.size >= MAX_ZIP_IMPORTED_DOCS) break
                        scannedCount++
                        if (scannedCount > MAX_ZIP_SCAN_ENTRIES) break

                        val entry = entries.nextElement()
                        val normalized = entry.name.replace('\\', '/').trimStart('/')
                        if (entry.isDirectory || normalized.startsWith("__MACOSX") || normalized.substringAfterLast('/').startsWith("._")) {
                            continue
                        }
                        if (normalized.split('/').any { it == ".." }) {
                            Log.w(TAG, "Skipping unsafe ZIP entry path")
                            skipped++
                            if (skippedNames.size < 12) skippedNames += normalized
                            continue
                        }

                        val fileName = normalized.substringAfterLast('/').take(120).ifBlank { "item" }
                        val entryDir = normalized.substringBeforeLast('/', "").takeIf { it.isNotBlank() }
                        val combinedSubDir = listOfNotNull(parentSubDir, entryDir)
                            .joinToString("/")
                            .takeIf { it.isNotBlank() }

                        if (fileName.endsWith(".zip", ignoreCase = true) && depth < 2) {
                            val nestedZip = File.createTempFile("nested-zip-", ".zip", directory)
                            try {
                                var nestedBytes = 0L
                                zip.getInputStream(entry).use { entryIn ->
                                    nestedZip.outputStream().use { out ->
                                        while (true) {
                                            ensureActive()
                                            val count = entryIn.read(buffer)
                                            if (count < 0) break
                                            nestedBytes += count
                                            require(nestedBytes <= MAX_ZIP_TOTAL_BYTES && totalBytes + nestedBytes <= MAX_ZIP_TOTAL_BYTES) {
                                                "Nested ZIP exceeds size limit"
                                            }
                                            out.write(buffer, 0, count)
                                        }
                                        out.fd.sync()
                                    }
                                }
                                processZipFile(nestedZip, combinedSubDir, depth + 1)
                            } catch (err: Throwable) {
                                Log.w(TAG, "Skipping nested ZIP entry (${err::class.simpleName})")
                                skipped++
                                if (skippedNames.size < 12) skippedNames += fileName
                            } finally {
                                nestedZip.delete()
                            }
                            continue
                        }

                        withContext(Dispatchers.Main) {
                            onProgress("unpack", imported.size + 1, 0)
                        }

                        val staging = File.createTempFile("zipitem-", ".partial", directory)
                        var target: File? = null
                        val entryOutcome = runCatching {
                            val digest = MessageDigest.getInstance("SHA-256")
                            var size = 0L
                            zip.getInputStream(entry).use { entryIn ->
                                staging.outputStream().use { out ->
                                    while (true) {
                                        ensureActive()
                                        val count = entryIn.read(buffer)
                                        if (count < 0) break
                                        size += count
                                        require(size <= MAX_DOC_BYTES && totalBytes + size <= MAX_ZIP_TOTAL_BYTES) {
                                            "ZIP entry exceeds size limit"
                                        }
                                        digest.update(buffer, 0, count)
                                        out.write(buffer, 0, count)
                                    }
                                    out.fd.sync()
                                }
                            }
                            if (size == 0L) {
                                return@runCatching EntryOutcome.Skipped
                            }

                            val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                            if (sha256 in existingHashes) {
                                return@runCatching EntryOutcome.Duplicate
                            }

                            val detected = detectFileType(staging, fileName) ?: return@runCatching EntryOutcome.Skipped
                            val (ext, mime) = detected
                            val id = DocumentId.random()
                            val dest = File(directory, "${id.value}.$ext")
                            target = dest
                            check(staging.renameTo(dest)) { "Cannot publish ZIP item" }

                            val pages = if (mime == MIME_PDF) {
                                withPdf(dest) { it.pageCount.also { c -> require(c in 1..1000) } }
                            } else {
                                1
                            }
                            val tags = buildList {
                                add(folderTag)
                                combinedSubDir?.let { add("path:${it.take(80)}") }
                            }
                            val doc = HealthDocument(
                                id = id,
                                displayName = fileName,
                                mime = mime,
                                sizeBytes = size,
                                sha256 = sha256,
                                pageCount = pages,
                                ocrStatus = DocumentOcrStatus.PENDING,
                                tags = tags,
                                createdAt = System.currentTimeMillis(),
                            )
                            documentRepo.insertDocument(doc)
                            existingHashes += sha256
                            totalBytes += size
                            EntryOutcome.Imported(doc)
                        }

                        staging.delete()
                        entryOutcome.onSuccess { outcome ->
                            when (outcome) {
                                is EntryOutcome.Imported -> imported += outcome.doc
                                EntryOutcome.Duplicate -> duplicates++
                                EntryOutcome.Skipped -> {
                                    skipped++
                                    if (skippedNames.size < 12) skippedNames += fileName
                                }
                            }
                        }.onFailure { err ->
                            target?.delete()
                            Log.w(TAG, "Skipping unsupported or invalid ZIP entry (${err::class.simpleName})")
                            skipped++
                            if (skippedNames.size < 12) skippedNames += fileName
                        }
                    }
                }
            }

            processZipFile(tempZip, parentSubDir = null, depth = 0)
        } finally {
            tempZip.delete()
        }

        if (imported.isNotEmpty()) {
            withContext(Dispatchers.Main) { onUnpacked(imported) }
        }

        imported.forEachIndexed { idx, doc ->
            withContext(Dispatchers.Main) { onProgress("ocr", idx + 1, imported.size) }
            runCatching {
                extractAndIndex(doc) { _, _ -> }
            }.onFailure { err ->
                Log.w(TAG, "OCR failed for doc=${doc.id.value.take(8)} (${err::class.simpleName})")
            }
        }

        ZipImportResult(
            archiveName = archiveName,
            importedDocuments = imported,
            skippedCount = skipped,
            duplicateCount = duplicates,
            skippedNames = skippedNames,
        )
    }

    private sealed interface EntryOutcome {
        data class Imported(val doc: HealthDocument) : EntryOutcome
        data object Duplicate : EntryOutcome
        data object Skipped : EntryOutcome
    }

    private fun openZipWithFallback(file: File): ZipFile {
        val candidates = buildList {
            add(Charsets.UTF_8)
            runCatching { Charset.forName("IBM437") }.getOrNull()?.let { add(it) }
            add(Charsets.ISO_8859_1)
        }
        var lastError: Throwable? = null
        for (charset in candidates) {
            var zip: ZipFile? = null
            try {
                zip = ZipFile(file, charset)
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    entries.nextElement()
                }
                return zip
            } catch (err: IllegalArgumentException) {
                runCatching { zip?.close() }
                lastError = err
            } catch (err: ZipException) {
                runCatching { zip?.close() }
                lastError = err
            }
        }
        throw lastError ?: IOException("Invalid ZIP archive")
    }

    suspend fun extractAndIndex(
        doc: HealthDocument,
        onProgress: suspend (completed: Int, total: Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        documentRepo.updateOcrStatus(doc.id, DocumentOcrStatus.INDEXING)
        try {
            if (isTextBasedMime(doc.mime)) {
                val rawFile = originalFile(doc)
                val (text, version) = when (doc.mime) {
                    MIME_DOCX -> extractDocxText(rawFile) to "docx-xml-1.0"
                    MIME_HTML -> stripHtml(rawFile.readText(Charsets.UTF_8)) to "html-text-1.0"
                    else -> rawFile.readText(Charsets.UTF_8) to "utf8-text-1.0"
                }
                val cleanText = text.take(48_000)
                val pages = listOf(DocumentPage(doc.id, 0, cleanText, version))
                val spans = chunkTextSpans(doc, 0, cleanText, version)
                documentRepo.replaceIndexedPages(doc, pages, spans)
                withContext(Dispatchers.Main) { onProgress(1, 1) }
                return@withContext
            }

            val total = pageCount(doc)
            val pages = ArrayList<DocumentPage>(total)
            val spans = ArrayList<EvidenceSpan>()
            for (pageIndex in 0 until total) {
                ensureActive()
                val bitmap = renderPage(doc, pageIndex)
                val text = MlKitDocumentOcr.extract(bitmap).take(24_000)
                bitmap.recycle()
                pages += DocumentPage(doc.id, pageIndex, text, MlKitDocumentOcr.EXTRACTOR_VERSION)
                spans += chunkTextSpans(doc, pageIndex, text, MlKitDocumentOcr.EXTRACTOR_VERSION)
                withContext(Dispatchers.Main) { onProgress(pageIndex + 1, total) }
            }
            ensureActive()
            documentRepo.replaceIndexedPages(doc, pages, spans)
        } catch (t: Throwable) {
            documentRepo.updateOcrStatus(doc.id, DocumentOcrStatus.FAILED)
            throw t
        }
    }

    private fun chunkTextSpans(
        doc: HealthDocument,
        pageIndex: Int,
        text: String,
        extractorVersion: String,
    ): List<EvidenceSpan> {
        if (text.isBlank()) return emptyList()
        val spans = mutableListOf<EvidenceSpan>()
        var offset = 0
        while (offset < text.length) {
            val end = (offset + 700).coerceAtMost(text.length)
            val chunk = text.substring(offset, end).trim()
            if (chunk.isNotEmpty()) {
                spans += EvidenceSpan(
                    id = "${doc.id.value.take(8)}-p$pageIndex-$offset",
                    documentId = doc.id,
                    documentName = doc.displayName,
                    pageNumber = pageIndex,
                    startOffset = offset,
                    endOffset = end,
                    excerpt = chunk,
                    sourceSha256 = doc.sha256,
                    extractorVersion = extractorVersion,
                )
            }
            offset = end
        }
        return spans
    }

    private fun extractDocxText(file: File): String {
        ZipFile(file, Charsets.UTF_8).use { zip ->
            val docEntry = zip.getEntry("word/document.xml") ?: return ""
            val xml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
            return xml
                .replace(Regex("</w:p>|<w:br[^>]*/?>"), "\n")
                .replace(Regex("<w:tab[^>]*/?>"), "\t")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<br\\s*/?>|</p>|</div>|</tr>|</li>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("[ \t]+"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    suspend fun deleteDocumentCompletely(doc: HealthDocument) = withContext(Dispatchers.IO) {
        documentRepo.deleteDocument(doc.id)
        originalFile(doc).delete()
        thumbnailFile(doc.id).delete()
    }

    suspend fun deleteDocumentsCompletely(docs: List<HealthDocument>) = withContext(Dispatchers.IO) {
        for (doc in docs) {
            documentRepo.deleteDocument(doc.id)
            originalFile(doc).delete()
            thumbnailFile(doc.id).delete()
        }
    }

    suspend fun prepareShareUris(docs: List<HealthDocument>): List<Uri> = withContext(Dispatchers.IO) {
        val shareDir = File(context.cacheDir, "shared_docs")
        if (shareDir.isDirectory) {
            shareDir.listFiles().orEmpty().forEach { it.delete() }
        } else if (!shareDir.mkdirs()) {
            throw IOException("Share cache unavailable")
        }

        val usedNames = mutableSetOf<String>()
        val authority = "${context.packageName}.fileprovider"
        buildList {
            for (doc in docs) {
                val src = originalFile(doc)
                if (!src.exists()) continue
                val ext = extensionForMime(doc.mime)
                val sanitizedBase = doc.displayName
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .trim()
                    .ifBlank { doc.id.value.take(8) }
                val withExt = if (sanitizedBase.endsWith(".$ext", ignoreCase = true)) {
                    sanitizedBase
                } else {
                    "$sanitizedBase.$ext"
                }
                var candidate = withExt
                var counter = 2
                while (!usedNames.add(candidate.lowercase())) {
                    val stem = withExt.substringBeforeLast('.')
                    candidate = "${stem}_$counter.$ext"
                    counter++
                }
                val dst = File(shareDir, candidate)
                src.inputStream().use { input ->
                    dst.outputStream().use { output -> input.copyTo(output) }
                }
                add(FileProvider.getUriForFile(context, authority, dst))
            }
        }
    }

    suspend fun deleteFolder(folderTag: String) = withContext(Dispatchers.IO) {
        val docs = documentRepo.listDocuments().filter { folderTag in it.tags }
        for (doc in docs) {
            documentRepo.deleteDocument(doc.id)
            originalFile(doc).delete()
            thumbnailFile(doc.id).delete()
        }
    }

    fun thumbnailFile(docId: DocumentId): File = File(thumbDirectory, "${UUID.fromString(docId.value)}.webp")

    suspend fun getOrGenerateThumbnailFile(doc: HealthDocument): File? = withContext(Dispatchers.IO) {
        if (isTextBasedMime(doc.mime)) return@withContext null
        val target = thumbnailFile(doc.id)
        if (target.exists() && target.length() > 0L) return@withContext target
        if (!originalFile(doc).exists()) return@withContext null
        if (!thumbDirectory.isDirectory && !thumbDirectory.mkdirs()) return@withContext null

        val rendered = runCatching { renderPage(doc, 0) }.getOrNull() ?: return@withContext null
        var scaled: Bitmap? = null
        try {
            val maxDim = maxOf(rendered.width, rendered.height)
            val bitmapToSave = if (maxDim > THUMB_MAX_DIM_PX) {
                val ratio = THUMB_MAX_DIM_PX.toFloat() / maxDim.toFloat()
                Bitmap.createScaledBitmap(
                    rendered,
                    (rendered.width * ratio).toInt().coerceAtLeast(1),
                    (rendered.height * ratio).toInt().coerceAtLeast(1),
                    true,
                ).also { scaled = it }
            } else {
                rendered
            }
            val temp = File.createTempFile("thumb-", ".partial", thumbDirectory)
            try {
                temp.outputStream().use { out ->
                    @Suppress("DEPRECATION")
                    bitmapToSave.compress(Bitmap.CompressFormat.WEBP, 82, out)
                    out.fd.sync()
                }
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return@withContext null
                }
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }
            target
        } finally {
            scaled?.takeIf { it !== rendered }?.recycle()
            rendered.recycle()
        }
    }

    suspend fun pageCount(doc: HealthDocument): Int = withContext(Dispatchers.IO) {
        if (doc.mime != MIME_PDF) 1 else withPdf(originalFile(doc)) { pdf ->
            pdf.pageCount.also { require(it in 1..1000) }
        }
    }

    suspend fun renderPage(doc: HealthDocument, pageNumber: Int = 0): Bitmap = withContext(Dispatchers.IO) {
        val file = originalFile(doc)
        if (isTextBasedMime(doc.mime)) {
            return@withContext Bitmap.createBitmap(400, 120, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
        }
        if (doc.mime == MIME_PDF) {
            withPdf(file) { pdf ->
                require(pdf.pageCount in 1..1000 && pageNumber in 0 until pdf.pageCount)
                pdf.openPage(pageNumber).use { page ->
                    require(page.width > 0 && page.height > 0)
                    val scale = 1280.0 / maxOf(page.width, page.height)
                    Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    ).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("Invalid image")
        }
    }

    suspend fun loadImageAttachment(docId: DocumentId): ImageAttachment? = withContext(Dispatchers.IO) {
        val doc = documentRepo.getDocument(docId) ?: return@withContext null
        if (!isImageMime(doc.mime)) return@withContext null
        var bmp = renderPage(doc, 0)
        try {
            val maxDim = maxOf(bmp.width, bmp.height)
            if (maxDim > 896) {
                val scale = 896f / maxDim
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== bmp) {
                    bmp.recycle()
                    bmp = scaled
                }
            }
            val stream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
            ImageAttachment(doc.id.value, stream.toByteArray())
        } finally {
            bmp.recycle()
        }
    }

    fun openOriginal(doc: HealthDocument): InputStream = originalFile(doc).inputStream()

    fun originalFile(doc: HealthDocument): File {
        val ext = extensionForMime(doc.mime)
        return File(directory, "${UUID.fromString(doc.id.value)}.$ext")
    }

    suspend fun restoreOriginal(staged: File, doc: HealthDocument, expectedSha256: String, replaceExisting: Boolean) =
        withContext(Dispatchers.IO) {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Document directory unavailable")
            val target = originalFile(doc)
            if (target.exists() && !replaceExisting && sha256Of(target) == expectedSha256) return@withContext
            if (target.exists() && replaceExisting) target.delete()
            check(staged.renameTo(target)) { "Cannot restore document original" }
        }

    suspend fun clearAllFiles() = withContext(Dispatchers.IO) {
        directory.listFiles().orEmpty().forEach { it.delete() }
        thumbDirectory.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.take(120) else null
        }
    }.getOrNull()

    private fun <T> withPdf(file: File, operation: (PdfRenderer) -> T): T {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
        return renderer.use(operation)
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun InputStream.readNBytesCompat(count: Int): ByteArray {
        val bytes = ByteArray(count)
        var used = 0
        while (used < count) {
            val read = read(bytes, used, count - used)
            if (read < 0) break
            used += read
        }
        return bytes.copyOf(used)
    }

    companion object {
        private const val TAG = "OpenSanumZip"
        private const val THUMB_MAX_DIM_PX = 256
        private const val MAX_DOC_BYTES = 32L * 1024 * 1024
        private const val MAX_ZIP_IMPORTED_DOCS = 100
        private const val MAX_ZIP_SCAN_ENTRIES = 2000
        private const val MAX_ZIP_TOTAL_BYTES = 256L * 1024 * 1024

        const val MIME_PDF = "application/pdf"
        const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val MIME_CSV = "text/csv"
        const val MIME_JSON = "application/json"
        const val MIME_XML = "application/xml"
        const val MIME_HTML = "text/html"
        const val MIME_TEXT = "text/plain"

        fun isImageMime(mime: String): Boolean = mime.startsWith("image/")

        fun isTextBasedMime(mime: String): Boolean =
            mime.startsWith("text/") || mime == MIME_JSON || mime == MIME_XML || mime == MIME_DOCX

        fun extensionForMime(mime: String): String = when (mime) {
            MIME_PDF -> "pdf"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/bmp" -> "bmp"
            "image/gif" -> "gif"
            MIME_TEXT -> "txt"
            MIME_CSV -> "csv"
            MIME_JSON -> "json"
            MIME_XML -> "xml"
            MIME_HTML -> "html"
            MIME_DOCX -> "docx"
            else -> throw IOException("Unsupported mime $mime")
        }

        private fun detectFileType(
            file: File,
            fileName: String,
            resolverMime: String? = null,
        ): Pair<String, String>? {
            val header = file.inputStream().use { input ->
                val buf = ByteArray(1024)
                var readTotal = 0
                while (readTotal < buf.size) {
                    val r = input.read(buf, readTotal, buf.size - readTotal)
                    if (r < 0) break
                    readTotal += r
                }
                buf.copyOf(readTotal)
            }
            val lowerExt = fileName.substringAfterLast('.', "").lowercase()

            // %PDF- anywhere in first 1024 bytes per PDF specification
            val pdfSig = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-
            if (indexOfBytes(header, pdfSig) >= 0) {
                return "pdf" to MIME_PDF
            }
            if (header.size >= 3 &&
                header[0] == 0xFF.toByte() &&
                header[1] == 0xD8.toByte() &&
                header[2] == 0xFF.toByte()
            ) {
                return "jpg" to "image/jpeg"
            }
            if (header.size >= 8 &&
                header[0] == 0x89.toByte() &&
                header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() &&
                header[3] == 0x47.toByte() &&
                header[4] == 0x0D.toByte() &&
                header[5] == 0x0A.toByte() &&
                header[6] == 0x1A.toByte() &&
                header[7] == 0x0A.toByte()
            ) {
                return "png" to "image/png"
            }
            if (header.size >= 12 &&
                String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(header, 8, 4, Charsets.US_ASCII) == "WEBP"
            ) {
                return "webp" to "image/webp"
            }
            if (header.size >= 12 &&
                String(header, 4, 4, Charsets.US_ASCII) == "ftyp" &&
                String(header, 8, 4, Charsets.US_ASCII) in setOf("heic", "heix", "mif1", "msf1")
            ) {
                return "heic" to "image/heic"
            }
            if (header.size >= 6) {
                val g = String(header, 0, 6, Charsets.US_ASCII)
                if (g == "GIF87a" || g == "GIF89a") {
                    return "gif" to "image/gif"
                }
            }
            if (header.size >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) {
                return "bmp" to "image/bmp"
            }
            if (lowerExt == "docx" && header.size >= 4 &&
                header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
            ) {
                return "docx" to MIME_DOCX
            }

            return when {
                lowerExt == "csv" -> "csv" to MIME_CSV
                lowerExt == "json" -> "json" to MIME_JSON
                lowerExt == "xml" -> "xml" to MIME_XML
                lowerExt in setOf("html", "htm") -> "html" to MIME_HTML
                lowerExt in setOf("txt", "md", "hl7", "tsv", "log") || resolverMime == MIME_TEXT ->
                    "txt" to MIME_TEXT
                else -> null
            }
        }

        private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
            if (needle.isEmpty() || haystack.size < needle.size) return -1
            outer@ for (i in 0..(haystack.size - needle.size)) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return i
            }
            return -1
        }
    }
}
