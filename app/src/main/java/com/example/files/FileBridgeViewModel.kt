package com.example.files

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import java.io.File
import java.util.concurrent.atomic.AtomicReference

data class FileBridgeUiState(
    val connectionState: FileBridgeConnectionState = FileBridgeConnectionState.CHECKING,
    val serverVersion: String = "",
    val drives: List<DriveInfo> = emptyList(),
    val selectedDrive: DriveInfo? = null,
    val currentPath: String? = null,
    val parentPath: String? = null,
    val items: List<RemoteFileItem> = emptyList(),
    val isLoading: Boolean = false,
    val sortField: FileSortField = FileSortField.NAME,
    val sortAscending: Boolean = true,
    val filterCategory: FileFilterCategory = FileFilterCategory.ALL,
    val searchQuery: String = "",
    val transfer: TransferStatus = TransferStatus.Idle,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val activeViewerItem: RemoteFileItem? = null,
    val uploadConflict: UploadConflict? = null,
    val isUsbCablePlugged: Boolean = false,
) {
    val breadcrumbs: List<BreadcrumbSegment>
        get() {
            val drive = selectedDrive ?: return emptyList()
            val cur = currentPath ?: drive.mountPath
            return buildBreadcrumbs(drive.mountPath, drive.label, cur)
        }

    val visibleItems: List<RemoteFileItem>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return items
            return items.filter { it.name.contains(q, ignoreCase = true) }
        }
}

