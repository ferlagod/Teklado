// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.content.Context
import android.content.SharedPreferences
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ferlagod.teklado.R
import com.ferlagod.teklado.data.Backup
import com.ferlagod.teklado.data.Prefs
import com.ferlagod.teklado.data.Store
import com.ferlagod.teklado.engine.Languages
import com.ferlagod.teklado.engine.Status
import com.ferlagod.teklado.ime.Tool
import com.ferlagod.teklado.keyboard.KbTheme
import com.ferlagod.teklado.keyboard.Layouts
import com.ferlagod.teklado.ui.theme.TekladoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class SettingsActivity : ComponentActivity() {
    private var page by mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) { val b = savedInstanceState; super.onCreate(b); enableEdgeToEdge(); page = validPage(b?.getString("page") ?: intent.getStringExtra("page")); setContent { TekladoTheme { App(page) { page = it } } } }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); page = validPage(intent.getStringExtra("page")) }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("page", page); super.onSaveInstanceState(outState) }
}

private class Page(val id: String, val title: Int, val sub: Int, val icon: Int)
private val PAGES = listOf(
    Page("langs", R.string.p_langs, R.string.p_langs_sub, R.drawable.ic_globe),
    Page("typing", R.string.p_typing, R.string.p_typing_sub, R.drawable.ic_keyboard),
    Page("theme", R.string.p_theme, R.string.p_theme_sub, R.drawable.ic_palette),
    Page("layout", R.string.p_layout, R.string.p_layout_sub, R.drawable.ic_height),
    Page("feel", R.string.p_feel, R.string.p_feel_sub, R.drawable.ic_tools),
    Page("toolbar", R.string.p_toolbar, R.string.p_toolbar_sub, R.drawable.ic_drag),
    Page("dict", R.string.p_dict, R.string.p_dict_sub, R.drawable.ic_edit),
    Page("mic", R.string.p_mic, R.string.p_mic_sub, R.drawable.ic_mic),
    Page("privacy", R.string.p_privacy, R.string.p_privacy_sub, R.drawable.ic_incognito),
    Page("about", R.string.p_about, R.string.p_about_sub, R.drawable.ic_objects),
)
/** La actividad es pública: una página desconocida lleva al inicio. */
internal fun validPage(s: String?): String? = s?.takeIf { x -> PAGES.any { it.id == x } }

@Composable private fun t(id: Int, vararg a: Any) = stringResource(id, *a)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(page: String?, go: (String?) -> Unit) {
    val c = LocalContext.current; val p = remember { Prefs(c) }; val store = remember { Store.get(c) }
    BackHandler(page != null) { go(null) }
    BoxWithConstraints {
        val two = maxWidth >= 840.dp; val shown = page ?: if (two) "langs" else null
        Scaffold(topBar = {
            TopAppBar(title = { Text(PAGES.firstOrNull { it.id == shown }?.let { t(it.title) } ?: "Teklado") }, navigationIcon = { if (page != null && !two) IconButton({ go(null) }) { Icon(painterResource(R.drawable.ic_prev), t(R.string.back)) } })
        }) { pad ->
            Row(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
                if (two) Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) { Home(shown, false, go) }
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    key(shown) {
                        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                            when (shown) {
                                null -> Home(null, true, go); "langs" -> Langs(p); "typing" -> Typing(p); "theme" -> Themes(p); "layout" -> LayoutPage(p); "feel" -> Feel(p)
                                "toolbar" -> Toolbar(p); "dict" -> Dict(p, store); "mic" -> Mic(p); "privacy" -> Privacy(p, store); "about" -> About()
                            }
                        }
                        if (shown != null && shown != "dict" && shown != "about") Try()
                    }
                }
            }
        }
    }
}

@Composable
private fun Try() { var v by remember { mutableStateOf("") }; OutlinedTextField(v, { v = it }, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp, 8.dp), placeholder = { Text(t(R.string.try_it)) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences)) }

