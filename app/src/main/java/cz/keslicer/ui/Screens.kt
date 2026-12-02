package cz.keslicer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.keslicer.AppViewModel
import cz.keslicer.Screen
import cz.keslicer.Transform
import cz.keslicer.gcode.Feature
import cz.keslicer.profile.PrinterProfile
import cz.keslicer.profile.InfillPattern
import cz.keslicer.profile.Material
import cz.keslicer.profile.SeamPosition
import cz.keslicer.profile.SpeedProfile
import cz.keslicer.profile.SupportStyle
import cz.keslicer.profile.fmt
import cz.keslicer.ui.theme.C
import cz.keslicer.ui.theme.ThemeMode
import cz.keslicer.ui.theme.ThemeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// =============================================================================================
// Projects
// =============================================================================================

@Composable
fun HomeScreen(vm: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importUri(uri)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.AccentSoft)
                .border(BorderStroke(1.5.dp, C.Accent), RoundedCornerShape(18.dp))
                .clickableNoRipple { picker.launch(arrayOf("*/*")) }
                .padding(vertical = 26.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.FileUpload, null, tint = C.AccentText, modifier = Modifier.size(36.dp))
            Text("Importovat model", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("STL · 3MF · OBJ · AMF", fontSize = 13.sp, color = C.Muted)
        }

        SectionTitle("Tiskárna")
        PrinterCard(vm, vm.printer, selected = false) { vm.screen = Screen.Printers }
        if (!vm.engineAvailable) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = C.Danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Slicovací jádro chybí: ${vm.engineError}", fontSize = 12.sp, color = C.Danger)
            }
        }

        if (vm.recent.isNotEmpty()) {
            SectionTitle("Nedávné projekty")
            val df = remember { SimpleDateFormat("d. M. HH:mm", Locale("cs", "CZ")) }
            vm.recent.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface)
                        .border(1.dp, C.Border, RoundedCornerShape(16.dp))
                        .clickableNoRipple { vm.openRecent(p) }
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.Surface2), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ViewInAr, null, tint = C.AccentText)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(p.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.summary} · ${df.format(Date(p.time))}", fontSize = 12.sp, color = C.Muted)
                    }
                    IconButton(onClick = { vm.removeRecent(p) }) { Icon(Icons.Filled.Delete, "Smazat", tint = C.Muted) }
                }
            }
        } else {
            Text(
                "Tip: model můžeš otevřít i přímo ze správce souborů nebo prohlížeče přes „Otevřít v… KE Slicer“.",
                fontSize = 13.sp, color = C.Muted,
            )
        }
        SectionTitle("Vzhled")
        Segmented(ThemeMode.entries, vm.themeMode, { it.label }) { vm.setTheme(it) }

        SectionTitle("O aplikaci")
        AboutPanel()
    }
}

