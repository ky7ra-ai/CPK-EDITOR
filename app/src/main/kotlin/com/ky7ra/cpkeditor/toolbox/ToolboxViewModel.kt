package com.ky7ra.cpkeditor.toolbox

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ky7ra.cpkeditor.preview.PreviewSource
import com.ky7ra.cpkeditor.xfbin.XfbinException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** A param file that is open for editing. [table] is edited in place; [revision] in the state tells the UI to redraw. */
class ToolSession(
    val tool: ToolFile,
    /** What to show as the file's name. */
    val label: String,
    /** Path inside the open CPK when the file came from there (enables "save into CPK"), else null. */
    val cpkPath: String?,
    val container: ParamContainer,
    val binaryIndex: Int,
    val table: ParamTable,
)

data class ToolboxState(
    val session: ToolSession? = null,
    val revision: Int = 0,
    val dirty: Boolean = false,
    val busy: Boolean = false,
    /** Why the last open failed, or null. */
    val error: String? = null,
    val query: String = "",
    /** Index of the record in the edit sheet, or -1. */
    val editing: Int = -1,
    val notice: String? = null,
)

class ToolboxViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(ToolboxState())
    val state: StateFlow<ToolboxState> = _state.asStateFlow()

    fun openFromCpk(path: String, source: PreviewSource) = load(path.substringAfterLast('/'), path) {
        source.read(path, MAX_FILE)
    }

    fun openFromUri(uri: Uri, displayName: String) = load(displayName, null) {
        val cr = getApplication<Application>().contentResolver
        cr.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_FILE) throw IOException("file is larger than ${MAX_FILE / (1024 * 1024)} MiB")
            }
            out.toByteArray()
        } ?: throw IOException("cannot open the file")
    }

    private fun load(label: String, cpkPath: String?, read: () -> ByteArray) {
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val container = ParamContainer.open(read())
                    val (tool, idx) = ToolCatalog.detect(container)
                        ?: throw XfbinException(
                            com.ky7ra.cpkeditor.xfbin.XfbinErrorKind.UNSUPPORTED_FORMAT,
                            "no editor for this file. Chunks: " + container.binaries.joinToString { it.name },
                        )
                    val table = ParamTable.decode(container.payload(idx), tool.schema)
                    Result.success(ToolSession(tool, label, cpkPath, container, idx, table))
                } catch (e: Exception) {
                    Result.failure(e)
                } catch (e: OutOfMemoryError) {
                    Result.failure(IOException("not enough memory"))
                }
            }
            _state.update { s ->
                result.fold(
                    onSuccess = { s.copy(session = it, busy = false, error = null, revision = s.revision + 1, dirty = false, query = "", editing = -1) },
                    onFailure = { s.copy(busy = false, error = "$label: ${it.message ?: it.javaClass.simpleName}") },
                )
            }
        }
    }

    fun close() {
        _state.update { it.copy(session = null, dirty = false, query = "", editing = -1, error = null) }
    }

    fun clearError() = _state.update { it.copy(error = null) }
    fun consumeNotice() = _state.update { it.copy(notice = null) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun startEdit(index: Int) = _state.update { it.copy(editing = index) }
    fun stopEdit() = _state.update { it.copy(editing = -1) }

    /** Applies [text] to a field. Returns an error message when the text is not valid for that field. */
    fun setValue(rowIndex: Int, field: Field, text: String): String? {
        val s = _state.value.session ?: return "tidak ada file terbuka"
        val row = s.table.rows.getOrNull(rowIndex) ?: return "baris tidak ada"
        val err = s.table.setValueText(row, field, text)
        if (err == null) _state.update { it.copy(dirty = true, revision = it.revision + 1) }
        return err
    }

    /** Adds a record (a copy of [templateIndex] when given) right after it and opens it for editing. */
    fun addRow(templateIndex: Int?) {
        val s = _state.value.session ?: return
        val t = s.table
        val template = templateIndex?.let { t.rows.getOrNull(it) } ?: t.rows.lastOrNull()
        val row = t.newRow(template)
        val at = if (templateIndex != null && templateIndex in t.rows.indices) templateIndex + 1 else t.rows.size
        t.rows.add(at, row)
        _state.update { it.copy(dirty = true, revision = it.revision + 1, editing = at, query = "") }
    }

    fun deleteRow(index: Int) {
        val s = _state.value.session ?: return
        if (index !in s.table.rows.indices) return
        s.table.rows.removeAt(index)
        _state.update { it.copy(dirty = true, revision = it.revision + 1, editing = -1) }
    }

    /** The complete edited file, ready to be written. */
    fun buildBytes(): ByteArray {
        val s = _state.value.session ?: throw IllegalStateException("no file is open")
        return s.container.replacePayload(s.binaryIndex, s.table.encode())
    }

    fun markSaved(message: String) = _state.update { it.copy(dirty = false, notice = message) }

    fun saveToUri(uri: Uri, doneMessage: String, failMessage: (String) -> String) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val bytes = buildBytes()
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                        ?: throw IOException("cannot write the file")
                    null
                } catch (e: Exception) {
                    failMessage(e.message ?: e.javaClass.simpleName)
                }
            }
            if (msg == null) markSaved(doneMessage) else _state.update { it.copy(notice = msg) }
        }
    }

    companion object {
        const val MAX_FILE = 64L * 1024 * 1024
    }
}