/** Cambia cada vez que se guarda un ajuste, también desde el propio teclado. */
@Composable
private fun changes(p: Prefs): Int {
    var n by remember { mutableIntStateOf(0) }
    DisposableEffect(p) { val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> n++ }; p.sp.registerOnSharedPreferenceChangeListener(l); onDispose { p.sp.unregisterOnSharedPreferenceChangeListener(l) } }
    return n
}

@Composable
private fun Home(selected: String?, tryField: Boolean, go: (String?) -> Unit) {
    val c = LocalContext.current; val imm = remember { c.getSystemService(InputMethodManager::class.java) }
    var on by remember { mutableStateOf(false) }; var sel by remember { mutableStateOf(false) }
    fun check() { on = imm.enabledInputMethodList.any { it.packageName == c.packageName }; sel = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(c.packageName + "/") == true }
    LifecycleResumeEffect(Unit) { check(); onPauseOrDispose { } }
    // El selector de teclado no avisa al cerrarse: se comprueba hasta que Teklado queda elegido, y se para.
    LaunchedEffect(sel) { while (!sel) { delay(700); check() } }
    if (!sel) Card(Modifier.padding(16.dp).fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t(if (on) R.string.step2 else R.string.step1), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(t(if (on) R.string.step2_sub else R.string.step1_sub))
            Button({ if (on) imm.showInputMethodPicker() else c.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }) { Text(t(if (on) R.string.step2_go else R.string.step1_go)) }
        }
    } else if (tryField) Try()
    PAGES.forEach { g ->
        ListItem({ Text(t(g.title)) }, Modifier.clickable { go(g.id) }, supportingContent = { Text(t(g.sub)) }, leadingContent = { Icon(painterResource(g.icon), null) },
            colors = if (g.id == selected) ListItemDefaults.colors(MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors())
    }
}

@Composable
private fun Toggle(title: String, sub: String? = null, get: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    var v by remember(get) { mutableStateOf(get) }; val f = { x: Boolean -> v = x; set(x) }
    ListItem({ Text(title) }, Modifier.clickable(enabled) { f(!v) }, supportingContent = sub?.let { { Text(it) } }, trailingContent = { Switch(v, f, enabled = enabled) })
}

@Composable
private fun Level(title: String, get: Int, range: IntRange, zero: String? = null, unit: String = "%", set: (Int) -> Unit) {
    var v by remember(get) { mutableFloatStateOf(get.toFloat()) }
    Column(Modifier.padding(16.dp, 8.dp)) {
        Row { Text(title, Modifier.weight(1f)); Text(if (zero != null && v.roundToInt() == 0) zero else "${v.roundToInt()} $unit") }
        Slider(v, { v = it }, valueRange = range.first.toFloat()..range.last.toFloat(), onValueChangeFinished = { set(v.roundToInt()) })
    }
}

@Composable
private fun Choice(names: List<String>, selected: Int, set: (Int) -> Unit) = names.forEachIndexed { i, s -> ListItem({ Text(s) }, Modifier.clickable { set(i) }, leadingContent = { RadioButton(selected == i, null) }) }