class FileBridgeViewModel(
    application: Application,
    val repository: FileBridgeRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, FileBridgeRepository(application))

    private val _uiState = MutableStateFlow(FileBridgeUiState())
    val uiState: StateFlow<FileBridgeUiState> = _uiState.asStateFlow()

    private val activeCallRef = AtomicReference<Call?>(null)
    private var transferJob: Job? = null
    private var monitorJob: Job? = null
    private var usbPluggedFlag: Boolean = false

    fun setUsbPlugged(plugged: Boolean) {
        val changed = usbPluggedFlag != plugged
        usbPluggedFlag = plugged
        _uiState.update { it.copy(isUsbCablePlugged = plugged) }
        if (changed) {
            refreshConnectionAndDrives()
        }
    }

    fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        refreshConnectionAndDrives()
        monitorJob = viewModelScope.launch {
            while (isActive) {
                delay(4000L)
                val health = repository.checkHealth()
                if (health.isSuccess && health.getOrNull()?.ok == true) {
                    val wasDisconnected = _uiState.value.connectionState != FileBridgeConnectionState.CONNECTED
                    _uiState.update {
                        it.copy(
                            connectionState = FileBridgeConnectionState.CONNECTED,
                            serverVersion = health.getOrNull()?.version.orEmpty(),
                        )
                    }
                    if (wasDisconnected && _uiState.value.drives.isEmpty()) {
                        loadDrivesInternal()
                    }
                } else {
                    _uiState.update {
                        it.copy(connectionState = FileBridgeConnectionState.DISCONNECTED)
                    }
                }
            }
        }
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun refreshConnectionAndDrives() {
        viewModelScope.launch {
            _uiState.update { it.copy(connectionState = FileBridgeConnectionState.CHECKING, errorMessage = null) }
            val healthRes = repository.checkHealth()
            val health = healthRes.getOrNull()
            if (healthRes.isFailure || health?.ok != true) {
                _uiState.update {
                    it.copy(
                        connectionState = FileBridgeConnectionState.DISCONNECTED,
                        isLoading = false,
                        errorMessage = if (usbPluggedFlag) {
                            "تعذر الوصول إلى خادم الملفات على الكمبيوتر. تأكد من تشغيل برنامج Mezu Controller X على الكمبيوتر."
                        } else {
                            "وصّل كابل USB وفعّل تصحيح أخطاء USB وشغّل برنامج الكمبيوتر."
                        },
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    connectionState = FileBridgeConnectionState.CONNECTED,
                    serverVersion = health.version,
                    errorMessage = null,
                )
            }
            loadDrivesInternal()
        }
    }

    private suspend fun loadDrivesInternal() {
        _uiState.update { it.copy(isLoading = true) }
        val res = repository.loadDrives()
        res.onSuccess { drives ->
            _uiState.update { cur ->
                val stillSelected = drives.firstOrNull { it.mountPath == cur.selectedDrive?.mountPath }
                cur.copy(
                    drives = drives,
                    selectedDrive = stillSelected,
                    isLoading = false,
                    errorMessage = null,
                )
            }
            val current = _uiState.value.currentPath
            if (current != null && _uiState.value.selectedDrive != null) {
                loadDirectoryInternal(current)
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "تعذر جلب وحدات التخزين.",
                )
            }
        }
    }

    fun openDrive(drive: DriveInfo) {
        _uiState.update {
            it.copy(
                selectedDrive = drive,
                currentPath = drive.mountPath,
                searchQuery = "",
                errorMessage = null,
            )
        }
        viewModelScope.launch { loadDirectoryInternal(drive.mountPath) }
    }

    fun returnToDrives() {
        _uiState.update {
            it.copy(
                selectedDrive = null,
                currentPath = null,
                parentPath = null,
                items = emptyList(),
                searchQuery = "",
                errorMessage = null,
            )
        }
        viewModelScope.launch { loadDrivesInternal() }
    }

    fun navigateToPath(path: String) {
        _uiState.update { it.copy(currentPath = path, searchQuery = "", errorMessage = null) }
        viewModelScope.launch { loadDirectoryInternal(path) }
    }

    fun navigateUp(): Boolean {
        val st = _uiState.value
        if (st.activeViewerItem != null) {
            closeViewer()
            return true
        }
        if (st.currentPath == null) return false
        val driveRoot = st.selectedDrive?.mountPath?.replace('\\', '/')?.trimEnd('/')
        val cur = st.currentPath.replace('\\', '/').trimEnd('/')
        if (driveRoot != null && cur.equals(driveRoot, ignoreCase = true)) {
            returnToDrives()
            return true
        }
        val parent = st.parentPath
        if (parent != null) {
            navigateToPath(parent)
            return true
        }
        returnToDrives()
        return true
    }

    fun refreshCurrent() {
        val path = _uiState.value.currentPath
        if (path == null) {
            refreshConnectionAndDrives()
        } else {
            viewModelScope.launch { loadDirectoryInternal(path) }
        }
    }

    fun setSort(field: FileSortField) {
        _uiState.update { cur ->
            val nextAsc = if (cur.sortField == field) !cur.sortAscending else true
            cur.copy(sortField = field, sortAscending = nextAsc)
        }
        val path = _uiState.value.currentPath ?: return
        viewModelScope.launch { loadDirectoryInternal(path) }
    }

    fun setFilter(filter: FileFilterCategory) {
        _uiState.update { it.copy(filterCategory = filter) }
        val path = _uiState.value.currentPath ?: return
        viewModelScope.launch { loadDirectoryInternal(path) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    private suspend fun loadDirectoryInternal(path: String) {
        val st = _uiState.value
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val res = repository.listDirectory(path, st.sortField, st.sortAscending, st.filterCategory)
        res.onSuccess { listing ->
            _uiState.update {
                it.copy(
                    currentPath = listing.path,
                    parentPath = listing.parent,
                    items = listing.items,
                    isLoading = false,
                    errorMessage = null,
                )
            }
        }.onFailure { err ->
            val isNet = err is FileBridgeException.Network
            _uiState.update {
                it.copy(
                    isLoading = false,
                    connectionState = if (isNet) FileBridgeConnectionState.DISCONNECTED else it.connectionState,
                    errorMessage = err.message ?: "تعذر قراءة المجلد.",
                )
            }
        }
    }

    fun openItem(item: RemoteFileItem) {
        if (item.isDir) {
            navigateToPath(item.path)
        } else {
            _uiState.update { it.copy(activeViewerItem = item) }
        }
    }

    fun closeViewer() {
        _uiState.update { it.copy(activeViewerItem = null) }
    }

    fun createFolder(name: String) {
        val dir = _uiState.value.currentPath ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.createFolder(dir, clean)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "تم إنشاء المجلد «$clean»") }
                    loadDirectoryInternal(dir)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "تعذر إنشاء المجلد.") }
                }
        }
    }

    fun downloadItem(item: RemoteFileItem) {
        if (item.isDir) return
        if (transferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "يوجد نقل جارٍ حالياً، انتظر أو ألغِه أولاً.") }
            return
        }
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(transfer = TransferStatus.Running(isUpload = false, fileName = item.name, bytesDone = 0L, totalBytes = item.size))
            }
            val res = repository.saveToDownloads(
                item = item,
                onProgress = { done, total ->
                    _uiState.update {
                        it.copy(transfer = TransferStatus.Running(false, item.name, done, if (total > 0) total else item.size))
                    }
                },
                onCallCreated = { activeCallRef.set(it) },
            )
            activeCallRef.set(null)
            _uiState.update { it.copy(transfer = TransferStatus.Idle) }
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "تم حفظ «${item.name}» في التنزيلات.") }
            }.onFailure { err ->
                if (transferJob?.isCancelled != true) {
                    _uiState.update { it.copy(errorMessage = err.message ?: "تعذر تنزيل الملف.") }
                }
            }
        }
    }

    fun uploadUris(uris: List<Uri>, overwrite: Boolean = false) {
        val destDir = _uiState.value.currentPath ?: return
        if (uris.isEmpty()) return
        if (transferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "يوجد نقل جارٍ حالياً، انتظر أو ألغِه أولاً.") }
            return
        }
        transferJob = viewModelScope.launch {
            var uploadedCount = 0
            for ((index, uri) in uris.withIndex()) {
                val (name, size) = repository.queryDisplayNameAndSize(uri)
                _uiState.update {
                    it.copy(
                        transfer = TransferStatus.Running(
                            isUpload = true,
                            fileName = name,
                            bytesDone = 0L,
                            totalBytes = size,
                            queueIndex = index + 1,
                            queueTotal = uris.size,
                        )
                    )
                }
                val res = repository.uploadFromUri(
                    uri = uri,
                    destDir = destDir,
                    overwrite = overwrite,
                    onProgress = { done, total ->
                        _uiState.update {
                            it.copy(
                                transfer = TransferStatus.Running(
                                    isUpload = true,
                                    fileName = name,
                                    bytesDone = done,
                                    totalBytes = total,
                                    queueIndex = index + 1,
                                    queueTotal = uris.size,
                                )
                            )
                        }
                    },
                    onCallCreated = { activeCallRef.set(it) },
                )
                activeCallRef.set(null)
                val err = res.exceptionOrNull()
                if (err is FileBridgeException.Conflict) {
                    _uiState.update {
                        it.copy(
                            transfer = TransferStatus.Idle,
                            uploadConflict = UploadConflict(name, destDir, uri.toString()),
                        )
                    }
                    break
                } else if (err != null) {
                    if (transferJob?.isCancelled != true) {
                        _uiState.update { it.copy(transfer = TransferStatus.Idle, errorMessage = err.message ?: "فشل رفع «$name».") }
                    }
                    break
                } else {
                    uploadedCount++
                }
            }
            _uiState.update { it.copy(transfer = TransferStatus.Idle) }
            if (uploadedCount > 0) {
                _uiState.update {
                    it.copy(statusMessage = if (uploadedCount == 1) "تم رفع الملف بنجاح." else "تم رفع $uploadedCount ملفات بنجاح.")
                }
                loadDirectoryInternal(destDir)
            }
        }
    }

    fun resolveUploadConflict(overwrite: Boolean) {
        val conflict = _uiState.value.uploadConflict ?: return
        _uiState.update { it.copy(uploadConflict = null) }
        if (overwrite) {
            uploadUris(listOf(Uri.parse(conflict.uriString)), overwrite = true)
        }
    }

    fun cancelTransfer() {
        activeCallRef.getAndSet(null)?.cancel()
        transferJob?.cancel()
        transferJob = null
        _uiState.update { it.copy(transfer = TransferStatus.Idle, statusMessage = "تم إلغاء النقل.") }
    }

    suspend fun downloadToCacheForViewer(item: RemoteFileItem): Result<File> =
        repository.downloadToViewerCache(item)

    suspend fun readTextForViewer(item: RemoteFileItem): Result<Pair<String, Boolean>> =
        repository.readTextFile(item)

    fun openExternal(file: File, mimeType: String) {
        if (!repository.openFileExternally(file, mimeType)) {
            _uiState.update { it.copy(statusMessage = "لا يوجد تطبيق على الهاتف يدعم فتح هذا النوع.") }
        }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun consumeErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        stopMonitoring()
        activeCallRef.getAndSet(null)?.cancel()
        super.onCleared()
    }
}
