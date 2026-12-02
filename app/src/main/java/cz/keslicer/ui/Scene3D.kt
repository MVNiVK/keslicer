package cz.keslicer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cz.keslicer.gcode.Toolpaths
import cz.keslicer.render.BedSpec
import cz.keslicer.render.SceneRenderer
import cz.keslicer.render.SceneView

@Composable
fun Scene3D(
    bed: BedSpec,
    bedKey: String,
    mesh: FloatArray?,
    meshVersion: Int,
    modifier: Modifier = Modifier,
    toolpaths: Toolpaths? = null,
    showToolpaths: Boolean = false,
    showMesh: Boolean = true,
    maxLayer: Int = Int.MAX_VALUE,
    singleLayer: Boolean = false,
    outOfBed: Boolean = false,
    light: Boolean = false,
) = key(bedKey) {
    val context = LocalContext.current
    val renderer = remember { SceneRenderer(bed) }
    val view = remember { SceneView(context, renderer) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(meshVersion) {
        renderer.setMesh(mesh)
        if (mesh != null && mesh.size >= 9) {
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            var i = 0
            while (i + 2 < mesh.size) {
                val x = mesh[i]; val y = mesh[i + 1]; val z = mesh[i + 2]
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
                i += 3
            }
            renderer.frame(minX, minY, minZ, maxX, maxY, maxZ)
        }
        view.requestRender()
    }

    LaunchedEffect(toolpaths) {
        renderer.setToolpaths(toolpaths)
        view.requestRender()
    }

    SideEffect {
        renderer.showToolpaths = showToolpaths
        renderer.showMesh = showMesh
        renderer.maxLayer = maxLayer
        renderer.singleLayer = singleLayer
        renderer.meshOutOfBed = outOfBed
        renderer.light = light
        view.requestRender()
    }

    AndroidView(factory = { view }, modifier = modifier)
}
