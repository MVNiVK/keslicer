package cz.keslicer.profile

import java.util.Locale

/** Creality Ender 3 V3 KE – fixed machine parameters. */
object EnderV3KE {
    const val NAME = "Creality Ender 3 V3 KE"
    const val BED_X = 220.0
    const val BED_Y = 220.0
    const val MAX_HEIGHT = 240.0
    const val NOZZLE = 0.4

    // Plain G-code that works on stock Creality OS (Klipper) without relying on firmware macros.
    // [placeholders] are filled in by PrusaSlicer.
    val START_GCODE = """
        ; Ender 3 V3 KE start
        M140 S[first_layer_bed_temperature]
        M104 S150
        G90
        M83
        G28
        M190 S[first_layer_bed_temperature]
        M109 S[first_layer_temperature]
        G92 E0
        G1 Z5 F3000
        G1 X2 Y20 F6000
        G1 Z0.3 F600
        G1 X2 Y200 E12 F1500
        G1 X2.4 Y200 F3000
        G1 X2.4 Y20 E12 F1500
        G92 E0
        G1 Z2 F3000
    """.trimIndent()

    val END_GCODE = """
        ; Ender 3 V3 KE end
        G91
        G1 E-2 F2700
        G1 Z10 F3000
        G90
        G1 X0 Y210 F6000
        M104 S0
        M140 S0
        M106 S0
        M84
    """.trimIndent()
}

enum class Material(
    val label: String,
    val nozzleFirst: Int, val nozzle: Int,
    val bedFirst: Int, val bed: Int,
    val fanMin: Int, val fanMax: Int, val fanOffLayers: Int,
    val maxVolumetric: Double,
    val retractLength: Double, val retractSpeed: Int,
    val density: Double,
    val note: String,
) {
    PLA("PLA", 215, 210, 60, 60, 100, 100, 1, 20.0, 0.8, 40, 1.24, "Snadný tisk, nejčastější volba."),
    PETG("PETG", 240, 240, 75, 70, 30, 50, 3, 12.0, 1.0, 35, 1.27, "Pevný a odolný, lepí se na PEI – používej lepidlo jako separátor."),
    TPU("TPU", 230, 225, 50, 50, 50, 80, 3, 4.0, 0.4, 25, 1.21, "Pružný, tiskni pomalu."),
    ABS("ABS", 250, 245, 100, 100, 0, 15, 3, 18.0, 0.8, 40, 1.04, "Na otevřené tiskárně se kroutí, doporučen kryt."),
    ASA("ASA", 255, 250, 100, 100, 0, 20, 3, 18.0, 0.8, 40, 1.07, "Odolný UV, stejně náročný jako ABS."),
}