@Composable private fun Head(s: String) = Text(s, Modifier.padding(16.dp, 18.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
@Composable private fun Note(s: String) = Text(s, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Langs(p: Prefs) {
    var l by remember { mutableStateOf(p.languages) }; val ui = Locale.forLanguageTag(t(R.string.ui_lang))
    Toggle(t(R.string.multi), t(R.string.multi_sub), p.multilingual) { p.multilingual = it }
    Note(t(R.string.multi_note))
    Status.entries.forEach { st ->
        Head(t(when (st) { Status.EU -> R.string.st_eu; Status.STATE -> R.string.st_state; Status.REGION -> R.string.st_region }))
        Languages.ALL.filter { it.status == st }.forEach { g ->
            Toggle(g.name, g.locale.getDisplayLanguage(ui).replaceFirstChar { it.uppercase() }, g.code in l, l != listOf(g.code)) { l = if (it) l + g.code else l - g.code; p.languages = l }
        }
    }
}

@Composable
private fun Typing(p: Prefs) {
    val c = LocalContext.current; var contacts by remember { mutableStateOf(p.contacts) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contacts = it; p.contacts = it }
    Toggle(t(R.string.glide), t(R.string.glide_sub), p.glide) { p.glide = it }
    Toggle(t(R.string.autocorrect), t(R.string.autocorrect_sub), p.autocorrect) { p.autocorrect = it }
    Toggle(t(R.string.suggestions), get = p.suggestions) { p.suggestions = it }
    Toggle(t(R.string.emoji_sugg), t(R.string.emoji_sugg_sub), p.emojiSuggestions) { p.emojiSuggestions = it }
    Toggle(t(R.string.hitbox), t(R.string.hitbox_sub), p.dynamicHitbox) { p.dynamicHitbox = it }
    Toggle(t(R.string.learn), t(R.string.learn_sub), p.learn) { p.learn = it }
    Toggle(t(R.string.contacts), t(R.string.contacts_sub), contacts) { v ->
        if (v && c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.READ_CONTACTS) else { contacts = v; p.contacts = v }
    }
    Toggle(t(R.string.autocaps), get = p.autocaps) { p.autocaps = it }
    Toggle(t(R.string.double_space), get = p.doubleSpace) { p.doubleSpace = it }
    ListItem({ Text(t(R.string.system_spell)) }, Modifier.clickable { runCatching { c.startActivity(Intent().setClassName("com.android.settings", "com.android.settings.Settings\$SpellCheckersSettingsActivity")) }.onFailure { c.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } },
        supportingContent = { Text(t(R.string.system_spell_sub)) })
}

/** Abre una foto reducida y con la orientación correcta. */
private fun photo(c: Context, u: Uri): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(max(1, max(i.size.width, i.size.height) / 1600)) }
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; c.contentResolver.openInputStream(u).use { BitmapFactory.decodeStream(it, null, o) }
    o.inSampleSize = max(1, max(o.outWidth, o.outHeight) / 1600); o.inJustDecodeBounds = false
    val b = c.contentResolver.openInputStream(u).use { BitmapFactory.decodeStream(it, null, o) }!!
    val turn = when (c.contentResolver.openInputStream(u)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) { ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> return b }
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
}

private val THEME_NAMES = mapOf("indigo" to R.string.c_indigo, "azul" to R.string.c_blue, "verde" to R.string.c_green, "turquesa" to R.string.c_teal, "rojo" to R.string.c_red, "naranja" to R.string.c_orange, "rosa" to R.string.c_pink, "violeta" to R.string.c_violet, "gris" to R.string.c_grey,
    "amanecer" to R.string.c_dawn, "oceano" to R.string.c_ocean, "aurora" to R.string.c_aurora, "bosque" to R.string.c_forest, "noche" to R.string.c_night)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Themes(p: Prefs) {
    val c = LocalContext.current; var cur by remember { mutableStateOf(p.theme) }; val scope = rememberCoroutineScope()
    fun set(x: String) { cur = x; p.theme = x }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { try { val b = photo(c, u); KbTheme.photoFile(c).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false } }
            if (ok) { p.photoVersion++; set("photo") } else Toast.makeText(c, R.string.photo_failed, Toast.LENGTH_SHORT).show()
        }
    }
    @Composable fun Tile(id: String, name: String, b: Brush) = Column(Modifier.width(92.dp).clip(RoundedCornerShape(12.dp)).clickable { set(id) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(b).border(if (cur == id) 3.dp else 1.dp, if (cur == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)))
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
    @Composable fun Group(f: @Composable () -> Unit) = FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { f() }
    Head(t(R.string.th_basic)); Group {
        Tile("auto", t(R.string.th_auto), Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)))
        Tile("light", t(R.string.th_light), Brush.linearGradient(listOf(Color(0xFFE9EBF2), Color.White))); Tile("dark", t(R.string.th_dark), Brush.linearGradient(listOf(Color(0xFF202124), Color(0xFF4A4C50)))); Tile("black", t(R.string.th_black), Brush.linearGradient(listOf(Color.Black, Color(0xFF1C1C1E))))
    }
    Head(t(R.string.th_colors)); Group { KbTheme.SOLID.forEach { (k, v) -> Tile(k, t(THEME_NAMES.getValue(k)), Brush.linearGradient(listOf(Color(v), Color(v)))) } }
    Head(t(R.string.th_gradients)); Group { KbTheme.GRADIENTS.forEach { (k, v) -> Tile(k, t(THEME_NAMES.getValue(k)), Brush.linearGradient(v.map { Color(it) })) } }
    Head(t(R.string.th_photo)); Button({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.padding(16.dp, 4.dp)) { Text(t(R.string.th_pick)) }
    if (cur == "photo") Level(t(R.string.th_dim), p.photoDim, 0..80) { p.photoDim = it }
    Toggle(t(R.string.th_borders), get = p.keyBorders) { p.keyBorders = it }
}

