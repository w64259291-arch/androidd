package com.example.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.example.data.CleanupResult
import com.example.data.RecentVoiceNoteItem
import com.example.data.VoiceNoteScanStats
import com.example.data.VoiceNoteSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference

class WhatsAppStorageManager(val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasSafAccess(safTreeUri: String?): Boolean {
        if (safTreeUri.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(safTreeUri) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
    }

    fun hasAnyStorageAccess(safTreeUri: String?): Boolean {
        return hasAllFilesAccess() || hasSafAccess(safTreeUri)
    }

    fun persistSafPermission(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }.onFailure {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }

    fun getVoiceNotesDirectories(): List<File> {
        val root = Environment.getExternalStorageDirectory() ?: return emptyList()
        val candidates = listOf(
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes"),
            File(root, "WhatsApp/Media/WhatsApp Voice Notes"),
            File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Voice Notes"),
            File(root, "WhatsApp Business/Media/WhatsApp Voice Notes"),
        )
        return candidates.filter { it.exists() && it.isDirectory }
    }

    fun getImageDirectories(): List<File> {
        val root = Environment.getExternalStorageDirectory() ?: return emptyList()
        val candidates = listOf(
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"),
            File(root, "WhatsApp/Media/WhatsApp Images"),
            File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Images"),
            File(root, "WhatsApp Business/Media/WhatsApp Images"),
        )
        return candidates.filter { it.exists() && it.isDirectory }
    }

    suspend fun awaitNewVoiceNote(
        timeoutSeconds: Int,
        safTreeUri: String?,
        arrivedAtMs: Long = System.currentTimeMillis(),
        excludeIdentifiers: Set<String> = emptySet(),
        shouldAbort: () -> Boolean = { false },
    ): VoiceNoteSource? = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + timeoutSeconds.coerceIn(2, 30) * 1000L
        val recentCutoffMs = minOf(arrivedAtMs, startMs) - 30_000L

        val dirs = if (hasAllFilesAccess()) getVoiceNotesDirectories() else emptyList()

        val observedCandidate = AtomicReference<File?>(null)
        val observers = mutableListOf<FileObserver>()

        if (dirs.isNotEmpty()) {
            val watchTargets = buildList {
                dirs.forEach { dir ->
                    add(dir)
                    dir.listFiles { f -> f.isDirectory && !f.name.equals("Sent", ignoreCase = true) }
                        ?.sortedByDescending { it.lastModified() }
                        ?.take(8)
                        ?.forEach { add(it) }
                }
            }
            watchTargets.forEach { target ->
                createObserver(target) { file ->
                    if (isValidOpusFile(file) &&
                        !isInSentSubdir(file) &&
                        !excludeIdentifiers.contains(file.absolutePath)
                    ) {
                        observedCandidate.compareAndSet(null, file)
                    }
                }?.let { obs ->
                    runCatching { obs.startWatching() }
                    observers.add(obs)
                }
            }
        }

        try {
            while (true) {
                if (shouldAbort()) return@withContext null
                val directMatch = observedCandidate.getAndSet(null)
                    ?: findNewestUnclaimedOpusFile(dirs, excludeIdentifiers, recentCutoffMs)

                if (directMatch != null &&
                    !excludeIdentifiers.contains(directMatch.absolutePath) &&
                    waitUntilFileStable(directMatch)
                ) {
                    return@withContext VoiceNoteSource.FileSource(directMatch)
                }

                if (hasSafAccess(safTreeUri) && safTreeUri != null) {
                    val safMatch = findNewestSafOpus(safTreeUri, excludeIdentifiers, recentCutoffMs)
                    if (safMatch != null) {
                        delay(300L)
                        return@withContext safMatch
                    }
                }

                if (System.currentTimeMillis() >= deadlineMs) break
                delay(350L)
            }
            null
        } finally {
            observers.forEach { obs -> runCatching { obs.stopWatching() } }
        }
    }

    suspend fun awaitNewImage(
        timeoutSeconds: Int,
        safTreeUri: String?,
        arrivedAtMs: Long = System.currentTimeMillis(),
        excludeIdentifiers: Set<String> = emptySet(),
        shouldAbort: () -> Boolean = { false },
    ): VoiceNoteSource? = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + timeoutSeconds.coerceIn(2, 30) * 1000L
        val recentCutoffMs = minOf(arrivedAtMs, startMs) - 30_000L

        val dirs = if (hasAllFilesAccess()) getImageDirectories() else emptyList()

        val observedCandidate = AtomicReference<File?>(null)
        val observers = mutableListOf<FileObserver>()

        if (dirs.isNotEmpty()) {
            val watchTargets = buildList {
                dirs.forEach { dir ->
                    add(dir)
                    dir.listFiles { f -> f.isDirectory && !f.name.equals("Sent", ignoreCase = true) }
                        ?.sortedByDescending { it.lastModified() }
                        ?.take(8)
                        ?.forEach { add(it) }
                }
            }
            watchTargets.forEach { target ->
                createObserver(target) { file ->
                    if (isValidImageFile(file) &&
                        !isInSentSubdir(file) &&
                        !excludeIdentifiers.contains(file.absolutePath)
                    ) {
                        observedCandidate.compareAndSet(null, file)
                    }
                }?.let { obs ->
                    runCatching { obs.startWatching() }
                    observers.add(obs)
                }
            }
        }

        try {
            while (true) {
                if (shouldAbort()) return@withContext null
                val directMatch = observedCandidate.getAndSet(null)
                    ?: findNewestUnclaimedImageFile(dirs, excludeIdentifiers, recentCutoffMs)

                if (directMatch != null &&
                    !excludeIdentifiers.contains(directMatch.absolutePath) &&
                    waitUntilFileStable(directMatch)
                ) {
                    return@withContext VoiceNoteSource.FileSource(directMatch)
                }

                if (hasSafAccess(safTreeUri) && safTreeUri != null) {
                    val safMatch = findNewestSafImage(safTreeUri, excludeIdentifiers, recentCutoffMs)
                    if (safMatch != null) {
                        delay(300L)
                        return@withContext safMatch
                    }
                }

                if (System.currentTimeMillis() >= deadlineMs) break
                delay(350L)
            }
            null
        } finally {
            observers.forEach { obs -> runCatching { obs.stopWatching() } }
        }
    }

    fun snapshotCurrentVoiceNotes(safTreeUri: String?): Set<String> {
        val dirs = if (hasAllFilesAccess()) getVoiceNotesDirectories() else emptyList()
        return collectCurrentOpusPaths(dirs, safTreeUri)
    }

    suspend fun spawnTestOpusFromExisting(): File? = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext null
        val dirs = getVoiceNotesDirectories()
        if (dirs.isEmpty()) return@withContext null

        val sourceOpus = dirs.asSequence()
            .flatMap { it.walkTopDown() }
            .filter { it.isFile && isValidOpusFile(it) && !it.name.startsWith("PTT-android-TEST-") }
            .maxByOrNull { it.lastModified() }
            ?: return@withContext null

        val targetDir = dirs.first().listFiles { f -> f.isDirectory }
            ?.maxByOrNull { it.lastModified() }
            ?: dirs.first()

        val testFile = File(targetDir, "PTT-android-TEST-${System.currentTimeMillis()}.opus")
        return@withContext runCatching {
            sourceOpus.copyTo(testFile, overwrite = true)
            testFile.setLastModified(System.currentTimeMillis())
            testFile
        }.getOrNull()
    }

    suspend fun findVoiceNoteNearTimestamp(
        arrivedAtMs: Long,
        safTreeUri: String?,
        excludeIdentifiers: Set<String> = emptySet(),
    ): VoiceNoteSource? = withContext(Dispatchers.IO) {
        val minTs = arrivedAtMs - 15_000L
        val maxTs = arrivedAtMs + 1_800_000L

        if (hasAllFilesAccess()) {
            val match = getVoiceNotesDirectories()
                .asSequence()
                .flatMap { it.walkTopDown() }
                .filter {
                    it.isFile &&
                        isValidOpusFile(it) &&
                        !isInSentSubdir(it) &&
                        !excludeIdentifiers.contains(it.absolutePath) &&
                        it.lastModified() in minTs..maxTs
                }
                .minByOrNull { kotlin.math.abs(it.lastModified() - arrivedAtMs) }

            if (match != null) {
                return@withContext VoiceNoteSource.FileSource(match)
            }
        }

        if (hasSafAccess(safTreeUri) && safTreeUri != null) {
            val treeUri = runCatching { Uri.parse(safTreeUri) }.getOrNull()
            if (treeUri != null) {
                var best: Triple<Uri, String, Long>? = null
                walkSafTree(
                    treeUri = treeUri,
                    parentDocId = DocumentsContract.getTreeDocumentId(treeUri),
                    maxDepth = 3,
                    ignoreSentDirs = true,
                ) { docUri, name, size, lastMod ->
                    if (name.lowercase().endsWith(".opus") &&
                        size > 0L &&
                        !excludeIdentifiers.contains(docUri.toString()) &&
                        lastMod in minTs..maxTs
                    ) {
                        val currentBest = best
                        if (currentBest == null ||
                            kotlin.math.abs(lastMod - arrivedAtMs) < kotlin.math.abs(currentBest.third - arrivedAtMs)
                        ) {
                            best = Triple(docUri, name, lastMod)
                        }
                    }
                }
                if (best != null) {
                    return@withContext VoiceNoteSource.UriSource(best!!.first.toString(), best!!.second)
                }
            }
        }

        null
    }

    suspend fun listRecentVoiceNotes(
        safTreeUri: String?,
        limit: Int = 12,
    ): List<RecentVoiceNoteItem> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<RecentVoiceNoteItem>()
        val seenKeys = mutableSetOf<String>()

        if (hasAllFilesAccess()) {
            getVoiceNotesDirectories().forEach { dir ->
                dir.walkTopDown()
                    .filter { it.isFile && isValidOpusFile(it) }
                    .forEach { file ->
                        val dedup = file.name + "_" + file.length()
                        if (seenKeys.add(dedup)) {
                            collected.add(
                                RecentVoiceNoteItem(
                                    source = VoiceNoteSource.FileSource(file),
                                    displayName = file.name,
                                    lastModifiedMs = file.lastModified(),
                                    sizeBytes = file.length(),
                                ),
                            )
                        }
                    }
            }
        }

        if (hasSafAccess(safTreeUri) && safTreeUri != null) {
            val treeUri = runCatching { Uri.parse(safTreeUri) }.getOrNull()
            if (treeUri != null) {
                walkSafTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)) { docUri, name, size, lastMod ->
                    if (name.lowercase().endsWith(".opus") && size > 0L) {
                        val dedup = name + "_" + size
                        if (seenKeys.add(dedup)) {
                            collected.add(
                                RecentVoiceNoteItem(
                                    source = VoiceNoteSource.UriSource(docUri.toString(), name),
                                    displayName = name,
                                    lastModifiedMs = lastMod,
                                    sizeBytes = size,
                                ),
                            )
                        }
                    }
                }
            }
        }

        collected
            .sortedByDescending { it.lastModifiedMs }
            .take(limit)
    }

    suspend fun scanVoiceNotes(
        retentionHours: Int,
        safTreeUri: String?,
    ): VoiceNoteScanStats = withContext(Dispatchers.IO) {
        val hasDirect = hasAllFilesAccess()
        val hasSaf = hasSafAccess(safTreeUri)
        if (!hasDirect && !hasSaf) {
            return@withContext VoiceNoteScanStats(hasStorageAccess = false)
        }

        val cutoffMs = System.currentTimeMillis() - retentionHours.coerceAtLeast(1) * 3_600_000L
        val scannedPaths = mutableListOf<String>()
        var totalFiles = 0
        var totalBytes = 0L
        var eligibleCount = 0
        var eligibleBytes = 0L
        val seenKeys = mutableSetOf<String>()

        if (hasDirect) {
            val dirs = getVoiceNotesDirectories()
            dirs.forEach { dir ->
                scannedPaths.add(dir.absolutePath)
                dir.walkTopDown()
                    .filter { it.isFile && isOpusOrTempAudio(it.name) }
                    .forEach { file ->
                        seenKeys.add(file.name + "_" + file.length())
                        totalFiles++
                        val len = file.length()
                        totalBytes += len
                        if (file.lastModified() < cutoffMs) {
                            eligibleCount++
                            eligibleBytes += len
                        }
                    }
            }
        }

        if (hasSaf && safTreeUri != null) {
            val treeUri = Uri.parse(safTreeUri)
            scannedPaths.add("Carpeta SAF seleccionada")
            walkSafTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)) { docUri, name, size, lastMod ->
                if (isOpusOrTempAudio(name) && seenKeys.add(name + "_" + size)) {
                    totalFiles++
                    totalBytes += size
                    if (lastMod in 1 until cutoffMs) {
                        eligibleCount++
                        eligibleBytes += size
                    }
                }
            }
        }

        VoiceNoteScanStats(
            scannedPaths = scannedPaths.distinct(),
            totalFiles = totalFiles,
            totalBytes = totalBytes,
            eligibleForDeletionCount = eligibleCount,
            eligibleBytes = eligibleBytes,
            hasStorageAccess = true,
        )
    }

    suspend fun cleanupOldVoiceNotes(
        retentionHours: Int,
        safTreeUri: String?,
    ): CleanupResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cutoffMs = now - retentionHours.coerceAtLeast(1) * 3_600_000L
        var deletedCount = 0
        var freedBytes = 0L

        if (hasAllFilesAccess()) {
            getVoiceNotesDirectories().forEach { dir ->
                dir.walkTopDown()
                    .filter { it.isFile && isOpusOrTempAudio(it.name) && it.lastModified() < cutoffMs }
                    .toList()
                    .forEach { file ->
                        val len = file.length()
                        if (runCatching { file.delete() }.getOrDefault(false)) {
                            deletedCount++
                            freedBytes += len
                        }
                    }
            }
            getImageDirectories().forEach { dir ->
                dir.walkTopDown()
                    .filter { it.isFile && isImageFile(it.name) && it.lastModified() < cutoffMs }
                    .toList()
                    .forEach { file ->
                        val len = file.length()
                        if (runCatching { file.delete() }.getOrDefault(false)) {
                            deletedCount++
                            freedBytes += len
                        }
                    }
            }
        }

        if (hasSafAccess(safTreeUri) && safTreeUri != null) {
            val treeUri = Uri.parse(safTreeUri)
            val toDelete = mutableListOf<Pair<Uri, Long>>()
            walkSafTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)) { docUri, name, size, lastMod ->
                if ((isOpusOrTempAudio(name) || isImageFile(name)) && lastMod in 1 until cutoffMs) {
                    toDelete.add(docUri to size)
                }
            }
            toDelete.forEach { (docUri, size) ->
                val deleted = runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, docUri)
                }.getOrDefault(false)
                if (deleted) {
                    deletedCount++
                    freedBytes += size
                }
            }
        }

        val postScan = scanVoiceNotes(retentionHours, safTreeUri)
        CleanupResult(
            deletedCount = deletedCount,
            freedBytes = freedBytes,
            remainingCount = postScan.totalFiles,
            remainingBytes = postScan.totalBytes,
            timestampMs = now,
        )
    }

    private fun collectCurrentOpusPaths(dirs: List<File>, safTreeUri: String?): Set<String> {
        val result = mutableSetOf<String>()
        dirs.forEach { dir ->
            dir.listFiles { f -> f.isDirectory }
                ?.sortedByDescending { it.lastModified() }
                ?.take(2)
                ?.forEach { sub ->
                    sub.listFiles { f -> f.isFile && isValidOpusFile(f) }
                        ?.forEach { result.add(it.absolutePath) }
                }
            dir.listFiles { f -> f.isFile && isValidOpusFile(f) }
                ?.forEach { result.add(it.absolutePath) }
        }
        if (hasSafAccess(safTreeUri) && safTreeUri != null) {
            val treeUri = Uri.parse(safTreeUri)
            walkSafTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri), maxDepth = 2) { docUri, name, _, _ ->
                if (name.lowercase().endsWith(".opus")) {
                    result.add(docUri.toString())
                }
            }
        }
        return result
    }

    private fun findNewestUnclaimedOpusFile(
        dirs: List<File>,
        excludeIdentifiers: Set<String>,
        recentCutoffMs: Long,
    ): File? {
        return dirs.asSequence()
            .flatMap { it.walkTopDown() }
            .filter {
                it.isFile &&
                    isValidOpusFile(it) &&
                    !isInSentSubdir(it) &&
                    !excludeIdentifiers.contains(it.absolutePath) &&
                    it.lastModified() >= recentCutoffMs
            }
            .maxByOrNull { it.lastModified() }
    }

    private fun findNewestUnclaimedImageFile(
        dirs: List<File>,
        excludeIdentifiers: Set<String>,
        recentCutoffMs: Long,
    ): File? {
        return dirs.asSequence()
            .flatMap { it.walkTopDown() }
            .filter {
                it.isFile &&
                    isValidImageFile(it) &&
                    !isInSentSubdir(it) &&
                    !excludeIdentifiers.contains(it.absolutePath) &&
                    it.lastModified() >= recentCutoffMs
            }
            .maxByOrNull { it.lastModified() }
    }

    private fun findNewestSafOpus(
        safTreeUri: String,
        excludeIdentifiers: Set<String>,
        recentCutoffMs: Long,
    ): VoiceNoteSource.UriSource? {
        val treeUri = runCatching { Uri.parse(safTreeUri) }.getOrNull() ?: return null
        var best: Triple<Uri, String, Long>? = null
        walkSafTree(
            treeUri = treeUri,
            parentDocId = DocumentsContract.getTreeDocumentId(treeUri),
            maxDepth = 3,
            ignoreSentDirs = true,
        ) { docUri, name, size, lastMod ->
            if (name.lowercase().endsWith(".opus") &&
                size > 0L &&
                !excludeIdentifiers.contains(docUri.toString()) &&
                lastMod >= recentCutoffMs
            ) {
                val currentBest = best
                if (currentBest == null || lastMod > currentBest.third) {
                    best = Triple(docUri, name, lastMod)
                }
            }
        }
        return best?.let { VoiceNoteSource.UriSource(it.first.toString(), it.second) }
    }

    private fun findNewestSafImage(
        safTreeUri: String,
        excludeIdentifiers: Set<String>,
        recentCutoffMs: Long,
    ): VoiceNoteSource.UriSource? {
        val treeUri = runCatching { Uri.parse(safTreeUri) }.getOrNull() ?: return null
        var best: Triple<Uri, String, Long>? = null
        walkSafTree(
            treeUri = treeUri,
            parentDocId = DocumentsContract.getTreeDocumentId(treeUri),
            maxDepth = 3,
            ignoreSentDirs = true,
        ) { docUri, name, size, lastMod ->
            val lower = name.lowercase()
            val isImg = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
            if (isImg &&
                size > 0L &&
                !excludeIdentifiers.contains(docUri.toString()) &&
                lastMod >= recentCutoffMs
            ) {
                val currentBest = best
                if (currentBest == null || lastMod > currentBest.third) {
                    best = Triple(docUri, name, lastMod)
                }
            }
        }
        return best?.let { VoiceNoteSource.UriSource(it.first.toString(), it.second) }
    }

    private fun isInSentSubdir(file: File): Boolean {
        var current: File? = file.parentFile
        repeat(3) {
            if (current == null) return false
            if (current.name.equals("Sent", ignoreCase = true)) return true
            current = current.parentFile
        }
        return false
    }

    private fun walkSafTree(
        treeUri: Uri,
        parentDocId: String,
        maxDepth: Int = 3,
        depth: Int = 0,
        ignoreSentDirs: Boolean = false,
        onFile: (docUri: Uri, name: String, size: Long, lastModified: Long) -> Unit,
    ) {
        if (depth > maxDepth) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                val subDirs = mutableListOf<Pair<String, Long>>()
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val lastMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!ignoreSentDirs || !name.equals("Sent", ignoreCase = true)) {
                            subDirs.add(docId to lastMod)
                        }
                    } else {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        onFile(docUri, name, size, lastMod)
                    }
                }

                subDirs.sortedByDescending { it.second }
                    .take(8)
                    .forEach { (subId, _) ->
                        walkSafTree(treeUri, subId, maxDepth, depth + 1, ignoreSentDirs, onFile)
                    }
            }
        }
    }

    private suspend fun waitUntilFileStable(file: File): Boolean {
        var prevSize = file.length()
        repeat(5) {
            delay(180L)
            if (!file.exists()) return false
            val newSize = file.length()
            if (newSize > 128L && newSize == prevSize) return true
            prevSize = newSize
        }
        return file.exists() && file.length() > 0L
    }

    private fun isValidOpusFile(file: File): Boolean {
        val lower = file.name.lowercase()
        return lower.endsWith(".opus") && file.exists() && file.length() > 0L
    }

    private fun isValidImageFile(file: File): Boolean {
        val lower = file.name.lowercase()
        val isImg = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
        return isImg && file.exists() && file.length() > 0L
    }

    private fun isOpusOrTempAudio(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".opus") || lower.endsWith(".opus.tmp")
    }

    private fun isImageFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
    }

    private fun createObserver(dir: File, onAudioEvent: (File) -> Unit): FileObserver? {
        if (!dir.exists() || !dir.isDirectory) return null
        val mask = FileObserver.CREATE or FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(dir, mask) {
                override fun onEvent(event: Int, path: String?) {
                    if (path != null) {
                        onAudioEvent(File(dir, path))
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(dir.absolutePath, mask) {
                override fun onEvent(event: Int, path: String?) {
                    if (path != null) {
                        onAudioEvent(File(dir, path))
                    }
                }
            }
        }
    }
}
