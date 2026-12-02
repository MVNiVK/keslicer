package cz.keslicer.engine

/**
 * JNI bindings to PrusaSlicer's slicing core (libslic3r), implemented in native/jni/slicer_jni.cpp.
 * All functions returning String return JSON.
 */
object NativeSlicer {

    /** Error from loading the native library, or null when it is available. */
    val loadError: String? = try {
        System.loadLibrary("keslicer")
        null
    } catch (t: Throwable) {
        t.message ?: t.toString()
    }

    val available: Boolean get() = loadError == null

    @JvmStatic external fun nativeVersion(): String
    @JvmStatic external fun nativeInit(dataDir: String, tempDir: String, resourcesDir: String)
    @JvmStatic external fun nativeSetBed(minX: Double, minY: Double, maxX: Double, maxY: Double, maxHeight: Double)
    @JvmStatic external fun nativeLoadModel(path: String): String
    @JvmStatic external fun nativeSetTransform(scale: Double, rotX: Double, rotY: Double, rotZ: Double): String
    @JvmStatic external fun nativeGetMesh(): FloatArray
    @JvmStatic external fun nativeSlice(iniPath: String, outputPath: String): String
    @JvmStatic external fun nativeCancel()
    @JvmStatic external fun nativeGetProgress(): Int
    @JvmStatic external fun nativeGetStatus(): String
}
