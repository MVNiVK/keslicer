package cz.keslicer.profile

import java.util.Locale

/**
 * Material types. The numbers are only a fallback for printers whose vendor ships no profile for
 * the material; normally the printer's own preset (PrinterProfile.preset) is used.
 */
enum class Material(
    val label: String,
    val nozzleFirst: Int, val nozzle: Int,
    val bedFirst: Int, val bed: Int,
    val fanMin: Int, val fanMax: Int, val fanOffLayers: Int,
    val maxVolumetric: Double,
    val retractLength: Double,
    val density: Double,
    val flowRatio: Double,
    val slowdownLayerTime: Int, val fanLayerTime: Int, val minSpeed: Int,
    val note: String,
) {
    PLA("PLA", 220, 220, 55, 55, 100, 100, 1, 15.0, 0.8, 1.24, 0.98, 8, 100, 20, "Snadný tisk, nejčastější volba."),
    PETG("PETG", 250, 250, 70, 70, 40, 90, 3, 9.0, 0.8, 1.27, 0.95, 5, 30, 10, "Pevný a odolný, lepí se na PEI – používej lepidlo jako separátor."),
    TPU("TPU", 230, 230, 35, 35, 100, 100, 1, 3.5, 0.4, 1.24, 1.0, 5, 100, 10, "Pružný, tiskni pomalu."),
    ABS("ABS", 260, 260, 100, 100, 10, 80, 3, 9.0, 0.8, 1.04, 0.926, 5, 30, 10, "Na otevřené tiskárně se kroutí, doporučen kryt."),
    ASA("ASA", 260, 260, 100, 100, 10, 80, 3, 9.0, 0.8, 1.04, 0.926, 5, 35, 10, "Odolný UV, stejně náročný jako ABS."),
}

enum class SpeedProfile(val label: String, val note: String) {
    Quality("Kvalita", "Pomalejší stěny a nižší zrychlení pro nejlepší povrch (odvozeno z profilu výrobce)."),
    Standard("Standard", "Oficiální profil výrobce „0.20mm Standard“ pro tuto tiskárnu."),
    Fast("Rychlý", "O 30 % rychlejší než profil výrobce, až do limitů tiskárny. Omezuje to max. průtok materiálu."),
}

enum class InfillPattern(val label: String, val key: String) {
    Grid("Mřížka", "grid"),
    Gyroid("Gyroid", "gyroid"),
    Honeycomb("Plástev", "honeycomb"),
    Cubic("Kubická", "cubic"),
    Lightning("Blesk", "lightning"),
    Rectilinear("Přímá", "rectilinear"),
}

enum class SupportStyle(val label: String, val key: String) {
    Organic("Organické", "organic"),
    Snug("Přiléhavé", "snug"),
    Grid("Mřížka", "grid"),
}

enum class SeamPosition(val label: String, val key: String) {
    Aligned("Zarovnaný", "aligned"),
    Nearest("Nejbližší", "nearest"),
    Rear("Vzadu", "rear"),
    Random("Náhodný", "random"),
}

