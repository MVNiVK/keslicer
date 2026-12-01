package cz.keslicer.profile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persists print settings and the list of recent projects. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("keslicer", Context.MODE_PRIVATE)

    fun load(): PrintSettings {
        // Profile version 2 = values from the official Creality profile; older saved settings are reset.
        if (prefs.getInt("profileVersion", 1) < PROFILE_VERSION) {
            prefs.edit().remove("settings").putInt("profileVersion", PROFILE_VERSION).apply()
            return PrintSettings()
        }
        val json = prefs.getString("settings", null) ?: return PrintSettings()
        return runCatching { fromJson(JSONObject(json)) }.getOrDefault(PrintSettings())
    }

    fun save(s: PrintSettings) {
        prefs.edit().putString("settings", toJson(s).toString()).apply()
    }

    fun recent(): List<RecentProject> {
        val json = prefs.getString("recent", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                RecentProject(o.getString("name"), o.getString("path"), o.optLong("time"), o.optString("summary"))
            }.filter { File(it.path).exists() }
        }.getOrDefault(emptyList())
    }

    fun addRecent(p: RecentProject) {
        val list = (listOf(p) + recent().filter { it.path != p.path }).take(15)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("path", it.path).put("time", it.time).put("summary", it.summary))
        }
        prefs.edit().putString("recent", arr.toString()).apply()
    }

    fun removeRecent(path: String) {
        val arr = JSONArray()
        recent().filter { it.path != path }.forEach {
            arr.put(JSONObject().put("name", it.name).put("path", it.path).put("time", it.time).put("summary", it.summary))
        }
        prefs.edit().putString("recent", arr.toString()).apply()
    }

    private fun toJson(s: PrintSettings) = JSONObject().apply {
        put("layerHeight", s.layerHeight); put("firstLayerHeight", s.firstLayerHeight)
        put("perimeters", s.perimeters); put("topLayers", s.topLayers); put("bottomLayers", s.bottomLayers)
        put("seam", s.seam.name)
        put("infillPercent", s.infillPercent); put("infillPattern", s.infillPattern.name)
        put("supports", s.supports); put("supportStyle", s.supportStyle.name)
        put("supportsBuildPlateOnly", s.supportsBuildPlateOnly); put("supportThreshold", s.supportThreshold)
        put("skirtLoops", s.skirtLoops); put("brimWidth", s.brimWidth)
        put("speed", s.speed.name); put("material", s.material.name)
        put("nozzleFirst", s.nozzleFirst); put("nozzle", s.nozzle)
        put("bedFirst", s.bedFirst); put("bed", s.bed); put("fanMax", s.fanMax)
        put("retractLength", s.retractLength)
        put("ironing", s.ironing); put("spiralVase", s.spiralVase)
        put("printerHost", s.printerHost); put("customOptions", s.customOptions)
    }

    private fun fromJson(o: JSONObject): PrintSettings {
        val d = PrintSettings()
        return PrintSettings(
            layerHeight = o.optDouble("layerHeight", d.layerHeight),
            firstLayerHeight = o.optDouble("firstLayerHeight", d.firstLayerHeight),
            perimeters = o.optInt("perimeters", d.perimeters),
            topLayers = o.optInt("topLayers", d.topLayers),
            bottomLayers = o.optInt("bottomLayers", d.bottomLayers),
            seam = enumOr(o.optString("seam"), d.seam),
            infillPercent = o.optInt("infillPercent", d.infillPercent),
            infillPattern = enumOr(o.optString("infillPattern"), d.infillPattern),
            supports = o.optBoolean("supports", d.supports),
            supportStyle = enumOr(o.optString("supportStyle"), d.supportStyle),
            supportsBuildPlateOnly = o.optBoolean("supportsBuildPlateOnly", d.supportsBuildPlateOnly),
            supportThreshold = o.optInt("supportThreshold", d.supportThreshold),
            skirtLoops = o.optInt("skirtLoops", d.skirtLoops),
            brimWidth = o.optDouble("brimWidth", d.brimWidth),
            speed = enumOr(o.optString("speed"), d.speed),
            material = enumOr(o.optString("material"), d.material),
            nozzleFirst = o.optInt("nozzleFirst", d.nozzleFirst),
            nozzle = o.optInt("nozzle", d.nozzle),
            bedFirst = o.optInt("bedFirst", d.bedFirst),
            bed = o.optInt("bed", d.bed),
            fanMax = o.optInt("fanMax", d.fanMax),
            retractLength = o.optDouble("retractLength", d.retractLength),
            ironing = o.optBoolean("ironing", d.ironing),
            spiralVase = o.optBoolean("spiralVase", d.spiralVase),
            printerHost = o.optString("printerHost", d.printerHost),
            customOptions = o.optString("customOptions", d.customOptions),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}

private const val PROFILE_VERSION = 2

data class RecentProject(val name: String, val path: String, val time: Long, val summary: String)
