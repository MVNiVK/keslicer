package cz.keslicer.gcode

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Feature types as written by PrusaSlicer in ";TYPE:" comments, with preview colors (RGB). */
enum class Feature(val label: String, val rgb: Int) {
    Perimeter("Obvod", 0xF5A524),
    ExternalPerimeter("Vnější obvod", 0xFF7A2F),
    OverhangPerimeter("Převis", 0x3B6FF5),
    InternalInfill("Výplň", 0xB0333A),
    SolidInfill("Plná výplň", 0xA24BD6),
    TopSolidInfill("Horní vrstva", 0xF0566B),
    Ironing("Žehlení", 0xFFB3B3),
    BridgeInfill("Most", 0x4C8FE0),
    GapFill("Mezery", 0xE8E8E8),
    Skirt("Obrys / lem", 0x2EC4B6),
    Support("Podpory", 0x47C35B),
    SupportInterface("Rozhraní podpor", 0x2E8B3F),
    Other("Ostatní", 0x9AA4B2);

    companion object {
        fun fromComment(t: String): Feature = when (t.trim()) {
            "Perimeter" -> Perimeter
            "External perimeter" -> ExternalPerimeter
            "Overhang perimeter" -> OverhangPerimeter
            "Internal infill" -> InternalInfill
            "Solid infill" -> SolidInfill
            "Top solid infill" -> TopSolidInfill
            "Ironing" -> Ironing
            "Bridge infill" -> BridgeInfill
            "Gap fill" -> GapFill
            "Skirt", "Skirt/Brim", "Brim" -> Skirt
            "Support material" -> Support
            "Support material interface" -> SupportInterface
            else -> Other
        }
    }
}

/**
 * Extrusion moves of a G-code file, ready for the OpenGL viewer.
 * Vertex layout: x,y,z as float + r,g,b,a as unsigned bytes = 16 bytes per vertex, 2 vertices per segment.
 * Segments are sorted by layer; [layerEnds] holds the end vertex index of every layer.
 */
class Toolpaths(
    val vertexData: ByteBuffer,
    val vertexCount: Int,
    val layerEnds: IntArray,
    val layerZ: FloatArray,
    val featuresPresent: Set<Feature>,
) {
    val layerCount get() = layerEnds.size
    fun layerStart(layer: Int) = if (layer <= 0) 0 else layerEnds[layer - 1]

    companion object {
        const val BYTES_PER_VERTEX = 16

        /** Parses a PrusaSlicer G-code file (absolute XYZ, relative or absolute E). */
        fun parse(file: File, maxSegments: Int = 3_000_000): Toolpaths {
            var buf = ByteBuffer.allocateDirect(1 shl 20).order(ByteOrder.nativeOrder())
            var vertices = 0
            val layerEnds = ArrayList<Int>()
            val layerZ = ArrayList<Float>()
            val present = HashSet<Feature>()

            var x = 0f; var y = 0f; var z = 0f; var e = 0f
            var relativeE = false
            var relativeXYZ = false
            var feature = Feature.Other
            var inLayers = false
            var currentZ = 0f
            var segments = 0

            fun ensure(extra: Int) {
                if (buf.remaining() < extra) {
                    val nb = ByteBuffer.allocateDirect(maxOf(buf.capacity() * 2, buf.position() + extra))
                        .order(ByteOrder.nativeOrder())
                    buf.flip()
                    nb.put(buf)
                    buf = nb
                }
            }

            fun putVertex(px: Float, py: Float, pz: Float, rgb: Int) {
                buf.putFloat(px); buf.putFloat(py); buf.putFloat(pz)
                buf.put(((rgb shr 16) and 0xFF).toByte())
                buf.put(((rgb shr 8) and 0xFF).toByte())
                buf.put((rgb and 0xFF).toByte())
                buf.put(0xFF.toByte())
            }

            file.bufferedReader().useLines { lines ->
                for (raw in lines) {
                    if (raw.isEmpty()) continue
                    if (raw[0] == ';') {
                        when {
                            raw.startsWith(";LAYER_CHANGE") -> {
                                if (inLayers) layerEnds.add(vertices)
                                inLayers = true
                            }
                            raw.startsWith(";Z:") -> {
                                currentZ = raw.substring(3).toFloatOrNull() ?: currentZ
                                if (layerZ.size < layerEnds.size + 1) layerZ.add(currentZ)
                            }
                            raw.startsWith(";TYPE:") -> feature = Feature.fromComment(raw.substring(6))
                        }
                        continue
                    }
                    val semi = raw.indexOf(';')
                    val line = if (semi >= 0) raw.substring(0, semi) else raw
                    val cmd = line.trim()
                    if (cmd.isEmpty()) continue
                    when {
                        cmd == "M83" -> { relativeE = true; continue }
                        cmd == "M82" -> { relativeE = false; continue }
                        cmd == "G91" -> { relativeXYZ = true; continue }
                        cmd == "G90" -> { relativeXYZ = false; continue }
                        cmd.startsWith("G92") -> {
                            for (tok in cmd.split(' ')) if (tok.startsWith("E")) e = tok.substring(1).toFloatOrNull() ?: 0f
                            continue
                        }
                    }
                    if (!(cmd.startsWith("G1 ") || cmd.startsWith("G0 ") || cmd.startsWith("G1\t"))) continue

                    var nx = x; var ny = y; var nz = z; var de = 0f
                    for (tok in cmd.split(' ', '\t')) {
                        if (tok.length < 2) continue
                        val v = tok.substring(1).toFloatOrNull() ?: continue
                        when (tok[0]) {
                            'X' -> nx = if (relativeXYZ) x + v else v
                            'Y' -> ny = if (relativeXYZ) y + v else v
                            'Z' -> nz = if (relativeXYZ) z + v else v
                            'E' -> if (relativeE) de = v else { de = v - e; e = v }
                        }
                    }
                    val moved = nx != x || ny != y
                    if (inLayers && de > 0f && moved && segments < maxSegments) {
                        ensure(2 * BYTES_PER_VERTEX)
                        putVertex(x, y, nz, feature.rgb)
                        putVertex(nx, ny, nz, feature.rgb)
                        vertices += 2
                        segments++
                        present.add(feature)
                    }
                    x = nx; y = ny; z = nz
                }
            }
            if (inLayers) layerEnds.add(vertices)
            while (layerZ.size < layerEnds.size) layerZ.add(layerZ.lastOrNull() ?: 0f)

            // Drop empty trailing layers (end G-code).
            while (layerEnds.size > 1 && layerEnds[layerEnds.size - 1] == layerEnds[layerEnds.size - 2]) {
                layerEnds.removeAt(layerEnds.size - 1)
                layerZ.removeAt(layerZ.size - 1)
            }

            buf.flip()
            return Toolpaths(buf, vertices, layerEnds.toIntArray(), layerZ.toFloatArray(), present)
        }
    }
}
