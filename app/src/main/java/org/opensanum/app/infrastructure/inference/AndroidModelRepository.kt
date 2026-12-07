package org.opensanum.app.infrastructure.inference

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opensanum.app.infrastructure.diagnostics.DiagnosticsCollector
import org.opensanum.domain.inference.ModelInstallState
import org.opensanum.domain.inference.ModelRepository

internal class AndroidModelRepository(
    private val context: Context,
    private val diagnostics: DiagnosticsCollector,
) : ModelRepository {
    private val weights = File(context.noBackupFilesDir, MODEL_FILENAME)
    private val mutex = Mutex()

    private val _installState = MutableStateFlow(
        if (weights.length() == MODEL_BYTES) ModelInstallState.Installed else ModelInstallState.Absent,
    )
    override val installState: StateFlow<ModelInstallState> = _installState.asStateFlow()

    override fun isInstalled(): Boolean = weights.length() == MODEL_BYTES

    override fun hasBundledModel(): Boolean =
        runCatching { context.assets.open("medgemma-part-4.bin").close() }.isSuccess

    override fun modelFilePath(): String = weights.absolutePath

    override suspend fun installBundled() {
        check(hasBundledModel()) { "Bundled model assets not present" }
        install((0..4).map { part -> { context.assets.open("medgemma-part-$part.bin") } })
    }

    suspend fun installFromUri(uri: Uri) {
        install(listOf {
            context.contentResolver.openInputStream(uri) ?: throw IOException("Model URI unavailable")
        })
    }

    override suspend fun verifyIntegrity(): Boolean = withContext(Dispatchers.IO) {
        if (weights.length() != MODEL_BYTES) {
            _installState.value = ModelInstallState.Absent
            return@withContext false
        }
        _installState.value = ModelInstallState.Verifying
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1024 * 1024)
        weights.inputStream().use { input ->
            while (true) {
                ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val valid = MessageDigest.isEqual(digest.digest(), expectedDigest)
        _installState.value = if (valid) ModelInstallState.Installed else ModelInstallState.Failed("CHECKSUM_MISMATCH")
        diagnostics.recordEvent("model", if (valid) "VERIFY_OK" else "VERIFY_FAIL")
        valid
    }

    override suspend fun deleteInstalledWeights() = withContext(Dispatchers.IO) {
        mutex.withLock {
            weights.delete()
            _installState.value = ModelInstallState.Absent
            diagnostics.recordEvent("model", "DELETED")
        }
    }

    private suspend fun install(sources: List<() -> InputStream>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (isInstalled()) {
                _installState.value = ModelInstallState.Installed
                return@withContext
            }
            val temp = File.createTempFile("medgemma-", ".partial", context.noBackupFilesDir)
            try {
                _installState.value = ModelInstallState.Installing(0L, MODEL_BYTES)
                diagnostics.recordEvent("model", "INSTALL_STARTED")
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                var lastEmit = 0L
                temp.outputStream().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    for (open in sources) {
                        open().use { input ->
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                size += count
                                require(size <= MODEL_BYTES) { "Model exceeds expected size" }
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                                if (size - lastEmit >= 32L * 1024 * 1024 || size == MODEL_BYTES) {
                                    lastEmit = size
                                    _installState.value = ModelInstallState.Installing(size, MODEL_BYTES)
                                }
                            }
                        }
                    }
                    _installState.value = ModelInstallState.Verifying
                    require(size == MODEL_BYTES && MessageDigest.isEqual(digest.digest(), expectedDigest)) {
                        "Model size or SHA-256 mismatch"
                    }
                    output.fd.sync()
                }
                ensureActive()
                if (!temp.renameTo(weights)) throw IOException("Cannot publish model")
                _installState.value = ModelInstallState.Installed
                diagnostics.recordEvent("model", "INSTALL_VERIFIED")
            } catch (t: Throwable) {
                _installState.value = ModelInstallState.Failed(t::class.simpleName ?: "INSTALL_FAILED")
                diagnostics.recordEvent("model", "INSTALL_FAILED", t::class.simpleName ?: "")
                throw t
            } finally {
                temp.delete()
            }
        }
    }

    companion object {
        const val MODEL_FILENAME = "medgemma-2-e4b-it.litertlm"
        const val MODEL_BYTES = 4692606976L
        const val MODEL_SHA256 = "559f7104cf562b26d201019879ab3f122b5566817915bdb3b86099c3e6f4d793"
        private val expectedDigest = MODEL_SHA256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
