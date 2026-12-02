package cz.keslicer.render

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import cz.keslicer.gcode.Toolpaths
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the renderer needs to draw the print bed of the selected printer. */
class BedSpec(
    val minX: Float, val minY: Float, val maxX: Float, val maxY: Float,
    /** Bed 3D model as a triangle soup (x,y,z per vertex), or null for a plain plate. */
    val mesh: FloatArray?,
    /** Bed texture (logo, markings), drawn over [textureRect] = minX, minY, maxX, maxY. */
    val texture: Bitmap?,
    val textureRect: FloatArray?,
)

/**
 * OpenGL ES 2.0 renderer: print bed of the selected printer, the model (triangle mesh) and the
 * sliced toolpaths. Slicer coordinates: millimeters, Z up.
 */
class SceneRenderer(private val bed: BedSpec) : GLSurfaceView.Renderer {
    private val bedX = bed.maxX - bed.minX
    private val bedY = bed.maxY - bed.minY

    // ---- camera (orbit around target) -----------------------------------------------------
    @Volatile var yaw = -35f          // degrees around Z
    @Volatile var pitch = 35f         // degrees above the bed
    @Volatile var distance = maxOf(bedX, bedY) * 1.7f
    @Volatile var targetX = (bed.minX + bed.maxX) / 2
    @Volatile var targetY = (bed.minY + bed.maxY) / 2
    @Volatile var targetZ = 10f

    // ---- scene content (set from the UI thread, uploaded on the GL thread) ----------------
    @Volatile private var pendingMesh: FloatArray? = null
    @Volatile private var meshDirty = false
    @Volatile private var pendingToolpaths: Toolpaths? = null
    @Volatile private var toolpathsDirty = false
    @Volatile var showMesh = true
    @Volatile var showToolpaths = false
    @Volatile var maxLayer = Int.MAX_VALUE
    @Volatile var singleLayer = false
    @Volatile var meshColor = floatArrayOf(0.62f, 0.66f, 0.72f)
    @Volatile var meshOutOfBed = false
    /** Light UI theme: light background and plate. */
    @Volatile var light = false

    private var meshProgram = 0
    private var lineProgram = 0
    private var meshVbo = 0
    private var meshVertexCount = 0
    private var pathVbo = 0
    private var toolpaths: Toolpaths? = null
    private var bedLinesVbo = 0
    private var bedLinesCount = 0
    private var bedPlateVbo = 0
    private var bedMeshVbo = 0
    private var bedMeshCount = 0
    private var texProgram = 0
    private var texId = 0
    private var texQuadVbo = 0

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private var aspect = 1f

    fun setMesh(triangles: FloatArray?) {
        pendingMesh = triangles
        meshDirty = true
    }

    fun setToolpaths(tp: Toolpaths?) {
        pendingToolpaths = tp
        toolpathsDirty = true
    }

