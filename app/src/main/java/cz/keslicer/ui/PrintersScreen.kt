package cz.keslicer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.keslicer.AppViewModel
import cz.keslicer.profile.PrinterProfile
import cz.keslicer.ui.theme.C

/** Printer picker: official Creality and Bambu Lab profiles, with search. */
@Composable
fun PrintersScreen(vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    val all = vm.printerRepo.printers
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
    val brands = shown.groupBy { it.brand }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = C.Muted) },
                placeholder = { Text("Hledat tiskárnu (např. K1, A1, Ender-3)") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = C.Accent, unfocusedBorderColor = C.Border,
                    focusedTextColor = C.Text, unfocusedTextColor = C.Text, cursorColor = C.Accent,
                    focusedContainerColor = C.Surface2, unfocusedContainerColor = C.Surface2,
                ),
            )
        }
        item {
            Text(
                "Profily převzaté z oficiálních profilů výrobců (Creality, Bambu Lab) pro trysku 0,4 mm.",
                fontSize = 12.sp, color = C.Muted,
            )
        }
        brands.forEach { (brand, list) ->
            item(key = "h_$brand") {
                Box(Modifier.padding(top = 8.dp)) { SectionTitle("$brand (${list.size})") }
            }
            items(list, key = { it.id }) { p ->
                PrinterCard(vm, p, selected = p.id == vm.printer.id) { vm.selectPrinter(p) }
            }
        }
        if (shown.isEmpty()) {
            item { Text("Žádná tiskárna neodpovídá hledání.", color = C.Muted, fontSize = 14.sp) }
        }
    }
}

@Composable
fun PrinterCard(vm: AppViewModel, p: PrinterProfile, selected: Boolean, onClick: () -> Unit) {
    val cover = remember(p.id) { vm.printerRepo.loadBitmap(p.cover)?.asImageBitmap() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(C.Surface)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) C.Accent else C.Border, RoundedCornerShape(16.dp))
            .clickableNoRipple(onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(C.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(cover, p.name, Modifier.size(60.dp), contentScale = ContentScale.Fit)
            } else {
                Icon(Icons.Filled.Print, null, tint = C.Muted)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text("${p.sizeLabel} · ${p.firmwareLabel}", fontSize = 12.sp, color = C.Muted)
            Text("Materiály: ${p.materials.keys.joinToString(", ") { it.label }}", fontSize = 12.sp, color = C.Muted)
        }
        if (selected) Icon(Icons.Filled.CheckCircle, "Vybráno", tint = C.AccentText)
        else Icon(Icons.Filled.ChevronRight, null, tint = C.Muted)
    }
}