// =============================================================================================
// Prepare
// =============================================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrepareScreen(vm: AppViewModel) {
    val m = vm.model
    if (m == null) {
        EmptyState("Zatím není načtený žádný model.", "Přejít na projekty") { vm.screen = Screen.Home }
        return
    }
    var scale by remember(m.path) { mutableFloatStateOf(vm.transform.scalePercent.toFloat()) }
    val t = vm.transform

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(340.dp).background(C.Viewport)) {
            Scene3D(vm.bedSpec(), vm.printer.id, vm.mesh, vm.meshVersion, Modifier.fillMaxSize(), outOfBed = !m.fits, light = !ThemeState.dark)
            Text(
                "%.1f × %.1f × %.1f mm".format(Locale("cs", "CZ"), m.sizeX, m.sizeY, m.sizeZ),
                fontSize = 12.sp, color = C.TextDim,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(10.dp))
                    .background(C.Surface.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 6.dp),
            )
            if (!m.fits) {
                Text(
                    "Model přesahuje tiskovou plochu", fontSize = 12.sp, color = C.Bg,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(10.dp))
                        .background(C.Danger).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Otáčej jedním prstem, přibližuj roztažením dvou prstů, posouvej dvěma prsty.", fontSize = 12.sp, color = C.Muted)

            Panel {
                LabeledSlider(
                    "Měřítko", scale, 10f..400f, 0, "${scale.roundToInt()} %",
                    onChange = { scale = it },
                    onDone = { vm.applyTransform(t.copy(scalePercent = scale.roundToInt().toDouble())) },
                )
                Text("Otočit", fontSize = 14.sp, color = C.TextDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RotButton("X +90°", Modifier.weight(1f)) { vm.applyTransform(t.copy(rotX = (t.rotX + 90) % 360)) }
                    RotButton("Y +90°", Modifier.weight(1f)) { vm.applyTransform(t.copy(rotY = (t.rotY + 90) % 360)) }
                    RotButton("Z +45°", Modifier.weight(1f)) { vm.applyTransform(t.copy(rotZ = (t.rotZ + 45) % 360)) }
                }
                OutlinedButton(
                    onClick = { scale = 100f; vm.applyTransform(Transform()) },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.RestartAlt, null, tint = C.TextDim)
                    Spacer(Modifier.width(8.dp))
                    Text("Obnovit původní polohu a velikost", color = C.TextDim)
                }
            }

            Panel {
                Text(m.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${m.objects} ${if (m.objects == 1) "objekt" else "objekty"} · ${"%,d".format(Locale("cs", "CZ"), m.triangles)} trojúhelníků",
                    fontSize = 12.sp, color = C.Muted,
                )
            }

            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Profil tisku", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.screen = Screen.Settings }) { Text("Upravit", color = C.AccentText, fontWeight = FontWeight.SemiBold) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.settings.summaryChips.forEach { Chip(it) }
                }
            }

            PrimaryButton("Slicovat", onClick = { vm.slice() }, icon = Icons.Filled.Layers, enabled = vm.engineAvailable)
        }
    }
}

@Composable
private fun RotButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(C.Surface2).clickableNoRipple(onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.TextDim) }
}

