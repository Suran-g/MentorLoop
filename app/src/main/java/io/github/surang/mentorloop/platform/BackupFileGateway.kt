package io.github.surang.mentorloop.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

enum class BackupFileError {
    WriteFailed,
    ReadFailed,
    FileTooLarge,
}

sealed interface BackupFileEvent {
    data class ExportSucceeded(val fileName: String) : BackupFileEvent

    data object ExportCancelled : BackupFileEvent

    data class ExportFailed(val error: BackupFileError) : BackupFileEvent

    data class ImportSucceeded(val content: String, val fileName: String?) : BackupFileEvent

    data object ImportCancelled : BackupFileEvent

    data class ImportFailed(val error: BackupFileError) : BackupFileEvent
}

/**
 * Platform boundary for Android Storage Access Framework export/import document operations.
 * Production registers CreateDocument (application/json) and OpenDocument launchers in the
 * activity; seam tests supply a fake that emits deterministic events.
 */
interface BackupFileGateway {
    val events: Flow<BackupFileEvent>

    fun createExportDocument(fileName: String, content: String)

    fun openImportDocument()
}

/**
 * SAF-backed gateway. Export uses [ActivityResultContracts.CreateDocument] so the system picker
 * lets the learner choose a destination and confirm the suggested timestamped .json name; import
 * uses [ActivityResultContracts.OpenDocument]. Cancellation and I/O failures are reported as
 * events rather than crashing the UI.
 */
class AndroidBackupFileGateway(
    context: Context,
) : BackupFileGateway {
    private val appContext = context.applicationContext
    private val channel = Channel<BackupFileEvent>(Channel.BUFFERED)
    override val events: Flow<BackupFileEvent> = channel.receiveAsFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var exportLauncher: ActivityResultLauncher<String>? = null
    private var importLauncher: ActivityResultLauncher<Array<String>>? = null
    private var pendingExportContent: String? = null
    private var pendingExportFileName: String? = null

    /** Must be called before the activity reaches STARTED, typically from onCreate. */
    fun attach(registry: ActivityResultRegistry, lifecycleOwner: LifecycleOwner) {
        exportLauncher = registry.register(
            KEY_EXPORT,
            lifecycleOwner,
            ActivityResultContracts.CreateDocument(MIME_JSON),
        ) { uri ->
            handleExportResult(uri)
        }
        importLauncher = registry.register(
            KEY_IMPORT,
            lifecycleOwner,
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            handleImportResult(uri)
        }
    }

    override fun createExportDocument(fileName: String, content: String) {
        val launcher = exportLauncher
        if (launcher == null) {
            channel.trySend(BackupFileEvent.ExportFailed(BackupFileError.WriteFailed))
            return
        }
        pendingExportContent = content
        pendingExportFileName = fileName
        try {
            launcher.launch(fileName)
        } catch (_: Exception) {
            pendingExportContent = null
            pendingExportFileName = null
            channel.trySend(BackupFileEvent.ExportFailed(BackupFileError.WriteFailed))
        }
    }

    override fun openImportDocument() {
        val launcher = importLauncher
        if (launcher == null) {
            channel.trySend(BackupFileEvent.ImportFailed(BackupFileError.ReadFailed))
            return
        }
        try {
            launcher.launch(IMPORT_MIME_TYPES)
        } catch (_: Exception) {
            channel.trySend(BackupFileEvent.ImportFailed(BackupFileError.ReadFailed))
        }
    }

    private fun handleExportResult(uri: Uri?) {
        val content = pendingExportContent
        val fileName = pendingExportFileName
        pendingExportContent = null
        pendingExportFileName = null
        if (uri == null) {
            channel.trySend(BackupFileEvent.ExportCancelled)
            return
        }
        if (content == null) {
            channel.trySend(BackupFileEvent.ExportFailed(BackupFileError.WriteFailed))
            return
        }
        scope.launch {
            val result = runCatching {
                val output = runCatching {
                    appContext.contentResolver.openOutputStream(uri, "wt")
                }.getOrNull() ?: appContext.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Unable to open export destination")
                output.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                    stream.flush()
                }
            }
            if (result.isSuccess) {
                channel.trySend(
                    BackupFileEvent.ExportSucceeded(fileName ?: DEFAULT_EXPORT_NAME),
                )
            } else {
                channel.trySend(BackupFileEvent.ExportFailed(BackupFileError.WriteFailed))
            }
        }
    }

    private fun handleImportResult(uri: Uri?) {
        if (uri == null) {
            channel.trySend(BackupFileEvent.ImportCancelled)
            return
        }
        scope.launch {
            val fileName = queryDisplayName(uri)
            val result = runCatching {
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open import source")
                input.use { readLimited(it, MAX_IMPORT_BYTES) }
            }
            result.fold(
                onSuccess = { bytes ->
                    channel.trySend(
                        BackupFileEvent.ImportSucceeded(
                            content = bytes.toString(Charsets.UTF_8),
                            fileName = fileName,
                        ),
                    )
                },
                onFailure = { error ->
                    val code = if (error is FileTooLargeException) {
                        BackupFileError.FileTooLarge
                    } else {
                        BackupFileError.ReadFailed
                    }
                    channel.trySend(BackupFileEvent.ImportFailed(code))
                },
            )
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw FileTooLargeException()
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private class FileTooLargeException : IOException("Import file exceeds size limit")

    private companion object {
        const val KEY_EXPORT = "mentorloop-backup-export"
        const val KEY_IMPORT = "mentorloop-backup-import"
        const val MIME_JSON = "application/json"
        const val DEFAULT_EXPORT_NAME = "mentorloop-backup.json"
        const val MAX_IMPORT_BYTES = 20 * 1024 * 1024
        val IMPORT_MIME_TYPES = arrayOf("application/json", "text/plain", "*/*")
    }
}