    /** Center the camera on the model's bounding box. */
    fun frame(minX: Float, minY: Float, minZ: Float, maxX: Float, maxY: Float, maxZ2: Float) {
        targetX = (minX + maxX) / 2
        targetY = (minY + maxY) / 2
        targetZ = (minZ + maxZ2) / 2
        val dx = maxX - minX; val dy = maxY - minY; val dz = maxZ2 - minZ
        val r = sqrt(dx * dx + dy * dy + dz * dz) / 2
        distance = max(maxOf(bedX, bedY) * 0.6f, r * 3.2f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.071f, 0.086f, 0.106f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        meshProgram = program(MESH_VS, MESH_FS)
        lineProgram = program(LINE_VS, LINE_FS)
        texProgram = program(TEX_VS, TEX_FS)
        // GL context was (re)created – old buffer ids are gone, reupload whatever we had.
        meshVbo = 0
        pathVbo = 0
        bedMeshVbo = 0
        bedMeshCount = 0
        texId = 0
        texQuadVbo = 0
        meshVertexCount = 0
        toolpaths = null
        buildBed()
        meshDirty = true
        toolpathsDirty = true
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspect = width.toFloat() / max(1, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (meshDirty) uploadMesh()
        if (toolpathsDirty) uploadToolpaths()

        if (light) GLES20.glClearColor(0.89f, 0.906f, 0.925f, 1f) else GLES20.glClearColor(0.071f, 0.086f, 0.106f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        Matrix.perspectiveM(proj, 0, 40f, aspect, 2f, 8000f)
        val p = Math.toRadians(pitch.toDouble())
        val yw = Math.toRadians(yaw.toDouble())
        val ex = targetX + (distance * cos(p) * sin(yw)).toFloat()
        val ey = targetY - (distance * cos(p) * cos(yw)).toFloat()
        val ez = targetZ + (distance * sin(p)).toFloat()
        Matrix.setLookAtM(view, 0, ex, ey, ez, targetX, targetY, targetZ, 0f, 0f, 1f)
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)

        drawBed()
        if (showToolpaths && toolpaths != null) drawToolpaths()
        if (showMesh && meshVertexCount > 0) drawMesh(if (showToolpaths) 0.35f else 1f)
    }

    // ---- uploads ----------------------------------------------------------------------------

    private fun uploadMesh() {
        meshDirty = false
        val tri = pendingMesh
        if (meshVbo == 0) meshVbo = genBuffer()
        if (tri == null || tri.isEmpty()) { meshVertexCount = 0; return }
        // Interleave position + flat normal.
        val n = tri.size / 9
        val fb: FloatBuffer = ByteBuffer.allocateDirect(n * 3 * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (t in 0 until n) {
            val o = t * 9
            val ux = tri[o + 3] - tri[o]; val uy = tri[o + 4] - tri[o + 1]; val uz = tri[o + 5] - tri[o + 2]
            val vx = tri[o + 6] - tri[o]; val vy = tri[o + 7] - tri[o + 1]; val vz = tri[o + 8] - tri[o + 2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 0f) { nx /= len; ny /= len; nz /= len }
            for (k in 0 until 3) {
                fb.put(tri[o + k * 3]); fb.put(tri[o + k * 3 + 1]); fb.put(tri[o + k * 3 + 2])
                fb.put(nx); fb.put(ny); fb.put(nz)
            }
        }
        fb.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, meshVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, fb.capacity() * 4, fb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        meshVertexCount = n * 3
    }

    private fun uploadToolpaths() {
        toolpathsDirty = false
        val tp = pendingToolpaths
        toolpaths = tp
        if (tp == null || tp.vertexCount == 0) { toolpaths = null; return }
        if (pathVbo == 0) pathVbo = genBuffer()
        val data = tp.vertexData.duplicate().order(ByteOrder.nativeOrder())
        data.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, pathVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, tp.vertexCount * Toolpaths.BYTES_PER_VERTEX, data, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun buildBed() {
        // Grid every 10 mm over the printable area (every 50 mm brighter). Vertex: xyz + rgba bytes.
        val lines = ArrayList<FloatArray>()
        var gx = 0f
        while (gx <= bedX + 0.01f) { lines.add(floatArrayOf(bed.minX + gx, bed.minY, bed.minX + gx, bed.maxY, if (gx % 50f == 0f || gx >= bedX - 0.01f) 1f else 0f)); gx += 10f }
        var gy = 0f
        while (gy <= bedY + 0.01f) { lines.add(floatArrayOf(bed.minX, bed.minY + gy, bed.maxX, bed.minY + gy, if (gy % 50f == 0f || gy >= bedY - 0.01f) 1f else 0f)); gy += 10f }
        val bb = ByteBuffer.allocateDirect(lines.size * 2 * Toolpaths.BYTES_PER_VERTEX).order(ByteOrder.nativeOrder())
        for (l in lines) {
            val c = if (l[4] > 0f) 0x55606F else 0x323A45
            for (k in 0..1) {
                bb.putFloat(l[k * 2]); bb.putFloat(l[k * 2 + 1]); bb.putFloat(0.03f)
                bb.put(((c shr 16) and 0xFF).toByte()); bb.put(((c shr 8) and 0xFF).toByte()); bb.put((c and 0xFF).toByte()); bb.put(0xFF.toByte())
            }
        }
        bb.position(0)
        bedLinesVbo = genBuffer()
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bedLinesVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, bb.capacity(), bb, GLES20.GL_STATIC_DRAW)
        bedLinesCount = lines.size * 2

        // Plain plate under the printable area (used when the printer has no bed model).
        val x0 = bed.minX; val y0 = bed.minY; val x1 = bed.maxX; val y1 = bed.maxY
        val plate = floatArrayOf(
            x0, y0, -0.1f, 0f, 0f, 1f, x1, y0, -0.1f, 0f, 0f, 1f, x1, y1, -0.1f, 0f, 0f, 1f,
            x0, y0, -0.1f, 0f, 0f, 1f, x1, y1, -0.1f, 0f, 0f, 1f, x0, y1, -0.1f, 0f, 0f, 1f,
        )
        bedPlateVbo = uploadFloats(plate)

        // Bed 3D model of the printer.
        val m = bed.mesh
        if (m != null && m.size >= 9) {
            bedMeshVbo = uploadFloats(withNormals(m))
            bedMeshCount = m.size / 3
        }

        // Texture quad (logo and markings of the bed).
        val tex = bed.texture
        val r = bed.textureRect
        if (tex != null && r != null) {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            texId = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, tex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            // image top = back of the bed (max Y)
            val q = floatArrayOf(
                r[0], r[1], 0.02f, 0f, 1f, r[2], r[1], 0.02f, 1f, 1f, r[2], r[3], 0.02f, 1f, 0f,
                r[0], r[1], 0.02f, 0f, 1f, r[2], r[3], 0.02f, 1f, 0f, r[0], r[3], 0.02f, 0f, 0f,
            )
            texQuadVbo = uploadFloats(q)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun uploadFloats(a: FloatArray): Int {
        val fb = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(a).position(0)
        val id = genBuffer()
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, a.size * 4, fb, GLES20.GL_STATIC_DRAW)
        return id
    }

    /** Triangle soup (xyz) -> interleaved xyz + flat normal. */
    private fun withNormals(tri: FloatArray): FloatArray {
        val n = tri.size / 9
        val out = FloatArray(n * 18)
        for (t in 0 until n) {
            val o = t * 9
            val ux = tri[o + 3] - tri[o]; val uy = tri[o + 4] - tri[o + 1]; val uz = tri[o + 5] - tri[o + 2]
            val vx = tri[o + 6] - tri[o]; val vy = tri[o + 7] - tri[o + 1]; val vz = tri[o + 8] - tri[o + 2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 0f) { nx /= len; ny /= len; nz /= len }
            for (k in 0 until 3) {
                val d = t * 18 + k * 6
                out[d] = tri[o + k * 3]; out[d + 1] = tri[o + k * 3 + 1]; out[d + 2] = tri[o + k * 3 + 2]
                out[d + 3] = nx; out[d + 4] = ny; out[d + 5] = nz
            }
        }
        return out
    }

    // ---- drawing ----------------------------------------------------------------------------

    private fun drawMeshBuffer(vbo: Int, count: Int, r: Float, g: Float, b: Float, alpha: Float) {
        GLES20.glUseProgram(meshProgram)
        val aPos = GLES20.glGetAttribLocation(meshProgram, "aPos")
        val aNor = GLES20.glGetAttribLocation(meshProgram, "aNor")
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram, "uMVP"), 1, false, mvp, 0)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(meshProgram, "uColor"), r, g, b, alpha)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, 0)
        GLES20.glEnableVertexAttribArray(aNor)
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 24, 12)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNor)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawLineBuffer(vbo: Int, first: Int, count: Int, dim: Float) {
        if (count <= 0) return
        GLES20.glUseProgram(lineProgram)
        val aPos = GLES20.glGetAttribLocation(lineProgram, "aPos")
        val aCol = GLES20.glGetAttribLocation(lineProgram, "aCol")
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "uMVP"), 1, false, mvp, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(lineProgram, "uDim"), dim)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, Toolpaths.BYTES_PER_VERTEX, 0)
        GLES20.glEnableVertexAttribArray(aCol)
        GLES20.glVertexAttribPointer(aCol, 4, GLES20.GL_UNSIGNED_BYTE, true, Toolpaths.BYTES_PER_VERTEX, 12)
        GLES20.glDrawArrays(GLES20.GL_LINES, first, count)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aCol)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawBed() {
        if (bedMeshCount > 0) {
            if (light) drawMeshBuffer(bedMeshVbo, bedMeshCount, 0.74f, 0.76f, 0.79f, 1f)
            else drawMeshBuffer(bedMeshVbo, bedMeshCount, 0.17f, 0.19f, 0.22f, 1f)
        } else {
            if (light) drawMeshBuffer(bedPlateVbo, 6, 0.80f, 0.82f, 0.85f, 1f)
            else drawMeshBuffer(bedPlateVbo, 6, 0.105f, 0.13f, 0.16f, 1f)
        }
        drawLineBuffer(bedLinesVbo, 0, bedLinesCount, if (light) 0.75f else 1f)
        if (texId != 0) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            GLES20.glUseProgram(texProgram)
            val aPos = GLES20.glGetAttribLocation(texProgram, "aPos")
            val aUv = GLES20.glGetAttribLocation(texProgram, "aUv")
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(texProgram, "uMVP"), 1, false, mvp, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(texProgram, "uTex"), 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, texQuadVbo)
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 20, 0)
            GLES20.glEnableVertexAttribArray(aUv)
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 20, 12)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
            GLES20.glDisableVertexAttribArray(aPos)
            GLES20.glDisableVertexAttribArray(aUv)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    private fun drawMesh(alpha: Float) {
        val c = if (meshOutOfBed) floatArrayOf(0.85f, 0.35f, 0.3f) else if (light) floatArrayOf(0.42f, 0.47f, 0.55f) else meshColor
        if (alpha < 1f) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
        }
        drawMeshBuffer(meshVbo, meshVertexCount, c[0], c[1], c[2], alpha)
        if (alpha < 1f) {
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    private fun drawToolpaths() {
        val tp = toolpaths ?: return
        val top = min(maxLayer, tp.layerCount - 1).coerceAtLeast(0)
        GLES20.glLineWidth(2f)
        if (singleLayer) {
            val s = tp.layerStart(top)
            drawLineBuffer(pathVbo, s, tp.layerEnds[top] - s, 1f)
        } else {
            val s = tp.layerStart(top)
            drawLineBuffer(pathVbo, 0, s, 0.8f)
            drawLineBuffer(pathVbo, s, tp.layerEnds[top] - s, 1.25f)
        }
        GLES20.glLineWidth(1f)
    }

    // ---- GL helpers -------------------------------------------------------------------------

    private fun genBuffer(): Int {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        return ids[0]
    }

    private fun shader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    private fun program(vs: String, fs: String): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        return p
    }

    companion object {
        private const val MESH_VS = """
            uniform mat4 uMVP;
            attribute vec3 aPos;
            attribute vec3 aNor;
            varying vec3 vNor;
            void main() { vNor = aNor; gl_Position = uMVP * vec4(aPos, 1.0); }
        """
        private const val MESH_FS = """
            precision mediump float;
            uniform vec4 uColor;
            varying vec3 vNor;
            void main() {
                vec3 n = normalize(vNor);
                if (!gl_FrontFacing) n = -n;
                float d1 = max(dot(n, normalize(vec3(0.4, -0.6, 0.7))), 0.0);
                float d2 = max(dot(n, normalize(vec3(-0.6, 0.5, 0.3))), 0.0) * 0.35;
                float l = 0.3 + 0.62 * d1 + d2;
                gl_FragColor = vec4(uColor.rgb * l, uColor.a);
            }
        """
        private const val TEX_VS = """
            uniform mat4 uMVP;
            attribute vec3 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() { vUv = aUv; gl_Position = uMVP * vec4(aPos, 1.0); }
        """
        private const val TEX_FS = """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUv;
            void main() { vec4 c = texture2D(uTex, vUv); gl_FragColor = vec4(c.rgb, c.a * 0.9); }
        """
        private const val LINE_VS = """
            uniform mat4 uMVP;
            attribute vec3 aPos;
            attribute vec4 aCol;
            varying vec4 vCol;
            void main() { vCol = aCol; gl_Position = uMVP * vec4(aPos, 1.0); }
        """
        private const val LINE_FS = """
            precision mediump float;
            uniform float uDim;
            varying vec4 vCol;
            void main() { gl_FragColor = vec4(min(vCol.rgb * uDim, vec3(1.0)), vCol.a); }
        """
    }
}
