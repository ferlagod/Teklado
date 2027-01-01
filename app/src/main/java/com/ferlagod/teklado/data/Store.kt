// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.ContactsContract
import com.ferlagod.teklado.engine.Suggester
import com.ferlagod.teklado.engine.UserWords
import com.ferlagod.teklado.engine.low
import java.io.File
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.UUID
import android.net.Uri
import android.os.Handler
import android.os.Looper

data class Clip(val id: Long, val text: String?, val image: String?, val time: Long, val pinned: Boolean)

/**
 * Palabras aprendidas, atajos y portapapeles. Vive en noBackupFilesDir: nunca sale del dispositivo.
 * Tras la carga inicial, la base de datos solo se toca desde el hilo [io].
 */
class Store private constructor(private val app: Context) : UserWords {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val db: SQLiteDatabase = object : SQLiteOpenHelper(app, File(app.noBackupFilesDir, "teklado.db").path, null, 1) {
        // Lo borrado se sobrescribe en el archivo, no solo se marca como libre.
        override fun onConfigure(d: SQLiteDatabase) { d.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() } }
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE word(w TEXT PRIMARY KEY, form TEXT, n INTEGER, blocked INTEGER DEFAULT 0)")
            d.execSQL("CREATE TABLE pair(a TEXT, b TEXT, n INTEGER, PRIMARY KEY(a,b))")
            d.execSQL("CREATE TABLE shortcut(k TEXT PRIMARY KEY, v TEXT)")
            d.execSQL("CREATE TABLE clip(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT, image TEXT, time INTEGER, pinned INTEGER DEFAULT 0)")
        }
        override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) = Unit
    }.writableDatabase
    private val clipDir = File(app.noBackupFilesDir, "clips").apply { mkdirs() }
    private val shareDir = File(app.cacheDir, "shared_clips")
    /** Lo copiado y no fijado: solo en memoria, con identificadores negativos. Nunca llega al disco. Solo desde [io]. */
    private val recent = ArrayList<Clip>()
    private var nextId = -1L

    private class W(val form: String, var n: Int)
    private val lock = Any()
    private val words = TreeMap<String, W>()
    private val blocked = ConcurrentHashMap<String, String>()
    private val pairs = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val names = TreeMap<String, String>()
    val shortcuts = ConcurrentHashMap<String, String>()

    init { load(); io.execute { migrateClips(); expire() } }

    private fun load() {
        db.rawQuery("SELECT w,form,n,blocked FROM word", null).use {
            while (it.moveToNext()) if (it.getInt(3) == 1) blocked[it.getString(0)] = it.getString(1) else words[it.getString(0)] = W(it.getString(1), it.getInt(2))
        }
        db.rawQuery("SELECT a,b,n FROM pair", null).use {
            while (it.moveToNext()) pairs.getOrPut(it.getString(0)) { ConcurrentHashMap() }[it.getString(1)] = it.getInt(2)
        }
        db.rawQuery("SELECT k,v FROM shortcut", null).use { while (it.moveToNext()) shortcuts[it.getString(0)] = it.getString(1) }
    }

    override fun count(word: String): Int = synchronized(lock) {
        val k = word.low(); words[k]?.n ?: if (k in names) 2 else 0
    }

    override fun withPrefix(prefix: String): List<Pair<String, Int>> = synchronized(lock) {
        val end = prefix + '\uffff'
        words.subMap(prefix, end).entries.asSequence().filter { it.value.n > 1 }.map { it.value.form to it.value.n }
            .sortedByDescending { it.second }.take(6).toList() +
            names.subMap(prefix, end).values.take(3).map { it to 2 }
    }

    override fun followers(prev: String): Map<String, Int> = pairs[prev] ?: emptyMap()
    override fun isBlocked(word: String) = blocked.containsKey(word)

    fun learn(prev: String?, word: String) {
        if (word.length > 30 || word.any { it.isDigit() }) return
        val k = word.low(); val a = prev?.low() ?: Suggester.START
        val n = synchronized(lock) { words.getOrPut(k) { W(word, 0) }.let { ++it.n } }
        val m = pairs.getOrPut(a) { ConcurrentHashMap() }.merge(k, 1, Int::plus)!!
        blocked.remove(k)
        io.execute {
            db.execSQL("INSERT OR REPLACE INTO word(w,form,n,blocked) VALUES(?,?,?,0)", arrayOf<Any>(k, word, n))
            db.execSQL("INSERT OR REPLACE INTO pair(a,b,n) VALUES(?,?,?)", arrayOf<Any>(a, k, m))
        }
    }

    /** Corrige el aprendizaje cuando se deshace una palabra recién confirmada. */
    fun unlearn(word: String) {
        val k = word.low()
        val n = synchronized(lock) { words[k]?.let { it.n = maxOf(0, it.n - 1); it.n } } ?: return
        io.execute { db.execSQL("UPDATE word SET n=? WHERE w=?", arrayOf<Any>(n, k)) }
    }

    fun block(word: String) {
        val k = word.low(); synchronized(lock) { words.remove(k) }; blocked[k] = word
        io.execute { db.execSQL("INSERT OR REPLACE INTO word(w,form,n,blocked) VALUES(?,?,0,1)", arrayOf<Any>(k, word)) }
    }

    /** Olvida una palabra aprendida o desbloquea una bloqueada. */
    fun forget(word: String) {
        val k = word.low(); synchronized(lock) { words.remove(k) }; blocked.remove(k); pairs.remove(k); pairs.values.forEach { it.remove(k) }
        io.execute { db.delete("word", "w=?", arrayOf(k)); db.delete("pair", "a=? OR b=?", arrayOf(k, k)) }
    }

    fun learnedWords(): List<Backup.Word> = synchronized(lock) { words.values.filter { it.n > 0 }.map { Backup.Word(it.form, it.n) } }
    fun blockedWords(): List<String> = blocked.values.sorted()

    /** Añade lo de una copia a lo que ya hay; en lo repetido manda la cuenta más alta. */
    fun import(d: Backup.Data) {
        d.shortcuts.forEach { (k, v) -> setShortcut(k, v) }
        val w = synchronized(lock) { d.words.map { x -> val k = x.form.low(); blocked.remove(k); val e = words.getOrPut(k) { W(x.form, 0) }; e.n = maxOf(e.n, x.count); Triple(k, e.form, e.n) } }
        d.blocked.forEach { block(it) }
        val gone = d.blocked.map { it.low() }.toSet()
        io.execute {
            db.beginTransaction()
            try { w.forEach { (k, f, n) -> if (k !in gone) db.execSQL("INSERT OR REPLACE INTO word(w,form,n,blocked) VALUES(?,?,?,0)", arrayOf<Any>(k, f, n)) }; db.setTransactionSuccessful() } finally { db.endTransaction() }
        }
    }

    fun forgetAll() {
        synchronized(lock) { words.clear() }; pairs.clear(); blocked.clear()
        io.execute { db.execSQL("DELETE FROM word"); db.execSQL("DELETE FROM pair") }
    }

    fun setShortcut(k: String, v: String?) {
        val key = k.trim().low(); if (key.isEmpty()) return
        if (v == null) shortcuts.remove(key) else shortcuts[key] = v
        io.execute {
            if (v == null) db.delete("shortcut", "k=?", arrayOf(key))
            else db.execSQL("INSERT OR REPLACE INTO shortcut VALUES(?,?)", arrayOf<Any>(key, v))
        }
    }

    /** Nombres de la agenda: solo en memoria, se releen en cada arranque. */
    fun loadContacts(enabled: Boolean) {
        if (!enabled || app.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            synchronized(lock) { names.clear() }; return
        }
        io.execute {
            val m = HashMap<String, String>()
            app.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use {
                while (it.moveToNext()) it.getString(0)?.split(' ')?.forEach { p ->
                    if (p.length > 2 && p.all(Char::isLetter)) m[p.low()] = p
                }
            }
            synchronized(lock) { names.clear(); names.putAll(m) }
        }
    }

    // --- Portapapeles ---
    /** Lee el historial y lo entrega en el hilo principal. */
    fun clips(done: (List<Clip>) -> Unit) = io.execute {
        expire()
        val l = db.rawQuery("SELECT id,text,image,time,pinned FROM clip", null).use {
            buildList { while (it.moveToNext()) add(Clip(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3), it.getInt(4) == 1)) }
        } + recent
        val r = l.sortedWith(compareByDescending<Clip> { it.pinned }.thenByDescending { it.time })
        main.post { done(r) }
    }

    fun addText(text: String) = io.execute {
        val now = System.currentTimeMillis(); val v = ContentValues().apply { put("time", now) }
        if (db.update("clip", v, "text=?", arrayOf(text)) == 0) { recent.removeAll { it.text == text }; recent += Clip(nextId--, text, null, now, false) }
        expire()
    }

    /** Copia una imagen al almacén privado, si es de un tipo admitido y cabe. */
    fun addImage(uri: Uri) = io.execute {
        val ext = ClipRules.extension(runCatching { app.contentResolver.getType(uri) }.getOrNull()) ?: return@execute
        val f = File(clipDir, "${UUID.randomUUID()}.$ext")
        val ok = runCatching { app.contentResolver.openInputStream(uri)?.use { a -> f.outputStream().use { b -> ClipRules.copy(a, b) } } == true }.getOrDefault(false)
        if (!ok || f.length() == 0L) { f.delete(); return@execute }
        db.insert("clip", null, ContentValues().apply { put("image", f.name); put("time", System.currentTimeMillis()) })
        expire()
    }

    fun pinClip(c: Clip, pin: Boolean) = io.execute {
        val now = System.currentTimeMillis()
        if (c.text == null) db.update("clip", ContentValues().apply { put("pinned", if (pin) 1 else 0); put("time", now) }, "id=?", arrayOf("${c.id}"))
        else {
            remove(c)
            // Solo lo que se fija pasa al disco; al soltarlo vuelve a la memoria.
            if (pin) db.insert("clip", null, ContentValues().apply { put("text", c.text); put("time", now); put("pinned", 1) }) else recent += Clip(nextId--, c.text, null, now, false)
        }
    }

    fun deleteClip(c: Clip) = io.execute { remove(c) }
    private fun remove(c: Clip) { if (c.id < 0) recent.removeAll { it.id == c.id } else purge("id=?", "${c.id}") }
    fun clearClips(pinnedToo: Boolean = false) = io.execute { recent.clear(); if (pinnedToo) purge("1=1") else purge("pinned=0") }

    /** Caduca lo no fijado y las copias temporales. Se llama al abrir y cerrar el teclado, además de al usar el portapapeles. */
    fun sweep() = io.execute { expire() }
    private fun expire() {
        val old = System.currentTimeMillis() - KEEP_MS
        recent.removeAll { it.time < old }; while (recent.size > MAX_CLIPS) recent.removeAt(0)
        // El texto sin fijar que dejaran versiones anteriores no debe seguir en el disco.
        purge("pinned=0 AND (text IS NOT NULL OR time<? OR id NOT IN (SELECT id FROM clip ORDER BY time DESC LIMIT $MAX_CLIPS))", "$old")
        shareDir.listFiles()?.forEach { if (it.lastModified() < System.currentTimeMillis() - SHARE_MS) it.delete() }
    }

    private fun purge(where: String, vararg args: String) {
        db.rawQuery("SELECT image FROM clip WHERE image IS NOT NULL AND $where", args).use { while (it.moveToNext()) clipFile(it.getString(0))?.delete() }
        db.delete("clip", where, args)
    }

    /** Archivo de una imagen guardada, solo si está de verdad dentro de la carpeta de clips. */
    fun clipFile(name: String): File? = ClipRules.safeFile(clipDir, name)

    /** Copia temporal de una imagen para entregarla a otra app; se borra a los diez minutos. */
    fun share(name: String, done: (File?) -> Unit) = io.execute {
        val f = clipFile(name)?.takeIf { it.isFile }?.let { src -> runCatching { shareDir.mkdirs(); File(shareDir, "${UUID.randomUUID()}.${src.extension}").also { src.copyTo(it) } }.getOrNull() }
        main.post { done(f) }
    }

    /** Antes las imágenes estaban en filesDir. */
    private fun migrateClips() {
        val old = File(app.filesDir, "clips"); if (!old.isDirectory) return
        old.listFiles()?.forEach { f -> val to = clipFile(f.name); if (to == null || !f.renameTo(to)) f.delete() }
        old.delete()
    }

    companion object {
        /** Lo no fijado caduca en una hora. */
        private const val KEEP_MS = 3_600_000L
        private const val SHARE_MS = 600_000L
        private const val MAX_CLIPS = 40
        @Volatile private var inst: Store? = null
        fun get(c: Context): Store = inst ?: synchronized(this) { inst ?: Store(c.applicationContext).also { inst = it } }
    }
}