// =============================================================================================
// Settings
// =============================================================================================

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s = vm.settings
    fun upd(f: (cz.keslicer.profile.PrintSettings) -> cz.keslicer.profile.PrintSettings) = vm.updateSettings(f)

    // Sliders keep a local value while dragging and commit on release.
    var infill by remember(s.infillPercent) { mutableFloatStateOf(s.infillPercent.toFloat()) }
    var brim by remember(s.brimWidth) { mutableFloatStateOf(s.brimWidth.toFloat()) }
    var fan by remember(s.fanMax) { mutableFloatStateOf(s.fanMax.toFloat()) }
    var custom by remember { mutableStateOf(s.customOptions) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionTitle("Materiál")
        Panel {
            val mats = Material.entries.filter { vm.printer.materials.isEmpty() || it in vm.printer.materials }
            Segmented(mats, s.material, { it.label }) { m -> vm.selectMaterial(m) }
            Text(s.material.note, fontSize = 12.sp, color = C.Muted)
            Text("Profil výrobce: ${vm.printer.preset(s.material).profile}", fontSize = 12.sp, color = C.Muted)
            Stepper("Tryska – 1. vrstva", s.nozzleFirst, 170..300, " °C") { v -> upd { it.copy(nozzleFirst = v) } }
            Stepper("Tryska", s.nozzle, 170..300, " °C") { v -> upd { it.copy(nozzle = v) } }
            Stepper("Podložka – 1. vrstva", s.bedFirst, 0..110, " °C") { v -> upd { it.copy(bedFirst = v) } }
            Stepper("Podložka", s.bed, 0..110, " °C") { v -> upd { it.copy(bed = v) } }
            LabeledSlider("Max. ventilátor", fan, 0f..100f, 19, "${fan.roundToInt()} %",
                onChange = { fan = it }, onDone = { upd { it.copy(fanMax = fan.roundToInt()) } })
        }

        SectionTitle("Kvalita")
        Panel {
            Text("Výška vrstvy (mm)", fontSize = 13.sp, color = C.Muted)
            Segmented(listOf(0.08, 0.12, 0.16, 0.20, 0.24, 0.28), s.layerHeight, { fmt(it, 2) }) { v -> upd { it.copy(layerHeight = v) } }
            Text("První vrstva (mm)", fontSize = 13.sp, color = C.Muted)
            Segmented(listOf(0.16, 0.20, 0.24, 0.28), s.firstLayerHeight, { fmt(it, 2) }) { v -> upd { it.copy(firstLayerHeight = v) } }
            Stepper("Počet obvodů", s.perimeters, 1..10) { v -> upd { it.copy(perimeters = v) } }
            Stepper("Horní plné vrstvy", s.topLayers, 0..20) { v -> upd { it.copy(topLayers = v) } }
            Stepper("Spodní plné vrstvy", s.bottomLayers, 0..20) { v -> upd { it.copy(bottomLayers = v) } }
            Text("Šev", fontSize = 13.sp, color = C.Muted)
            Segmented(SeamPosition.entries, s.seam, { it.label }) { v -> upd { it.copy(seam = v) } }
        }

        SectionTitle("Výplň")
        Panel {
            LabeledSlider("Hustota výplně", infill, 0f..100f, 19, "${infill.roundToInt()} %",
                onChange = { infill = it }, onDone = { upd { it.copy(infillPercent = infill.roundToInt()) } })
            Segmented(InfillPattern.entries.take(3), s.infillPattern, { it.label }) { v -> upd { it.copy(infillPattern = v) } }
            Segmented(InfillPattern.entries.drop(3), s.infillPattern, { it.label }) { v -> upd { it.copy(infillPattern = v) } }
        }

        SectionTitle("Podpory")
        Panel {
            ToggleRow("Generovat podpory", "Automaticky pod převisy", s.supports) { v -> upd { it.copy(supports = v) } }
            if (s.supports) {
                Segmented(SupportStyle.entries, s.supportStyle, { it.label }) { v -> upd { it.copy(supportStyle = v) } }
                ToggleRow("Jen z podložky", "Podpory nebudou stát na modelu", s.supportsBuildPlateOnly) { v -> upd { it.copy(supportsBuildPlateOnly = v) } }
                Stepper("Úhel převisu (0 = auto)", s.supportThreshold, 0..89, "°") { v -> upd { it.copy(supportThreshold = v) } }
            }
        }

        SectionTitle("Přilnavost")
        Panel {
            Stepper("Smyčky obrysu (skirt)", s.skirtLoops, 0..5) { v -> upd { it.copy(skirtLoops = v) } }
            LabeledSlider("Lem (brim)", brim, 0f..15f, 14, if (brim < 0.5f) "vypnuto" else "${brim.roundToInt()} mm",
                onChange = { brim = it }, onDone = { upd { it.copy(brimWidth = brim.roundToInt().toDouble()) } })
        }

        SectionTitle("Rychlost")
        Panel {
            Segmented(SpeedProfile.entries, s.speed, { it.label }) { v -> upd { it.copy(speed = v) } }
            Text(s.speed.note, fontSize = 12.sp, color = C.Muted)
        }

        SectionTitle("Speciální")
        Panel {
            ToggleRow("Žehlení horních ploch", "Hladší horní povrch, delší tisk", s.ironing) { v -> upd { it.copy(ironing = v) } }
            ToggleRow("Spirálová váza", "Jedna stěna, bez výplně a víka", s.spiralVase) { v -> upd { it.copy(spiralVase = v) } }
        }

        SectionTitle("Expert – libovolné parametry PrusaSliceru")
        Panel {
            Text(
                "Jeden parametr na řádek ve tvaru klíč = hodnota (názvy jako v PrusaSliceru, např. „fuzzy_skin = external“). Přepíše vše výše.",
                fontSize = 12.sp, color = C.Muted,
            )
            OutlinedTextField(
                value = custom, onValueChange = { custom = it },
                modifier = Modifier.fillMaxWidth().height(140.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = C.Text),
                placeholder = { Text("wall_transition_angle = 10", fontFamily = FontFamily.Monospace, fontSize = 13.sp) },
                colors = fieldColors(),
            )
            SecondaryButton("Uložit parametry", onClick = { upd { it.copy(customOptions = custom) }; vm.toast("Parametry uloženy.") })
        }

        PrimaryButton("Hotovo", onClick = { vm.screen = Screen.Prepare })
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = C.Accent, unfocusedBorderColor = C.Border,
    focusedTextColor = C.Text, unfocusedTextColor = C.Text, cursorColor = C.Accent,
    focusedContainerColor = C.Surface2, unfocusedContainerColor = C.Surface2,
)

