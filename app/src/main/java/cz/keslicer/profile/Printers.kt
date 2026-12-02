package cz.keslicer.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Material preset of one printer, taken from the vendor's official filament profile. */
data class MaterialPreset(
    val profile: String,
    val nozzleFirst: Int, val nozzle: Int,
    val bedFirst: Int, val bed: Int,
    val fanMin: Int, val fanMax: Int, val fanOffLayers: Int,
    val maxVolumetric: Double,
    val retractLength: Double,
    val density: Double,
    val flowRatio: Double,
    val slowdownLayerTime: Int, val fanLayerTime: Int, val minSpeed: Int,
)

/**
 * A printer converted from the official Creality / Bambu Lab profiles (see tools/gen_printers.py).
 * [config] holds PrusaSlicer options: bed, limits, retraction, start/end G-code, speeds of the
 * vendor's "0.20mm Standard" process.
 */
class PrinterProfile(
    val id: String,
    val name: String,
    val brand: String,
    val bedMinX: Double, val bedMinY: Double,
    val bedMaxX: Double, val bedMaxY: Double,
    val maxHeight: Double,
    val nozzle: Double,
    val flavor: String,
    val config: Map<String, String>,
    val defaultPerimeters: Int,
    val defaultTopLayers: Int,
    val defaultBottomLayers: Int,
    val materials: Map<Material, MaterialPreset>,
    val bedModel: String?,
    val bedTexture: String?,
    val bedTextureRect: FloatArray?,
    val cover: String?,
) {
    val bedSizeX get() = bedMaxX - bedMinX
    val bedSizeY get() = bedMaxY - bedMinY
    val shortName get() = name.removePrefix("$brand ").removePrefix("Creality ")
    val firmwareLabel get() = when (flavor) {
        "klipper" -> "Klipper"
        "marlin", "marlin2" -> if (brand == "Bambu Lab") "Bambu firmware" else "Marlin"
        else -> flavor
    }
    val sizeLabel get() = "%.0f × %.0f × %.0f mm".format(java.util.Locale.US, bedSizeX, bedSizeY, maxHeight)

    fun preset(m: Material): MaterialPreset = materials[m] ?: m.fallback()

    fun configNumber(key: String, default: Double): Double =
        config[key]?.substringBefore(',')?.trimEnd('%')?.toDoubleOrNull() ?: default
}

private fun Material.fallback() = MaterialPreset(
    "Obecný $label", nozzleFirst, nozzle, bedFirst, bed, fanMin, fanMax, fanOffLayers,
    maxVolumetric, retractLength, density, flowRatio, slowdownLayerTime, fanLayerTime, minSpeed,
)

/** Loads the printer database from assets/printers/printers.json (lazily, once). */
class PrinterRepository(private val context: Context) {

    val printers: List<PrinterProfile> by lazy { load() }

    fun byId(id: String?): PrinterProfile =
        printers.firstOrNull { it.id == id } ?: printers.firstOrNull { it.id == DEFAULT_ID } ?: printers.first()

    fun loadBedMesh(p: PrinterProfile): FloatArray? = p.bedModel?.let { path ->
        runCatching {
            val bytes = context.assets.open("printers/$path").use { it.readBytes() }
            val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            FloatArray(fb.remaining()).also { fb.get(it) }
        }.getOrNull()
    }

    fun loadBitmap(path: String?): Bitmap? = path?.let {
        runCatching { context.assets.open("printers/$it").use { s -> BitmapFactory.decodeStream(s) } }.getOrNull()
    }

    private fun load(): List<PrinterProfile> {
        val text = context.assets.open("printers/printers.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val arr = JSONObject(text).getJSONArray("printers")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val cfg = o.getJSONObject("config")
            val config = cfg.keys().asSequence().associateWith { cfg.getString(it) }
            val d = o.getJSONObject("defaults")
            val mats = o.getJSONObject("materials")
            val materials = Material.entries.mapNotNull { m ->
                mats.optJSONObject(m.name)?.let { mo ->
                    m to MaterialPreset(
                        profile = mo.optString("profile"),
                        nozzleFirst = mo.optInt("nozzleFirst"), nozzle = mo.optInt("nozzle"),
                        bedFirst = mo.optInt("bedFirst"), bed = mo.optInt("bed"),
                        fanMin = mo.optInt("fanMin"), fanMax = mo.optInt("fanMax"), fanOffLayers = mo.optInt("fanOffLayers"),
                        maxVolumetric = mo.optDouble("maxVolumetric", 12.0),
                        retractLength = mo.optDouble("retractLength", 0.8),
                        density = mo.optDouble("density", 1.24),
                        flowRatio = mo.optDouble("flowRatio", 1.0),
                        slowdownLayerTime = mo.optInt("slowdownLayerTime", 8),
                        fanLayerTime = mo.optInt("fanLayerTime", 60),
                        minSpeed = mo.optInt("minSpeed", 15),
                    )
                }
            }.toMap()
            val bmin = o.getJSONArray("bedMin")
            val bmax = o.getJSONArray("bedMax")
            val rect = o.optJSONArray("bedTextureRect")?.let { r -> FloatArray(4) { r.getDouble(it).toFloat() } }
            PrinterProfile(
                id = o.getString("id"),
                name = o.getString("name"),
                brand = o.getString("brand"),
                bedMinX = bmin.getDouble(0), bedMinY = bmin.getDouble(1),
                bedMaxX = bmax.getDouble(0), bedMaxY = bmax.getDouble(1),
                maxHeight = o.getDouble("maxHeight"),
                nozzle = o.optDouble("nozzle", 0.4),
                flavor = o.optString("flavor"),
                config = config,
                defaultPerimeters = d.optInt("perimeters", 2),
                defaultTopLayers = d.optInt("topLayers", 4),
                defaultBottomLayers = d.optInt("bottomLayers", 4),
                materials = materials,
                bedModel = o.optString("bedModel").takeIf { it.isNotEmpty() && it != "null" },
                bedTexture = o.optString("bedTexture").takeIf { it.isNotEmpty() && it != "null" },
                bedTextureRect = rect,
                cover = o.optString("cover").takeIf { it.isNotEmpty() && it != "null" },
            )
        }
    }

    companion object {
        const val DEFAULT_ID = "creality_ender_3_v3_ke"
    }
}