@Composable
private fun LayoutPage(p: Prefs) {
    val rev = changes(p)
    Level(t(R.string.height_port), remember(rev) { p.heightPct }, 70..140) { p.heightPct = it }
    Level(t(R.string.height_land), remember(rev) { p.heightPctLand }, 70..140) { p.heightPctLand = it }
    Level(t(R.string.bottom_pad), p.bottomPadDp, 0..32, t(R.string.no), "dp") { p.bottomPadDp = it }
    Toggle(t(R.string.number_row), get = p.numberRow) { p.numberRow = it }
    Toggle(t(R.string.symbol_hints), t(R.string.symbol_hints_sub), p.symbolHints) { p.symbolHints = it }
    Toggle(t(R.string.programmer), t(R.string.programmer_sub), p.programmerRow) { p.programmerRow = it }
    Head(t(R.string.mode))
    val m = remember(rev) { if (p.floating) 3 else p.oneHand }
    Choice(listOf(t(R.string.m_full), t(R.string.m_left), t(R.string.m_right), t(R.string.tool_floating)), m) { i -> p.floating = i == 3; p.oneHand = if (i == 3) 0 else i }
    Toggle(t(R.string.split), t(R.string.split_sub), remember(rev) { p.split }) { p.split = it }
    Toggle(t(R.string.hard_kb), t(R.string.hard_kb_sub), p.compactHardKb) { p.compactHardKb = it }
    if (p.languages.any { Layouts.hasVariants(Languages.of(it)) }) {
        Head(t(R.string.variant)); Note(t(R.string.variant_sub)); val v = listOf("std", "colemak", "dvorak")
        Choice(listOf("QWERTY", "Colemak", "Dvorak"), remember(rev) { v.indexOf(p.variant) }) { p.variant = v[it] }
    }
}

@Composable
private fun Feel(p: Prefs) {
    val no = t(R.string.no)
    Level(t(R.string.vibration), p.haptic, 0..100, no) { p.haptic = it }
    var h by remember { mutableIntStateOf(p.hapticStyle) }; Choice(listOf(t(R.string.hap_normal), t(R.string.hap_soft), t(R.string.hap_firm)), h) { h = it; p.hapticStyle = it }
    Level(t(R.string.sound), p.sound, 0..100, no) { p.sound = it }
    Toggle(t(R.string.key_preview), get = p.preview) { p.preview = it }
    Head(t(R.string.gestures))
    Level(t(R.string.long_press), p.longPressMs, 150..500, unit = "ms") { p.longPressMs = it }
    Level(t(R.string.cursor_speed), p.cursorSensitivity, 50..200) { p.cursorSensitivity = it }
    Level(t(R.string.delete_speed), p.deleteSwipeSensitivity, 50..200) { p.deleteSwipeSensitivity = it }
}