// =============================================================================================
// Slicing
// =============================================================================================

@Composable
fun SlicingScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("${vm.sliceProgress} %", fontSize = 56.sp, fontWeight = FontWeight.Bold, color = C.AccentText)
        Spacer(Modifier.height(18.dp))
        LinearProgressIndicator(
            progress = { vm.sliceProgress / 100f },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
            color = C.AccentText, trackColor = C.Surface2,
        )
        Spacer(Modifier.height(18.dp))
        Text(vm.sliceStatus, fontSize = 15.sp, color = C.TextDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("Slicuje jádro PrusaSliceru přímo v telefonu.", fontSize = 12.sp, color = C.Muted)
        Spacer(Modifier.height(32.dp))
        SecondaryButton("Zrušit", onClick = { vm.cancelSlice() })
    }
}

// =============================================================================================
// Preview
// =============================================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewScreen(vm: AppViewModel) {
    val r = vm.result
    val tp = vm.toolpaths
    if (r == null) {
        EmptyState("Model zatím není naslicovaný.", "Zpět na přípravu") { vm.screen = Screen.Prepare }
        return
    }
    val layers = tp?.layerCount ?: 0
    var layer by remember(tp) { mutableIntStateOf(layers) }
    var single by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(340.dp).background(C.Viewport)) {
            Scene3D(
                vm.bedSpec(), vm.printer.id, vm.mesh, vm.meshVersion, Modifier.fillMaxSize(),
                toolpaths = tp, showToolpaths = true, showMesh = false,
                maxLayer = (layer - 1).coerceAtLeast(0), singleLayer = single, light = !ThemeState.dark,
            )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (tp != null && layers > 0) {
                Panel {
                    val z = tp.layerZ.getOrElse((layer - 1).coerceAtLeast(0)) { 0f }
                    LabeledSlider(
                        "Vrstva $layer / $layers", layer.toFloat(), 1f..layers.toFloat().coerceAtLeast(1.01f), 0,
                        "Z = ${fmt(z.toDouble(), 2)} mm", onChange = { layer = it.roundToInt().coerceIn(1, layers) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RotButton("−1", Modifier.weight(1f)) { layer = (layer - 1).coerceAtLeast(1) }
                        RotButton(if (single) "Všechny vrstvy" else "Jen tato vrstva", Modifier.weight(2f)) { single = !single }
                        RotButton("+1", Modifier.weight(1f)) { layer = (layer + 1).coerceAtMost(layers) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Feature.entries.filter { it in tp.featuresPresent }.forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Dot(Color(0xFF000000 or f.rgb.toLong()))
                                Spacer(Modifier.width(5.dp))
                                Text(f.label, fontSize = 11.sp, color = C.TextDim)
                            }
                        }
                    }
                }
            } else {
                Panel { Text("Náhled vrstev se nepodařilo načíst, G-code je ale hotový.", fontSize = 13.sp, color = C.Muted) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Čas tisku", formatDuration(r.printTimeSeconds).ifEmpty { r.printTime }, modifier = Modifier.weight(1f))
                StatTile(
                    "Filament", "${fmt(r.filamentGrams, 1)} g",
                    "${fmt(r.filamentMm / 1000.0, 2)} m · ${vm.settings.material.label}", Modifier.weight(1f),
                )
            }
            if (r.warnings.isNotEmpty()) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, tint = C.AccentText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upozornění", fontWeight = FontWeight.SemiBold)
                    }
                    r.warnings.forEach { Text("• $it", fontSize = 13.sp, color = C.TextDim) }
                }
            }
            PrimaryButton("Pokračovat k exportu", onClick = { vm.screen = Screen.Export }, icon = Icons.Filled.ChevronRight)
        }
    }
}

