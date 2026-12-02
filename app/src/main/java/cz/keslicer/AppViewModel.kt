package cz.keslicer

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cz.keslicer.engine.NativeSlicer
import cz.keslicer.gcode.Toolpaths
import cz.keslicer.profile.Material
import cz.keslicer.render.BedSpec
import cz.keslicer.ui.theme.ThemeMode
import cz.keslicer.profile.PrinterProfile
import cz.keslicer.profile.PrinterRepository
import cz.keslicer.profile.PrintSettings
import cz.keslicer.profile.RecentProject
import cz.keslicer.profile.SettingsStore
import cz.keslicer.profile.buildIni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

enum class Screen { Home, Printers, Prepare, Settings, Slicing, Preview, Export }

data class ModelInfo(
    val name: String,
    val path: String,
    val objects: Int,
    val triangles: Long,
    val sizeX: Double, val sizeY: Double, val sizeZ: Double,
    val fits: Boolean,
)

data class Transform(val scalePercent: Double = 100.0, val rotX: Double = 0.0, val rotY: Double = 0.0, val rotZ: Double = 0.0)

data class SliceResult(
    val gcode: File,
    val printTimeSeconds: Double,
    val printTime: String,
    val filamentMm: Double,
    val filamentGrams: Double,
    val layers: Int,
    val warnings: List<String>,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    val printerRepo = PrinterRepository(app)
    private val modelsDir = File(app.filesDir, "models").apply { mkdirs() }
    private val gcodeDir = File(app.filesDir, "gcode").apply { mkdirs() }

    var screen by mutableStateOf(Screen.Home)
    private val savedSettings = store.load()
    var printer by mutableStateOf(printerRepo.byId(savedSettings?.printerId))
        private set
    var settings by mutableStateOf(savedSettings ?: PrintSettings().withPrinter(printer))
        private set
    var recent by mutableStateOf(store.recent())
        private set

    var model by mutableStateOf<ModelInfo?>(null)
        private set
    var mesh by mutableStateOf<FloatArray?>(null)
        private set
    var meshVersion by mutableIntStateOf(0)
        private set
    var transform by mutableStateOf(Transform())
        private set

    var busy by mutableStateOf<String?>(null)
        private set
    var sliceProgress by mutableIntStateOf(0)
        private set
    var sliceStatus by mutableStateOf("")
        private set
    var result by mutableStateOf<SliceResult?>(null)
        private set
    var toolpaths by mutableStateOf<Toolpaths?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var themeMode by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == store.loadTheme() } ?: ThemeMode.Dark)
        private set

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        store.saveTheme(mode.name)
    }

    val engineAvailable = NativeSlicer.available
    val engineError = NativeSlicer.loadError
    val engineVersion: String = if (NativeSlicer.available) runCatching { NativeSlicer.nativeVersion() }.getOrDefault("") else ""

    private var sliceJob: Job? = null

    init {
        if (engineAvailable) {
            val res = File(app.filesDir, "resources").apply { mkdirs() }
            NativeSlicer.nativeInit(app.filesDir.absolutePath, app.cacheDir.absolutePath, res.absolutePath)
            applyBed(printer)
        }
        if (settings.printerId != printer.id) {
            settings = settings.withPrinter(printer)
            store.save(settings)
        }
    }

    private fun applyBed(p: PrinterProfile) {
        NativeSlicer.nativeSetBed(p.bedMinX, p.bedMinY, p.bedMaxX, p.bedMaxY, p.maxHeight)
    }

    fun toast(msg: String) { message = msg }

    // ---- settings -----------------------------------------------------------------------------

    fun updateSettings(change: (PrintSettings) -> PrintSettings) {
        val n = change(settings)
        if (n == settings) return
        settings = n
        store.save(n)
        invalidateResult()
    }

    private val bedCache = HashMap<String, BedSpec>()

    /** Bed of the selected printer for the 3D view (model + texture from the vendor profile). */
    fun bedSpec(p: PrinterProfile = printer): BedSpec = bedCache.getOrPut(p.id) {
        BedSpec(
            p.bedMinX.toFloat(), p.bedMinY.toFloat(), p.bedMaxX.toFloat(), p.bedMaxY.toFloat(),
            printerRepo.loadBedMesh(p), printerRepo.loadBitmap(p.bedTexture), p.bedTextureRect,
        )
    }

    fun selectMaterial(m: Material) = updateSettings { it.withMaterial(m, printer) }

    fun selectPrinter(p: PrinterProfile) {
        if (p.id != printer.id) {
            printer = p
            updateSettings { it.withPrinter(p) }
            if (engineAvailable) {
                applyBed(p)
                // re-centre the loaded model on the new bed
                if (model != null) applyTransform(transform)
            }
            message = "Vybraná tiskárna: ${p.name}"
        }
        screen = if (model != null) Screen.Prepare else Screen.Home
    }

    private fun invalidateResult() {
        result = null
        toolpaths = null
    }

    // ---- model --------------------------------------------------------------------------------

    fun importUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            busy = "Načítám model…"
            try {
                val file = withContext(Dispatchers.IO) {
                    val name = queryName(uri) ?: "model.stl"
                    val safe = safeFileName(name)
                    val dest = uniqueFile(modelsDir, safe)
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { input.copyTo(it) }
                    } ?: error("Soubor nelze otevřít")
                    dest
                }
                openModelFile(file, name = file.name)
            } catch (e: Exception) {
                message = "Import selhal: ${e.message}"
            } finally {
                busy = null
            }
        }
    }

    fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null) importUri(uri)
    }

    fun openRecent(p: RecentProject) {
        viewModelScope.launch { openModelFile(File(p.path), p.name) }
    }

    fun removeRecent(p: RecentProject) {
        store.removeRecent(p.path)
        File(p.path).delete()
        recent = store.recent()
    }

    private suspend fun openModelFile(file: File, name: String) {
        if (!engineAvailable) {
            message = "Slicovací jádro není v této sestavě k dispozici."
            return
        }
        busy = "Načítám model…"
        try {
            val json = withContext(Dispatchers.Default) { JSONObject(NativeSlicer.nativeLoadModel(file.absolutePath)) }
            if (!json.optBoolean("ok")) {
                message = "Model nelze načíst: ${json.optString("error")}"
                return
            }
            transform = Transform()
            model = parseInfo(json, name, file.absolutePath)
            refreshMesh()
            invalidateResult()
            store.addRecent(RecentProject(name, file.absolutePath, System.currentTimeMillis(), describe(model!!)))
            recent = store.recent()
            screen = Screen.Prepare
        } finally {
            busy = null
        }
    }

    fun applyTransform(t: Transform) {
        if (model == null || !engineAvailable) return
        transform = t
        viewModelScope.launch {
            val json = withContext(Dispatchers.Default) {
                JSONObject(NativeSlicer.nativeSetTransform(t.scalePercent / 100.0, t.rotX, t.rotY, t.rotZ))
            }
            if (json.optBoolean("ok")) {
                model = model?.let { parseInfo(json, it.name, it.path) }
                refreshMesh()
                invalidateResult()
            } else message = json.optString("error")
        }
    }

    private suspend fun refreshMesh() {
        mesh = withContext(Dispatchers.Default) { NativeSlicer.nativeGetMesh() }
        meshVersion++
    }

    // ---- slicing ------------------------------------------------------------------------------

    fun slice() {
        val m = model ?: run { message = "Nejdřív importuj model."; return }
        if (!engineAvailable) { message = "Slicovací jádro není k dispozici."; return }
        if (!m.fits) message = "Pozor: model přesahuje tiskovou plochu ${printer.sizeLabel}."
        sliceJob?.cancel()
        screen = Screen.Slicing
        sliceProgress = 0
        sliceStatus = "Příprava"
        val ctx = getApplication<Application>()
        sliceJob = viewModelScope.launch {
            val ini = File(ctx.cacheDir, "profile.ini")
            val base = safeBaseName(m.name)
            val out = File(gcodeDir, "${base}_${settings.material.label}_${"%.2f".format(java.util.Locale.US, settings.layerHeight)}mm.gcode")
            withContext(Dispatchers.IO) { ini.writeText(buildIni(settings, printer)) }

            val poller = launch {
                while (isActive) {
                    sliceProgress = NativeSlicer.nativeGetProgress()
                    sliceStatus = NativeSlicer.nativeGetStatus()
                    delay(150)
                }
            }
            val json = withContext(Dispatchers.Default) {
                JSONObject(NativeSlicer.nativeSlice(ini.absolutePath, out.absolutePath))
            }
            poller.cancel()

            if (!json.optBoolean("ok")) {
                if (!json.optBoolean("canceled")) message = "Slicování selhalo: ${json.optString("error")}"
                screen = Screen.Prepare
                return@launch
            }
            val warnings = json.optJSONArray("warnings")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            val gfile = File(json.optString("path", out.absolutePath))
            sliceStatus = "Načítám náhled vrstev…"
            sliceProgress = 100
            val tp = withContext(Dispatchers.IO) { runCatching { Toolpaths.parse(gfile) }.getOrNull() }
            result = SliceResult(
                gcode = gfile,
                printTimeSeconds = json.optDouble("printTimeSeconds", 0.0),
                printTime = json.optString("printTime"),
                filamentMm = json.optDouble("filamentMm", 0.0),
                filamentGrams = json.optDouble("filamentGrams", 0.0),
                layers = tp?.layerCount ?: json.optInt("layers"),
                warnings = warnings,
            )
            toolpaths = tp
            screen = Screen.Preview
        }
    }

    fun cancelSlice() {
        if (engineAvailable) NativeSlicer.nativeCancel()
    }

    // ---- export -------------------------------------------------------------------------------

    fun saveGcodeTo(uri: Uri) {
        val r = result ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { out -> r.gcode.inputStream().use { it.copyTo(out) } }
                        ?: error("Nelze zapisovat")
                }
                message = "G-code uložen."
            } catch (e: Exception) {
                message = "Uložení selhalo: ${e.message}"
            }
        }
    }

    fun shareIntent(): Intent? {
        val r = result ?: return null
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", r.gcode)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/x-gcode"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Sdílet G-code")
    }

    // ---- helpers ------------------------------------------------------------------------------

    private fun parseInfo(json: JSONObject, name: String, path: String) = ModelInfo(
        name = name,
        path = path,
        objects = json.optInt("objects"),
        triangles = json.optLong("triangles"),
        sizeX = json.optDouble("sizeX"), sizeY = json.optDouble("sizeY"), sizeZ = json.optDouble("sizeZ"),
        fits = json.optBoolean("fits", true),
    )

    private fun describe(m: ModelInfo) =
        "%.0f × %.0f × %.0f mm".format(java.util.Locale.US, m.sizeX, m.sizeY, m.sizeZ)

    private fun queryName(uri: Uri): String? {
        val cr = getApplication<Application>().contentResolver
        return runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        var i = 1
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base-$i" else "$base-$i.$ext")
            i++
        }
        return f
    }

    companion object {
        fun safeFileName(name: String): String {
            val ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return ascii.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifEmpty { "model.stl" }
        }

        fun safeBaseName(name: String) = safeFileName(name).substringBeforeLast('.').lowercase()
    }
}