@Composable
private fun Toolbar(p: Prefs) {
    var l by remember { mutableStateOf(p.toolbar) }; fun set(x: List<String>) { l = x; p.toolbar = x }
    Head(t(R.string.tb_in)); l.mapNotNull(Tool::of).forEachIndexed { i, k -> val name = t(k.title)
        ListItem({ Text(name) }, leadingContent = { Icon(painterResource(k.icon), null) }, trailingContent = { Row {
            IconButton({ set(l.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Icon(painterResource(R.drawable.ic_up), t(R.string.tb_up, name)) }
            IconButton({ set(l.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < l.size - 1) { Icon(painterResource(R.drawable.ic_down), t(R.string.tb_down, name)) }
            IconButton({ set(l - k.id) }) { Icon(painterResource(R.drawable.ic_close), t(R.string.tb_remove, name)) }
        } })
    }
    Head(t(R.string.tb_more)); Tool.entries.filter { it.id !in l }.forEach { k -> ListItem({ Text(t(k.title)) }, Modifier.clickable { set(l + k.id) }, leadingContent = { Icon(painterResource(k.icon), null) }, trailingContent = { Text(t(R.string.add), color = MaterialTheme.colorScheme.primary) }) }
    Note(t(R.string.tb_note))
}

@Composable
private fun Dict(p: Prefs, s: Store) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var rev by remember { mutableIntStateOf(0) }
    val l = remember(rev) { s.shortcuts.toSortedMap().toList() }; var k by remember { mutableStateOf("") }; var v by remember { mutableStateOf("") }
    Head(t(R.string.shortcuts))
    Column(Modifier.padding(16.dp, 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(k, { k = it.filterNot(Char::isWhitespace) }, Modifier.fillMaxWidth(), label = { Text(t(R.string.sc_key)) }, placeholder = { Text(t(R.string.sc_example)) }, singleLine = true)
        OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), label = { Text(t(R.string.sc_value)) }, minLines = 2)
        Button({ s.setShortcut(k, v); k = ""; v = ""; rev++ }, enabled = k.isNotBlank() && v.isNotBlank()) { Text(t(R.string.save)) }
    }
    Note(t(R.string.sc_vars))
    Toggle(t(R.string.sc_auto), t(R.string.sc_auto_sub), p.shortcutAutoExpand) { p.shortcutAutoExpand = it }
    @Composable fun Row(a: String, b: String?, f: () -> Unit) = ListItem({ Text(a) }, supportingContent = b?.let { { Text(it) } }, trailingContent = { IconButton({ f(); rev++ }) { Icon(painterResource(R.drawable.ic_delete), t(R.string.remove_it, a)) } })
    l.forEach { (a, b) -> Row(a, b) { s.setShortcut(a, null) } }

    val words = remember(rev) { s.learnedWords().sortedWith(compareByDescending<Backup.Word> { it.count }.thenBy { it.form }) }; val blocked = remember(rev) { s.blockedWords() }; var q by remember { mutableStateOf("") }
    Head(t(R.string.learned, words.size))
    if (words.isEmpty()) Note(t(R.string.learned_none)) else {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), label = { Text(t(R.string.search)) }, singleLine = true)
        val hits = words.filter { q.isBlank() || it.form.contains(q.trim(), true) }
        hits.take(MAX_ROWS).forEach { w -> Row(w.form, t(R.string.times, w.count)) { s.forget(w.form) } }
        if (hits.size > MAX_ROWS) Note(t(R.string.more_words, hits.size - MAX_ROWS))
    }
    if (blocked.isNotEmpty()) { Head(t(R.string.blocked)); blocked.take(MAX_ROWS).forEach { w -> Row(w, null) { s.forget(w) } } }

    Head(t(R.string.backup)); Note(t(R.string.backup_note))
    fun say(id: Int) = Toast.makeText(c, id, Toast.LENGTH_LONG).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) scope.launch { say(if (withContext(Dispatchers.IO) { runCatching { c.contentResolver.openOutputStream(u, "wt")!!.use { it.write(Backup.encode(Backup.Data(p.export(), s.shortcuts.toMap(), s.learnedWords(), s.blockedWords())).toByteArray()) } }.isSuccess }) R.string.backup_saved else R.string.backup_failed) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val d = withContext(Dispatchers.IO) { runCatching { c.contentResolver.openInputStream(u)!!.use { i -> val b = java.io.ByteArrayOutputStream(); if (!com.ferlagod.teklado.data.ClipRules.copy(i, b, Backup.MAX_BYTES.toLong())) throw Backup.Invalid("size"); Backup.decode(b.toString("UTF-8")) } }.getOrNull() }
            if (d == null) say(R.string.backup_bad) else { p.import(d.prefs); s.import(d); rev++; say(R.string.backup_loaded) }
        }
    }
    Row(Modifier.padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ save.launch("teklado.json") }) { Text(t(R.string.export)) }; OutlinedButton({ open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(t(R.string.import_)) }
    }
}
private const val MAX_ROWS = 150

