package com.gurnoor.orbit.backup

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gurnoor.orbit.BuildConfig
import com.gurnoor.orbit.data.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Backup bookkeeping lives in its own store, so it is never inside a backup and survives a restore. */
private val Context.backupStore: DataStore<Preferences> by preferencesDataStore(name = "orbit_backup")

data class BackupState(
    val folder: Uri? = null,
    val lastBackupAt: Instant? = null,
    val keyReady: Boolean = false,
) {
    val setUp: Boolean get() = folder != null && keyReady
}

/** A database the backup snapshots. Room ones pass their open helper; the wellbeing db joins in V1. */
class BackupDb(val fileName: String, val file: () -> File, val open: () -> SupportSQLiteDatabase?)

/**
 * Local encrypted backup (ORBIT_3_SPEC §3.3, docs/notes/q-encrypted-backup.md).
 * Snapshot → ZIP → encrypt into the picked folder → read back and integrity-check → rotate.
 */
class BackupManager(private val c: AppContainer) {
    private val ctx: Context = c.appContext
    private val mutex = Mutex()

    private object K {
        val folder = stringPreferencesKey("folder_uri")
        val last = longPreferencesKey("last_backup_at")
    }

    /** Registered by the containers that own databases. Order = order in the ZIP. */
    val databases = mutableListOf<BackupDb>()

    val state: Flow<BackupState> = ctx.backupStore.data.map { p ->
        BackupState(p[K.folder]?.let(Uri::parse), p[K.last]?.let(Instant::ofEpochMilli), keyFile().exists())
    }

    suspend fun current(): BackupState = state.first()

    // ---------- Setup ----------

    /** Only the phone's own storage; cloud providers are refused. */
    fun isOnDevice(tree: Uri): Boolean = tree.authority == LOCAL_AUTHORITY