enum class SpeedProfile(val label: String, val note: String) {
    Quality("Kvalita", "Pomalejší vnější stěny, nejlepší povrch."),
    Standard("Standard", "Vyvážená rychlost a kvalita (kolem 200–250 mm/s)."),
    Fast("Rychlý", "Až 500 mm/s a 8000 mm/s² – využívá input shaping KE."),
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

/** Everything the user can change. Defaults correspond to a good PLA profile for the KE. */
data class PrintSettings(
    // quality
    val layerHeight: Double = 0.20,
    val firstLayerHeight: Double = 0.20,
    val perimeters: Int = 2,
    val topLayers: Int = 5,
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
    val skirtLoops: Int = 1,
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
    // printer connection
    val printerHost: String = "",
    // free-form PrusaSlicer options (key = value per line), applied last
    val customOptions: String = "",
) {
    fun withMaterial(m: Material) = copy(
        material = m,
        nozzleFirst = m.nozzleFirst, nozzle = m.nozzle,
        bedFirst = m.bedFirst, bed = m.bed,
        fanMax = m.fanMax, retractLength = m.retractLength,
    )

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

/** Builds a PrusaSlicer configuration (ini) for the Ender 3 V3 KE from the user settings. */
fun buildIni(s: PrintSettings): String {
    val o = LinkedHashMap<String, String>()

    // ---- printer --------------------------------------------------------------------------
    o["printer_technology"] = "FFF"
    o["printer_model"] = "ENDER3V3KE"
    o["bed_shape"] = "0x0,${num(EnderV3KE.BED_X)}x0,${num(EnderV3KE.BED_X)}x${num(EnderV3KE.BED_Y)},0x${num(EnderV3KE.BED_Y)}"
    o["max_print_height"] = num(EnderV3KE.MAX_HEIGHT)
    o["nozzle_diameter"] = num(EnderV3KE.NOZZLE)
    o["gcode_flavor"] = "klipper"
    o["use_relative_e_distances"] = "1"
    o["use_firmware_retraction"] = "0"
    o["binary_gcode"] = "0"
    o["gcode_label_objects"] = "octoprint"
    o["arc_fitting"] = "disabled"
    o["thumbnails"] = ""
    o["start_gcode"] = gcode(EnderV3KE.START_GCODE)
    o["end_gcode"] = gcode(EnderV3KE.END_GCODE)
    o["output_filename_format"] = "{input_filename_base}.gcode"
    o["machine_limits_usage"] = "time_estimate_only"
    o["machine_max_acceleration_x"] = "8000,8000"
    o["machine_max_acceleration_y"] = "8000,8000"
    o["machine_max_acceleration_z"] = "500,500"
    o["machine_max_acceleration_e"] = "5000,5000"
    o["machine_max_acceleration_extruding"] = "8000,8000"
    o["machine_max_acceleration_retracting"] = "5000,5000"
    o["machine_max_acceleration_travel"] = "8000,8000"
    o["machine_max_feedrate_x"] = "500,500"
    o["machine_max_feedrate_y"] = "500,500"
    o["machine_max_feedrate_z"] = "30,30"
    o["machine_max_feedrate_e"] = "60,60"
    o["machine_max_jerk_x"] = "9,9"
    o["machine_max_jerk_y"] = "9,9"
    o["machine_max_jerk_z"] = "3,3"
    o["machine_max_jerk_e"] = "2.5,2.5"
    o["retract_length"] = num(s.retractLength)
    o["retract_speed"] = s.material.retractSpeed.toString()
    o["deretract_speed"] = s.material.retractSpeed.toString()
    o["retract_lift"] = "0.2"
    o["retract_lift_below"] = num(EnderV3KE.MAX_HEIGHT - 1)
    o["retract_before_travel"] = "1.5"
    o["retract_layer_change"] = "1"
    o["wipe"] = "0"
    o["z_offset"] = "0"

    // ---- filament -------------------------------------------------------------------------
    val m = s.material
    o["filament_type"] = m.label
    o["filament_diameter"] = "1.75"
    o["filament_density"] = num(m.density)
    o["extrusion_multiplier"] = "1"
    o["first_layer_temperature"] = s.nozzleFirst.toString()
    o["temperature"] = s.nozzle.toString()
    o["first_layer_bed_temperature"] = s.bedFirst.toString()
    o["bed_temperature"] = s.bed.toString()
    o["filament_max_volumetric_speed"] = num(m.maxVolumetric)
    o["cooling"] = "1"
    o["fan_always_on"] = if (m.fanMin > 0) "1" else "0"
    o["min_fan_speed"] = minOf(m.fanMin, s.fanMax).toString()
    o["max_fan_speed"] = s.fanMax.toString()
    o["bridge_fan_speed"] = if (m == Material.ABS || m == Material.ASA) "40" else "100"
    o["disable_fan_first_layers"] = m.fanOffLayers.toString()
    o["fan_below_layer_time"] = "60"
    o["slowdown_below_layer_time"] = if (m == Material.PLA) "6" else "10"
    o["min_print_speed"] = "15"

    // ---- print: quality -------------------------------------------------------------------
    o["layer_height"] = num(s.layerHeight)
    o["first_layer_height"] = num(s.firstLayerHeight)
    o["perimeters"] = s.perimeters.toString()
    o["top_solid_layers"] = s.topLayers.toString()
    o["bottom_solid_layers"] = s.bottomLayers.toString()
    o["top_solid_min_thickness"] = "0.7"
    o["bottom_solid_min_thickness"] = "0.5"
    o["seam_position"] = s.seam.key
    o["extrusion_width"] = "0.45"
    o["first_layer_extrusion_width"] = "0.5"
    o["perimeter_extrusion_width"] = "0.45"
    o["external_perimeter_extrusion_width"] = "0.45"
    o["infill_extrusion_width"] = "0.45"
    o["solid_infill_extrusion_width"] = "0.45"
    o["top_infill_extrusion_width"] = "0.4"
    o["gcode_comments"] = "0"

    // ---- infill ---------------------------------------------------------------------------
    o["fill_density"] = "${s.infillPercent}%"
    o["fill_pattern"] = s.infillPattern.key
    o["top_fill_pattern"] = "monotoniclines"
    o["bottom_fill_pattern"] = "monotonic"
    o["infill_anchor"] = "2.5"
    o["infill_anchor_max"] = "12"

    // ---- supports -------------------------------------------------------------------------
    o["support_material"] = if (s.supports) "1" else "0"
    o["support_material_auto"] = "1"
    o["support_material_style"] = s.supportStyle.key
    o["support_material_buildplate_only"] = if (s.supportsBuildPlateOnly) "1" else "0"
    o["support_material_threshold"] = s.supportThreshold.toString()
    o["support_material_contact_distance"] = "0.2"
    o["support_material_interface_layers"] = "2"
    o["support_material_spacing"] = "2"

    // ---- adhesion -------------------------------------------------------------------------
    o["skirts"] = s.skirtLoops.toString()
    o["skirt_distance"] = "3"
    o["skirt_height"] = "1"
    o["brim_width"] = num(s.brimWidth)
    o["brim_separation"] = "0.1"

    // ---- speed & acceleration -------------------------------------------------------------
    val sp = when (s.speed) {
        SpeedProfile.Quality -> Speeds(150, 80, 200, 150, 100, 300, 40, 40, 80, 100, 120, 3000, 1500, 4000, 6000, 1000)
        SpeedProfile.Standard -> Speeds(220, 150, 280, 220, 150, 400, 50, 50, 120, 150, 150, 5000, 3000, 6000, 8000, 1000)
        SpeedProfile.Fast -> Speeds(300, 200, 400, 300, 200, 500, 60, 60, 150, 200, 200, 8000, 5000, 8000, 8000, 1500)
    }
    val tpuFactor = if (m == Material.TPU) 0.25 else 1.0
    fun spd(v: Int) = maxOf(10, (v * tpuFactor).toInt()).toString()
    o["perimeter_speed"] = spd(sp.perimeter)
    o["external_perimeter_speed"] = spd(sp.external)
    o["infill_speed"] = spd(sp.infill)
    o["solid_infill_speed"] = spd(sp.solid)
    o["top_solid_infill_speed"] = spd(sp.top)
    o["travel_speed"] = sp.travel.toString()
    o["first_layer_speed"] = spd(sp.firstLayer)
    o["bridge_speed"] = spd(sp.bridge)
    o["gap_fill_speed"] = spd(sp.gapFill)
    o["small_perimeter_speed"] = spd(sp.smallPerimeter)
    o["support_material_speed"] = spd(sp.support)
    o["support_material_interface_speed"] = "80%"
    o["default_acceleration"] = sp.accDefault.toString()
    o["perimeter_acceleration"] = sp.accPerimeter.toString()
    o["external_perimeter_acceleration"] = (sp.accPerimeter * 2 / 3).toString()
    o["infill_acceleration"] = sp.accInfill.toString()
    o["solid_infill_acceleration"] = sp.accPerimeter.toString()
    o["top_solid_infill_acceleration"] = (sp.accPerimeter * 2 / 3).toString()
    o["bridge_acceleration"] = "1000"
    o["travel_acceleration"] = sp.accTravel.toString()
    o["first_layer_acceleration"] = sp.accFirstLayer.toString()
    o["max_volumetric_speed"] = "0"

    // ---- special modes --------------------------------------------------------------------
    o["ironing"] = if (s.ironing) "1" else "0"
    o["ironing_type"] = "top"
    o["spiral_vase"] = if (s.spiralVase) "1" else "0"
    if (s.spiralVase) {
        o["perimeters"] = "1"
        o["top_solid_layers"] = "0"
        o["fill_density"] = "0%"
        o["support_material"] = "0"
    }

    // ---- user overrides (any PrusaSlicer option) ------------------------------------------
    s.customOptions.lines().forEach { line ->
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) return@forEach
        val eq = t.indexOf('=')
        if (eq > 0) o[t.substring(0, eq).trim()] = t.substring(eq + 1).trim()
    }

    return buildString {
        append("# Generated by KE Slicer for ${EnderV3KE.NAME}\n")
        o.forEach { (k, v) -> append(k).append(" = ").append(v).append('\n') }
    }
}

private data class Speeds(
    val perimeter: Int, val external: Int, val infill: Int, val solid: Int, val top: Int,
    val travel: Int, val firstLayer: Int, val bridge: Int, val gapFill: Int, val smallPerimeter: Int,
    val support: Int,
    val accDefault: Int, val accPerimeter: Int, val accInfill: Int, val accTravel: Int, val accFirstLayer: Int,
)