/** Everything the user can change. */
data class PrintSettings(
    val printerId: String = PrinterRepository.DEFAULT_ID,
    // quality
    val layerHeight: Double = 0.20,
    val firstLayerHeight: Double = 0.20,
    val perimeters: Int = 2,
    val topLayers: Int = 4,
    val bottomLayers: Int = 4,
    val seam: SeamPosition = SeamPosition.Aligned,
    // infill
    val infillPercent: Int = 15,
    val infillPattern: InfillPattern = InfillPattern.Gyroid,
    // supports
    val supports: Boolean = false,
    val supportStyle: SupportStyle = SupportStyle.Organic,
    val supportsBuildPlateOnly: Boolean = true,
    val supportThreshold: Int = 0, // 0 = automatic
    // adhesion
    val skirtLoops: Int = 0,
    val brimWidth: Double = 0.0,
    // speed
    val speed: SpeedProfile = SpeedProfile.Standard,
    // material
    val material: Material = Material.PLA,
    val nozzleFirst: Int = Material.PLA.nozzleFirst,
    val nozzle: Int = Material.PLA.nozzle,
    val bedFirst: Int = Material.PLA.bedFirst,
    val bed: Int = Material.PLA.bed,
    val fanMax: Int = Material.PLA.fanMax,
    val retractLength: Double = Material.PLA.retractLength,
    // special
    val ironing: Boolean = false,
    val spiralVase: Boolean = false,
    // free-form PrusaSlicer options (key = value per line), applied last
    val customOptions: String = "",
) {
    /** Switch material, taking temperatures etc. from the printer's preset. */
    fun withMaterial(m: Material, printer: PrinterProfile): PrintSettings {
        val p = printer.preset(m)
        return copy(
            material = m,
            nozzleFirst = p.nozzleFirst, nozzle = p.nozzle,
            bedFirst = p.bedFirst, bed = p.bed,
            fanMax = p.fanMax, retractLength = p.retractLength,
        )
    }

    /** Switch printer: vendor defaults for walls and the material preset of the new printer. */
    fun withPrinter(printer: PrinterProfile): PrintSettings {
        val m = if (printer.materials.isEmpty() || material in printer.materials) material else printer.materials.keys.first()
        return copy(
            printerId = printer.id,
            perimeters = printer.defaultPerimeters,
            topLayers = printer.defaultTopLayers,
            bottomLayers = printer.defaultBottomLayers,
        ).withMaterial(m, printer)
    }

    val summaryChips: List<String>
        get() = buildList {
            add(material.label)
            add("Vrstva ${fmt(layerHeight, 2)} mm")
            add("Výplň $infillPercent %")
            add(if (supports) "Podpory: ${supportStyle.label}" else "Bez podpor")
            add(speed.label)
            if (brimWidth > 0) add("Lem ${fmt(brimWidth, 0)} mm")
            if (spiralVase) add("Spirálová váza")
        }
}

fun fmt(v: Double, decimals: Int): String = String.format(Locale("cs", "CZ"), "%.${decimals}f", v)

private fun num(v: Double): String = String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

