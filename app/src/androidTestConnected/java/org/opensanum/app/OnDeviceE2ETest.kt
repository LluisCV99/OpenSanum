package org.opensanum.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.opensanum.application.retrieval.ContextAssembler
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.inference.BackendPreference
import org.opensanum.domain.inference.EngineState
import org.opensanum.domain.inference.ImageAttachment
import org.opensanum.domain.inference.InferenceEvent
import org.opensanum.domain.inference.InferenceRequest
import org.opensanum.domain.interoperability.AccessScope

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class OnDeviceE2ETest {

    private val app: OpenSanumApplication
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OpenSanumApplication

    private val container: OpenSanumContainer
        get() = app.container

    @Test
    fun t1_modelWeightsInstalledAndSha256Verified() = runBlocking {
        assertTrue("Expected medgemma-2-e4b-it.litertlm to be installed", container.modelRepository.isInstalled())
        assertTrue("Expected SHA-256 verification to pass", container.modelRepository.verifyIntegrity())
    }

    @Test
    fun t2_realMedGemmaInferenceStreamingAndCancellation() = runBlocking {
        val state = container.inferenceEngine.initialize(BackendPreference.AUTO_GPU_FALLBACK_CPU)
        assertTrue("Expected Ready engine state, got $state", state is EngineState.Ready)
        val ready = state as EngineState.Ready
        Log.i(TAG, "E2E_BENCHMARK backend=${ready.backend.name} maxTokens=${ready.maxNumTokens}")

        val session = container.inferenceEngine.openSession()
        val events = try {
            session.generate(
                InferenceRequest(
                    systemInstruction = "Answer concisely in one sentence.",
                    history = emptyList(),
                    userPrompt = "What is ferritin?",
                    targetLocale = AppLocale.EN,
                    maxOutputTokens = 128,
                ),
            ).toList()
        } finally {
            session.close()
        }

        val deltas = events.filterIsInstance<InferenceEvent.TextDelta>()
        val completed = events.filterIsInstance<InferenceEvent.Completed>().firstOrNull()
        val fullText = deltas.joinToString("") { it.text }
        assertTrue("Expected non-empty streamed MedGemma response", fullText.isNotBlank())
        assertTrue("Expected Completed event, got $events", completed != null)

        val metrics = completed!!.metrics
        Log.i(
            TAG,
            "E2E_METRICS backend=${metrics.backend.name} initMs=${metrics.initTimeMs} ttftMs=${metrics.ttftMs} " +
                "prefillTok=${metrics.prefillTokens} decodeTok=${metrics.decodeTokens} decodeTps=${"%.2f".format(metrics.decodeTokensPerSec)}",
        )

        // Test native cancellation mid-stream
        val cancelSession = container.inferenceEngine.openSession()
        val job = launch {
            cancelSession.generate(
                InferenceRequest(
                    systemInstruction = "Write a detailed explanation.",
                    history = emptyList(),
                    userPrompt = "Explain blood pressure regulation in detail.",
                    targetLocale = AppLocale.EN,
                    maxOutputTokens = 256,
                ),
            ).collect { }
        }
        delay(800)
        cancelSession.cancel()
        job.cancel()
        cancelSession.close()
    }

    @Test
    fun t2b_twoImageMultimodalInference(): Unit = runBlocking {
        val state = container.inferenceEngine.initialize(
            preference = BackendPreference.AUTO_GPU_FALLBACK_CPU,
            requiresVision = true,
        )
        assertTrue("Expected Ready vision engine state, got $state", state is EngineState.Ready)
        val ready = state as EngineState.Ready
        Log.i(TAG, "E2E_VISION_BENCHMARK backend=${ready.backend.name} maxTokens=${ready.maxNumTokens}")

        fun buildSyntheticUltrasoundJpeg(label: String, longitudinal: Boolean): ByteArray {
            val bmp = Bitmap.createBitmap(768, 640, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(8, 10, 12))

            // Linear probe acoustic field (echogenic skin, deltoid striations, bursa, rotator cuff, humeral cortex)
            val bandPaint = Paint().apply { isAntiAlias = true }
            bandPaint.color = Color.rgb(62, 66, 70)
            canvas.drawRect(80f, 70f, 688f, 220f, bandPaint)
            bandPaint.color = Color.rgb(95, 98, 102)
            for (y in 84..210 step 14) {
                canvas.drawLine(88f, y.toFloat(), 680f, (y + if (longitudinal) 4 else 0).toFloat(), bandPaint)
            }
            bandPaint.color = Color.rgb(24, 26, 28)
            canvas.drawRect(90f, 224f, 678f, 246f, bandPaint)
            bandPaint.color = Color.rgb(142, 146, 150)
            canvas.drawRect(95f, 250f, 670f, 345f, bandPaint)
            bandPaint.color = Color.rgb(235, 238, 240)
            bandPaint.style = Paint.Style.STROKE
            bandPaint.strokeWidth = 10f
            canvas.drawArc(120f, 340f, 648f, 620f, 195f, 150f, false, bandPaint)
            bandPaint.style = Paint.Style.FILL
            bandPaint.color = Color.rgb(12, 14, 16)
            canvas.drawArc(128f, 348f, 640f, 620f, 195f, 150f, false, bandPaint)

            val rng = java.util.Random(if (longitudinal) 42L else 84L)
            val dot = Paint()
            for (i in 0 until 4500) {
                val x = 80f + rng.nextInt(608)
                val y = 70f + rng.nextInt(320)
                val v = 40 + rng.nextInt(140)
                dot.color = Color.rgb(v, v, v)
                canvas.drawRect(x, y, x + 2f, y + 2f, dot)
            }

            val hudPaint = Paint().apply {
                color = Color.rgb(210, 220, 230)
                textSize = 22f
                isAntiAlias = true
            }
            canvas.drawText("MSK SHOULDER · 12MHz · D 4.0cm", 24f, 38f, hudPaint)
            canvas.drawText(label, 24f, 610f, hudPaint)
            for (cm in 1..4) {
                val y = 70f + cm * 120f
                canvas.drawLine(706f, y, 722f, y, hudPaint)
                canvas.drawText("${cm}cm", 726f, y + 7f, hudPaint)
            }

            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            bmp.recycle()
            return out.toByteArray()
        }

        val images = listOf(
            ImageAttachment("us-long", buildSyntheticUltrasoundJpeg("SHOULDER US LONG", longitudinal = true)),
            ImageAttachment("us-trans", buildSyntheticUltrasoundJpeg("SHOULDER US TRANS", longitudinal = false)),
        )

        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.CA,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            maxContextChars = 3_200,
            hasImages = true,
        )

        val session = container.inferenceEngine.openSession()
        val events = try {
            session.generate(
                InferenceRequest(
                    systemInstruction = assembled.systemInstruction,
                    history = emptyList(),
                    userPrompt = "Analitza aquestes dues imatges d'ecografia de l'espatlla.",
                    images = images,
                    targetLocale = AppLocale.CA,
                    maxOutputTokens = 256,
                ),
            ).toList()
        } finally {
            session.close()
        }

        val fullText = events.filterIsInstance<InferenceEvent.TextDelta>().joinToString("") { it.text }
        val completed = events.filterIsInstance<InferenceEvent.Completed>().firstOrNull()
        Log.i(TAG, "E2E_VISION_TEXT=${fullText.replace('\n', ' ').take(500)}")
        assertTrue("Expected non-empty 2-image MedGemma response, got events=$events", fullText.isNotBlank())
        val lower = fullText.lowercase()
        val refusalPhrases = listOf(
            "no puc interpretar",
            "no puc veure",
            "cannot interpret",
            "com a gemma",
            "as an ai",
            "cannot provide medical",
            "cannot provide a medical",
            "no puedo interpretar",
        )
        assertTrue(
            "Unexpected refusal boilerplate in MedGemma response: $fullText",
            refusalPhrases.none { it in lower },
        )
        assertTrue("Expected Completed event for 2-image inference, got $events", completed != null)
        Log.i(TAG, "E2E_VISION_METRICS backend=${completed!!.metrics.backend.name} ttftMs=${completed.metrics.ttftMs}")
    }

    @Test
    fun t3_agenticZipImportOcrAndHealthAutocomplete() = runBlocking {
        val zipBytes = buildSyntheticMedicalZip()
        val zipResult = container.documentStorage.importZipStream(
            archiveName = "synthetic-e2e.zip",
            inputStream = ByteArrayInputStream(zipBytes),
        )
        assertEquals(2, zipResult.importedDocuments.size)

        val ingestion = container.agentIngestionUseCase.analyzeDocuments(
            sourceLabel = zipResult.archiveName,
            documents = zipResult.importedDocuments,
            targetLocale = AppLocale.EN,
            backendPreference = BackendPreference.AUTO_GPU_FALLBACK_CPU,
        )
        Log.i(TAG, "E2E_ZIP_AGENT proposals=${ingestion.createdProposals.size}")
        assertTrue("Expected at least 1 structured proposal from ZIP agent", ingestion.createdProposals.isNotEmpty())

        container.proposalConfirmationService.confirmAll(ingestion.createdProposals)

        val observations = container.healthRepo.listObservations()
        assertTrue("Expected autocompleted health observation", observations.isNotEmpty())
    }

    @Test
    fun t4_localMcpLoopbackOnDevice() {
        val endpoint = container.mcpEndpoint ?: error("Expected connected flavor MCP endpoint")
        val access = endpoint.start("E2EClient", setOf(AccessScope.STATUS_READ))
        try {
            val unauthConn = (URL(access.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            unauthConn.outputStream.use { it.write("""{"jsonrpc":"2.0","id":1,"method":"ping"}""".toByteArray()) }
            assertEquals(401, unauthConn.responseCode)
            unauthConn.disconnect()

            val authConn = (URL(access.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${access.token}")
            }
            authConn.outputStream.use { it.write("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""".toByteArray()) }
            assertEquals(200, authConn.responseCode)
            val body = authConn.inputStream.bufferedReader().readText()
            assertTrue(JSONObject(body).getJSONObject("result").getJSONArray("tools").length() == 1)
            authConn.disconnect()
        } finally {
            endpoint.stop()
        }
    }

    @Test
    fun t5_cleanUpSyntheticData() = runBlocking {
        container.purgeAllUserData()
    }

    private fun buildSyntheticMedicalZip(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("lab-summary.txt"))
            zip.write(
                (
                    "Glucose: 94 mg/dL (70-99)\n" +
                        "Ferritin: 52 ng/mL (30-400)\n" +
                        "Medication: Vitamin D3 1000 IU daily\n" +
                        "Allergy: Penicillin\n"
                    ).toByteArray(Charsets.UTF_8),
            )
            zip.closeEntry()

            val bmp = Bitmap.createBitmap(640, 240, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply {
                color = Color.BLACK
                textSize = 36f
                isAntiAlias = true
            }
            canvas.drawText("Hemoglobin: 14.2 g/dL", 30f, 100f, paint)
            canvas.drawText("Platelets: 245 10^9/L", 30f, 160f, paint)
            val pngStream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, pngStream)
            bmp.recycle()

            zip.putNextEntry(ZipEntry("lab-photo.png"))
            zip.write(pngStream.toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private companion object {
        const val TAG = "OpenSanumE2E"
    }
}