// =============================================================================================
// Export
// =============================================================================================

@Composable
fun ExportScreen(vm: AppViewModel) {
    val r = vm.result
    val context = LocalContext.current
    if (r == null) {
        EmptyState("Nejdřív model naslicuj.", "Zpět na přípravu") { vm.screen = Screen.Prepare }
        return
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-gcode")) { uri ->
        if (uri != null) vm.saveGcodeTo(uri)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Surface)
                .border(1.dp, C.Border, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(C.AccentSoft)
                    .border(1.dp, C.Accent, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("GCODE", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = C.AccentText) }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(r.gcode.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${fmt(r.gcode.length() / 1_048_576.0, 1)} MB · ${formatDuration(r.printTimeSeconds)} · ${fmt(r.filamentGrams, 1)} g",
                    fontSize = 12.sp, color = C.Muted,
                )
            }
        }

        PrimaryButton("Uložit G-code (USB, Stažené…)", onClick = { saver.launch(r.gcode.name) }, icon = Icons.Filled.Download)
        SecondaryButton("Sdílet", onClick = { vm.shareIntent()?.let { context.startActivity(it) } }, icon = Icons.Filled.Share)

        Panel {
            Text("Jak tisknout", fontWeight = FontWeight.SemiBold)
            Text(
                if (vm.printer.brand == "Bambu Lab")
                    "Ulož G-code na microSD kartu tiskárny a spusť tisk z jejího displeje. Tiskne se z filamentu, který je zrovna zavedený."
                else
                    "Ulož G-code na USB flash disk nebo kartu (k telefonu přes OTG redukci) a spusť tisk z displeje tiskárny.",
                fontSize = 13.sp, color = C.TextDim,
            )
            Text("G-code je připravený pro ${vm.printer.name}. Na jinou tiskárnu ho neposílej.", fontSize = 12.sp, color = C.Muted)
        }
    }
}

// =============================================================================================

const val SOURCE_URL = "https://github.com/MVNiVK/keslicer"
const val PRIVACY_URL = "https://github.com/MVNiVK/keslicer/blob/main/PRIVACY.md"

@Composable
fun AboutPanel() {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
    Panel {
        Text("KE Slicer $version", fontWeight = FontWeight.SemiBold)
        Text(
            "Neoficiální aplikace. Není spojená se společnostmi Creality ani Bambu Lab, jejich názvy tiskáren slouží jen k určení, pro kterou tiskárnu je G-code.",
            fontSize = 12.sp, color = C.Muted,
        )
        Text(
            "Slicovací jádro: PrusaSlicer © Prusa Research a přispěvatelé. Profily tiskáren vycházejí z profilů výrobců v OrcaSliceru. Aplikace i obě převzaté části jsou pod licencí GNU AGPL v3.",
            fontSize = 12.sp, color = C.Muted,
        )
        Text("Aplikace nic neodesílá a nepotřebuje internet.", fontSize = 12.sp, color = C.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { uri.openUri(SOURCE_URL) }) { Text("Zdrojový kód", color = C.AccentText) }
            TextButton(onClick = { uri.openUri(PRIVACY_URL) }) { Text("Ochrana soukromí", color = C.AccentText) }
        }
    }
}

@Composable
fun EmptyState(text: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(text, color = C.TextDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        SecondaryButton(action, onClick = onAction, icon = Icons.Filled.PlayArrow)
    }
}

fun formatDuration(seconds: Double): String {
    if (seconds <= 0) return ""
    val total = seconds.roundToInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    return if (h > 0) "$h h $m min" else "$m min"
}