/** PrusaSlicer ini escapes newlines as literal \n. */
private fun gcode(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n")

private val GCODE_KEYS = setOf("start_gcode", "end_gcode", "layer_gcode", "before_layer_gcode")

private val SPEED_KEYS = listOf(
    "perimeter_speed", "external_perimeter_speed", "infill_speed", "solid_infill_speed", "top_solid_infill_speed",
    "gap_fill_speed", "bridge_speed", "support_material_speed", "small_perimeter_speed",
)
private val ACCEL_KEYS = listOf(
    "default_acceleration", "perimeter_acceleration", "external_perimeter_acceleration", "infill_acceleration",
    "solid_infill_acceleration", "top_solid_infill_acceleration", "travel_acceleration",
)

/** Builds a PrusaSlicer configuration (ini): printer profile of the vendor + the user's settings. */
fun buildIni(s: PrintSettings, printer: PrinterProfile): String {
    val o = LinkedHashMap<String, String>()

    // ---- printer + vendor's default process ---------------------------------------------------
    printer.config.forEach { (k, v) -> o[k] = if (k in GCODE_KEYS) gcode(v) else v }

    // ---- speed profile --------------------------------------------------------------------------
    val maxFeed = printer.configNumber("machine_max_feedrate_x", 500.0)
    val maxAcc = printer.configNumber("machine_max_acceleration_extruding", printer.configNumber("default_acceleration", 5000.0))
    val tpu = s.material == Material.TPU
    for (k in SPEED_KEYS) {
        val base = printer.configNumber(k, 100.0)
        var v = when (s.speed) {
            SpeedProfile.Quality -> base * (if (k == "external_perimeter_speed") 0.6 else 0.7)
            SpeedProfile.Standard -> base
            SpeedProfile.Fast -> minOf(base * 1.3, maxFeed)
        }
        if (tpu) v = minOf(v, 40.0)
        o[k] = num(maxOf(10.0, v))
    }
    if (s.speed == SpeedProfile.Fast) o["travel_speed"] = num(minOf(printer.configNumber("travel_speed", 250.0) * 1.25, maxFeed))
    for (k in ACCEL_KEYS) {
        val base = printer.configNumber(k, 3000.0)
        val v = when (s.speed) {
            SpeedProfile.Quality -> base * 0.6
            SpeedProfile.Standard -> base
            SpeedProfile.Fast -> minOf(base * 1.5, maxAcc)
        }
        o[k] = num(maxOf(500.0, v))
    }
    if (tpu) o["first_layer_speed"] = num(minOf(printer.configNumber("first_layer_speed", 30.0), 20.0))

    // ---- filament -----------------------------------------------------------------------------
    val m = s.material
    val p = printer.preset(m)
    o["filament_type"] = m.label
    o["filament_diameter"] = "1.75"
    o["filament_density"] = num(p.density)
    o["extrusion_multiplier"] = num(p.flowRatio)
    o["first_layer_temperature"] = s.nozzleFirst.toString()
    o["temperature"] = s.nozzle.toString()
    o["first_layer_bed_temperature"] = s.bedFirst.toString()
    o["bed_temperature"] = s.bed.toString()
    o["filament_max_volumetric_speed"] = num(p.maxVolumetric)
    o["cooling"] = "1"
    o["fan_always_on"] = if (p.fanMin > 0) "1" else "0"
    o["min_fan_speed"] = minOf(p.fanMin, s.fanMax).toString()
    o["max_fan_speed"] = s.fanMax.toString()
    o["bridge_fan_speed"] = s.fanMax.toString()
    o["disable_fan_first_layers"] = p.fanOffLayers.toString()
    o["fan_below_layer_time"] = p.fanLayerTime.toString()
    o["slowdown_below_layer_time"] = p.slowdownLayerTime.toString()
    o["min_print_speed"] = p.minSpeed.toString()
    o["retract_length"] = num(s.retractLength)

    // ---- print: quality -------------------------------------------------------------------------
    o["layer_height"] = num(s.layerHeight)
    o["first_layer_height"] = num(s.firstLayerHeight)
    o["perimeters"] = s.perimeters.toString()
    o["top_solid_layers"] = s.topLayers.toString()
    o["bottom_solid_layers"] = s.bottomLayers.toString()
    o["seam_position"] = s.seam.key
    o["gcode_comments"] = "0"

    // ---- infill -------------------------------------------------------------------------------
    o["fill_density"] = "${s.infillPercent}%"
    o["fill_pattern"] = s.infillPattern.key
    o["top_fill_pattern"] = "monotoniclines"
    o["bottom_fill_pattern"] = "monotonic"
    o["infill_anchor"] = "2.5"
    o["infill_anchor_max"] = "12"

    // ---- supports -----------------------------------------------------------------------------
    o["support_material"] = if (s.supports) "1" else "0"
    o["support_material_auto"] = "1"
    o["support_material_style"] = s.supportStyle.key
    o["support_material_buildplate_only"] = if (s.supportsBuildPlateOnly) "1" else "0"
    o["support_material_threshold"] = s.supportThreshold.toString()
    o["support_material_contact_distance"] = "0.2"
    o["support_material_interface_layers"] = "2"
    o["support_material_spacing"] = "2"
    o["support_material_interface_speed"] = "80%"

    // ---- adhesion -----------------------------------------------------------------------------
    o["skirts"] = s.skirtLoops.toString()
    o["skirt_distance"] = "2"
    o["skirt_height"] = "1"
    o["brim_width"] = num(s.brimWidth)
    o["brim_separation"] = "0.1"

    // ---- special modes ------------------------------------------------------------------------
    o["ironing"] = if (s.ironing) "1" else "0"
    o["ironing_type"] = "top"
    o["spiral_vase"] = if (s.spiralVase) "1" else "0"
    if (s.spiralVase) {
        o["perimeters"] = "1"
        o["top_solid_layers"] = "0"
        o["fill_density"] = "0%"
        o["support_material"] = "0"
    }
    o["output_filename_format"] = "{input_filename_base}.gcode"
    o["max_volumetric_speed"] = "0"

    // ---- user overrides (any PrusaSlicer option) ----------------------------------------------
    s.customOptions.lines().forEach { line ->
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) return@forEach
        val eq = t.indexOf('=')
        if (eq > 0) o[t.substring(0, eq).trim()] = t.substring(eq + 1).trim()
    }

    return buildString {
        append("# Generated by KE Slicer for ${printer.name} (official vendor profile)\n")
        o.forEach { (k, v) -> append(k).append(" = ").append(v).append('\n') }
    }
}