    suspend fun setFolder(tree: Uri) {
        ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val old = current().folder
        ctx.backupStore.edit { it[K.folder] = tree.toString() }
        if (old != null && old != tree) runCatching {
            ctx.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    /** Derives the key from [passphrase] (slow) and keeps a Keystore-wrapped copy. */
    suspend fun setPassphrase(passphrase: CharArray, iterations: Int = BackupFormat.MIN_ITERATIONS) = withContext(Dispatchers.Default) {
        val salt = BackupFormat.newSalt()
        val key = BackupFormat.deriveKey(passphrase, salt, iterations)
        storeKey(key, salt, iterations)
        key.fill(0)
    }

    // ---------- Back up ----------

    sealed interface Result {
        data class Done(val name: String) : Result
        data object NotSetUp : Result
        data object FolderGone : Result
        data class Failed(val why: String) : Result
    }

    suspend fun backUpNow(): Result = mutex.withLock {
        withContext(Dispatchers.IO) {
            val st = current()
            val folder = st.folder ?: return@withContext Result.NotSetUp
            val stored = loadKey() ?: return@withContext Result.NotSetUp
            if (!folderUsable(folder)) return@withContext Result.FolderGone
            val name = "orbit-backup-" + LocalDateTime.now().format(STAMP) + ".orbitbak"
            try {
                val partial = writeEncrypted(folder, "$name.partial", stored)
                verify(partial, stored.key)
                val final = DocumentsContract.renameDocument(ctx.contentResolver, partial, name) ?: partial
                if (displayName(final) != name) throw IllegalStateException("rename")
                rotate(folder)
                ctx.backupStore.edit { it[K.last] = System.currentTimeMillis() }
                Result.Done(name)
            } catch (e: Exception) {
                cleanPartials(folder)
                Result.Failed(e.javaClass.simpleName)
            } finally {
                stored.key.fill(0)
            }
        }
    }

    class StoredKey internal constructor(val key: ByteArray, val salt: ByteArray, val iterations: Int)

    private suspend fun writeEncrypted(folder: Uri, name: String, k: StoredKey): Uri {
        val zip = File(ctx.cacheDir, "backup-plain.zip")
        try {
            buildZip(zip, c.settings.exportForBackup())
            val doc = DocumentsContract.createDocument(ctx.contentResolver, folderDoc(folder), MIME, name)
                ?: throw IllegalStateException("create")
            ctx.contentResolver.openOutputStream(doc, "w")!!.use { out ->
                FileInputStream(zip).use { BackupFormat.encrypt(it.buffered(), out, k.key, k.salt, k.iterations) }
            }
            return doc
        } finally {
            zip.delete()
        }
    }

    /** Snapshot every database consistently, then add settings and a manifest. */
    private fun buildZip(out: File, settingsJson: String) {
        val dbVersions = mutableMapOf<String, Int>()
        ZipOutputStream(FileOutputStream(out).buffered()).use { zip ->
            for (db in databases) {
                val sdb = db.open() ?: continue
                sdb.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                sdb.beginTransaction() // EXCLUSIVE on Android: no writer runs while the file is copied.
                try {
                    dbVersions[db.fileName] = sdb.version
                    zip.putNextEntry(ZipEntry(db.fileName))
                    FileInputStream(db.file()).use { it.copyTo(zip) }
                    zip.closeEntry()
                } finally {
                    sdb.endTransaction()
                }
            }
            zip.putNextEntry(ZipEntry("settings.json"))
            zip.write(settingsJson.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            val manifest = buildJsonObject {
                put("format", JsonPrimitive(1))
                put("app", JsonPrimitive(BuildConfig.VERSION_NAME))
                put("createdAt", JsonPrimitive(System.currentTimeMillis()))
                put("databases", JsonObject(dbVersions.mapValues { JsonPrimitive(it.value) }))
            }
            zip.write(manifest.toString().toByteArray())
            zip.closeEntry()
        }
    }

    /** Decrypts [doc] and runs integrity_check on every database inside. Throws if anything is off. */
    private fun verify(doc: Uri, key: ByteArray) {
        val dir = File(ctx.cacheDir, "backup-verify").apply { deleteRecursively(); mkdirs() }
        try {
            val zip = File(dir, "plain.zip")
            ctx.contentResolver.openInputStream(doc)!!.use { input ->
                FileOutputStream(zip).use { BackupFormat.decrypt(input.buffered(), it) { key } }
            }
            val extracted = unzip(zip, dir)
            val dbs = extracted.filterKeys { it.endsWith(".db") }
            if (dbs.isEmpty() || "manifest.json" !in extracted) throw BackupException(BackupException.Kind.NOT_VERIFIED)
            dbs.values.forEach { if (!integrityOk(it)) throw BackupException(BackupException.Kind.NOT_VERIFIED) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun integrityOk(f: File): Boolean = runCatching {
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
        }
    }.getOrDefault(false)

    private fun unzip(zip: File, dir: File): Map<String, File> {
        val out = mutableMapOf<String, File>()
        ZipInputStream(FileInputStream(zip).buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                if (e.isDirectory || name.isBlank() || name.startsWith(".")) continue
                val f = File(dir, name)
                FileOutputStream(f).use { z.copyTo(it) }
                out[name] = f
            }
        }
        return out
    }

    /** Keep the newest [KEEP] verified files; drop leftovers from interrupted runs. */
    private fun rotate(folder: Uri) {
        cleanPartials(folder)
        val verified = children(folder).filter { it.name.startsWith("orbit-backup-") && it.name.endsWith(".orbitbak") }
            .sortedByDescending { it.name }
        verified.drop(KEEP).forEach { runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, it.uri) } }
    }

    private fun cleanPartials(folder: Uri) = runCatching {
        children(folder).filter { it.name.endsWith(".partial") }.forEach { DocumentsContract.deleteDocument(ctx.contentResolver, it.uri) }
    }

    data class Child(val name: String, val uri: Uri, val modified: Long)

    fun children(folder: Uri): List<Child> {
        val parentId = DocumentsContract.getTreeDocumentId(folder)
        val q = DocumentsContract.buildChildDocumentsUriUsingTree(folder, parentId)
        val list = mutableListOf<Child>()
        ctx.contentResolver.query(q, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { cur ->
            while (cur.moveToNext()) {
                list += Child(cur.getString(1), DocumentsContract.buildDocumentUriUsingTree(folder, cur.getString(0)), cur.getLong(2))
            }
        }
        return list
    }

    /** Backups in the folder, newest first (for the restore list). */
    suspend fun backupsInFolder(): List<Child> = withContext(Dispatchers.IO) {
        val f = current().folder ?: return@withContext emptyList()
        runCatching { children(f).filter { it.name.endsWith(".orbitbak") }.sortedByDescending { it.name } }.getOrDefault(emptyList())
    }

    private fun folderUsable(folder: Uri): Boolean = runCatching { children(folder); true }.getOrDefault(false)

    private fun folderDoc(folder: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

    private fun displayName(doc: Uri): String? = ctx.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    // ---------- Restore ----------

    sealed interface Opened {
        /** Decrypted and checked; [hasLocalData] = ask once and make a safety copy first. */
        class Ready(val dir: File, val hasLocalData: Boolean, val createdAt: Instant?, internal val key: StoredKey) : Opened
        data object NeedsPassphrase : Opened
        data object WrongPassphrase : Opened
        data object Damaged : Opened
        data object NotABackup : Opened
    }

    /** Step 1: decrypt [file] to the cache and check it. Uses the stored key when its salt matches. */
    suspend fun open(file: Uri, passphrase: CharArray?): Opened = withContext(Dispatchers.IO) {
        val header = try {
            ctx.contentResolver.openInputStream(file)!!.use { BackupFormat.readHeader(it) }
        } catch (_: Exception) { return@withContext Opened.NotABackup }
        val stored = loadKey()?.takeIf { it.salt.contentEquals(header.salt) && it.iterations == header.iterations }
        val key = when {
            passphrase != null -> BackupFormat.deriveKey(passphrase, header.salt, header.iterations)
            stored != null -> stored.key
            else -> return@withContext Opened.NeedsPassphrase
        }
        val dir = File(ctx.cacheDir, "backup-restore").apply { deleteRecursively(); mkdirs() }
        try {
            val zip = File(dir, "plain.zip")
            ctx.contentResolver.openInputStream(file)!!.use { input ->
                FileOutputStream(zip).use { BackupFormat.decrypt(input.buffered(), it) { key } }
            }
            val files = unzip(zip, dir); zip.delete()
            val manifest = files["manifest.json"]?.readText()?.let { Json.parseToJsonElement(it).jsonObject }
            if (manifest == null || files["orbit.db"] == null) { dir.deleteRecursively(); return@withContext Opened.Damaged }
            if (files.filterKeys { it.endsWith(".db") }.values.any { !integrityOk(it) }) { dir.deleteRecursively(); return@withContext Opened.Damaged }
            val created = manifest["createdAt"]?.jsonPrimitive?.long?.let(Instant::ofEpochMilli)
            Opened.Ready(dir, hasLocalData(), created, StoredKey(key, header.salt, header.iterations))
        } catch (e: BackupException) {
            dir.deleteRecursively()
            if (e.kind == BackupException.Kind.WRONG_KEY_OR_DAMAGED) Opened.WrongPassphrase else Opened.Damaged
        } catch (_: Exception) {
            dir.deleteRecursively(); Opened.Damaged
        }
    }

    private fun hasLocalData(): Boolean = runCatching {
        val db = c.db.openHelper.readableDatabase
        listOf("tasks", "dump_items", "xp_events", "mood_entries", "habit_checks", "notes", "commitments", "decisions").any { t ->
            db.query("SELECT EXISTS(SELECT 1 FROM $t)").use { it.moveToFirst() && it.getInt(0) == 1 }
        }
    }.getOrDefault(false)

    /**
     * Step 2: replace this phone's data with [ready]. When the app holds data, an encrypted safety
     * copy is written first (same passphrase as the backup being restored). Returns false if the
     * safety copy couldn't be made; nothing is replaced then. The caller restarts the app.
     */
    suspend fun restore(ready: Opened.Ready): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (ready.hasLocalData && !writeSafetyCopy(ready.key)) return@withContext false
            // Databases are swapped in by the next process start, before Room opens them
            // ([applyPendingRestore]); nothing reads a half-copied file.
            val pending = pendingDir(ctx).apply { deleteRecursively(); mkdirs() }
            val lines = mutableListOf<String>()
            for (db in databases) {
                val src = File(ready.dir, db.fileName)
                if (!src.exists()) continue
                src.copyTo(File(pending, db.fileName), overwrite = true)
                lines += db.fileName + "\t" + db.file().absolutePath
            }
            File(pending, MARKER).writeText(lines.joinToString("\n"))
            File(ready.dir, "settings.json").takeIf { it.exists() }?.readText()?.let { c.settings.importFromBackup(it) }
            // The key file and folder aren't part of a backup: this phone keeps its own.
            ready.dir.deleteRecursively()
            true
        }
    }

    private suspend fun writeSafetyCopy(k: StoredKey): Boolean = runCatching {
        val name = "orbit-safety-" + LocalDateTime.now().format(STAMP) + ".orbitbak"
        val folder = current().folder?.takeIf { folderUsable(it) }
        if (folder != null) {
            val doc = writeEncrypted(folder, "$name.partial", k)
            verify(doc, k.key)
            DocumentsContract.renameDocument(ctx.contentResolver, doc, name)
        } else {
            // No folder yet (restore during onboarding): keep it inside the app's no-backup files.
            val dir = File(ctx.noBackupFilesDir, "safety").apply { mkdirs() }
            val zip = File(ctx.cacheDir, "safety-plain.zip")
            try {
                buildZip(zip, c.settings.exportForBackup())
                FileOutputStream(File(dir, name)).use { out -> FileInputStream(zip).use { BackupFormat.encrypt(it.buffered(), out, k.key, k.salt, k.iterations) } }
            } finally { zip.delete() }
        }
        true
    }.getOrDefault(false)

    fun discard(opened: Opened) { if (opened is Opened.Ready) opened.dir.deleteRecursively() }

    // ---------- Key storage (Keystore-wrapped derived key) ----------

    private fun keyFile() = File(ctx.noBackupFilesDir, "backup_key.json")

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(WRAP_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(WRAP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build(),
        )
        return gen.generateKey()
    }

    private fun storeKey(key: ByteArray, salt: ByteArray, iterations: Int) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
        val wrapped = cipher.doFinal(key)
        val json = buildJsonObject {
            put("v", JsonPrimitive(1))
            put("iv", JsonPrimitive(b64(cipher.iv)))
            put("key", JsonPrimitive(b64(wrapped)))
            put("salt", JsonPrimitive(b64(salt)))
            put("iterations", JsonPrimitive(iterations))
        }
        val tmp = File(keyFile().path + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(keyFile())) { keyFile().delete(); tmp.renameTo(keyFile()) }
    }

    private fun loadKey(): StoredKey? = runCatching {
        val o = Json.parseToJsonElement(keyFile().readText()).jsonObject
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, unb64(o["iv"]!!.jsonPrimitive.content)))
        StoredKey(cipher.doFinal(unb64(o["key"]!!.jsonPrimitive.content)), unb64(o["salt"]!!.jsonPrimitive.content), o["iterations"]!!.jsonPrimitive.int)
    }.getOrNull()

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    companion object {
        const val LOCAL_AUTHORITY = "com.android.externalstorage.documents"
        const val KEEP = 4
        private const val MIME = "application/octet-stream"
        private const val WRAP_ALIAS = "orbit_backup_wrap"
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** Suggested start for the folder picker: Documents on the phone's own storage. */
        val SUGGESTED_FOLDER: Uri = DocumentsContract.buildDocumentUri(LOCAL_AUTHORITY, "primary:Documents")

        private const val MARKER = "restore.ready"
        private fun pendingDir(ctx: Context) = File(ctx.noBackupFilesDir, "restore-pending")

        /**
         * Called first thing in Application.onCreate, before any database is opened: moves staged
         * restore files into place. The marker is written last, so a half-staged restore is ignored.
         */
        fun applyPendingRestore(ctx: Context) {
            val dir = pendingDir(ctx)
            val marker = File(dir, MARKER)
            if (!marker.exists()) { if (dir.exists()) dir.deleteRecursively(); return }
            runCatching {
                marker.readLines().filter { it.contains('\t') }.forEach { line ->
                    val (name, path) = line.split('\t', limit = 2)
                    val src = File(dir, name)
                    val target = File(path)
                    if (!src.exists()) return@forEach
                    listOf("-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
                    target.parentFile?.mkdirs()
                    src.copyTo(target, overwrite = true)
                }
            }
            dir.deleteRecursively()
        }

        /** Restarts the app after a restore, so the staged databases are applied on a clean start. */
        fun restartApp(ctx: Context) {
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            // Called from the visible activity: the new task's activity outlives this process,
            // and the system starts a fresh process for it.
            ctx.startActivity(launch)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