@Composable
private fun Mic(p: Prefs) {
    val c = LocalContext.current; var ok by remember { mutableStateOf(c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }
    Note(t(if (ok) R.string.mic_ok else R.string.mic_need))
    if (!ok) Button({ ask.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.padding(horizontal = 16.dp)) { Text(t(R.string.mic_allow)) }
    Toggle(t(R.string.spoken), t(R.string.spoken_sub), p.spokenPunctuation) { p.spokenPunctuation = it }
}

@Composable
private fun Privacy(p: Prefs, s: Store) {
    val c = LocalContext.current; var ask by remember { mutableStateOf(false) }; var pins by remember { mutableIntStateOf(0) }; var clip by remember { mutableStateOf(p.clipboard) }
    Note(t(R.string.priv_note))
    Toggle(t(R.string.incognito), t(R.string.incognito_sub), p.incognito) { p.incognito = it }
    Note(t(R.string.incognito_note))
    Toggle(t(R.string.clip_history), t(R.string.clip_history_sub), clip) { v ->
        clip = v; p.clipboard = v
        // Apagarlo borra lo no fijado en el acto; por lo fijado se pregunta.
        if (!v) { s.clearClips(); s.clips { pins = it.size } }
    }
    OutlinedButton({ ask = true }, Modifier.padding(16.dp)) { Text(t(R.string.forget_all)) }
    if (ask) AlertDialog({ ask = false }, { TextButton({ s.forgetAll(); ask = false; Toast.makeText(c, R.string.forgotten, Toast.LENGTH_SHORT).show() }) { Text(t(R.string.erase)) } }, dismissButton = { TextButton({ ask = false }) { Text(t(R.string.cancel)) } },
        title = { Text(t(R.string.forget_q)) }, text = { Text(t(R.string.forget_text)) })
    if (pins > 0) AlertDialog({ pins = 0 }, { TextButton({ s.clearClips(true); pins = 0 }) { Text(t(R.string.erase)) } }, dismissButton = { TextButton({ pins = 0 }) { Text(t(R.string.keep)) } },
        title = { Text(t(R.string.pins_q)) }, text = { Text(t(R.string.pins_text, pins)) })
}

@Composable
private fun About() = Column {
    val c = LocalContext.current; var full by remember { mutableStateOf(false) }
    Head("Teklado")
    Note(t(R.string.copyright))
    TextButton({ full = !full }, Modifier.padding(horizontal = 8.dp)) { Text(t(if (full) R.string.gpl_hide else R.string.gpl_show)) }
    if (full) Note(remember { c.resources.openRawResource(R.raw.gpl3).bufferedReader().use { it.readText() } })
    Head(t(R.string.third))
    val names = androidx.compose.ui.res.stringArrayResource(R.array.third_names); val texts = androidx.compose.ui.res.stringArrayResource(R.array.third_texts)
    names.zip(texts).forEach { (a, b) -> ListItem({ Text(a) }, supportingContent = { Text(b) }) }
}
