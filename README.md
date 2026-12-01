# KE Slicer – slicer pro Android postavený na jádru PrusaSliceru

Aplikace pro Android, která připraví 3D model k tisku na **Creality Ender 3 V3 KE** přímo v telefonu:
import modelu, úpravy na podložce, nastavení tisku, slicování, náhled vrstev a export G-code.

Slicování dělá **libslic3r**, tedy jádro PrusaSliceru (verze v souboru `PRUSASLICER_VERSION`).
Do Androidu je zkompilované nativně, takže výsledný G-code je stejný, jako by vznikl v PrusaSliceru na PC.

## Co umí

- **Import**: STL, 3MF, OBJ, AMF ze souborů, z Disku nebo přes „Otevřít v…“ ze správce souborů a prohlížeče.
- **Příprava**: 3D náhled na podložce 220 × 220 mm (otáčení, zoom, posun prsty), měřítko, otáčení po 90°/45°,
  automatické položení na podložku a vycentrování, upozornění při přesahu tiskové plochy.
- **Nastavení tisku**:
  - materiál PLA, PETG, TPU, ABS, ASA s předvolbami (teploty, ventilátor, retrakce, max. průtok),
  - výška vrstvy, první vrstva, obvody, horní a spodní vrstvy, šev,
  - výplň (hustota, vzor), podpory (organické, přiléhavé, mřížka), skirt a lem,
  - rychlostní profily Kvalita / Standard / Rychlý (až 500 mm/s, 8000 mm/s²), žehlení, spirálová váza,
  - **Expert**: libovolný parametr PrusaSliceru ve tvaru `klíč = hodnota`.
- **Slicování** s průběhem a možností zrušit.
- **Náhled vrstev**: dráhy trysky v 3D, barevně podle typu (obvod, výplň, podpory…), posuvník vrstev,
  čas tisku a spotřeba filamentu v gramech a metrech.
- **Export**: uložení G-code (na USB flash přes OTG, do Stažených…), sdílení, nebo odeslání do tiskárny
  přes Wi-Fi (Moonraker, viz níže).

## Jak získat APK (bez instalace čehokoliv na PC)

APK sestaví zdarma **GitHub Actions**:

1. Na <https://github.com/new> si založ repozitář (klidně veřejný, licence to stejně vyžaduje).
2. Nahraj do něj obsah tohoto ZIPu (rozbal ho a celou složku přetáhni na stránku repozitáře
   *Add file → Upload files*). Složka `.github` musí být nahraná taky – pokud ji prohlížeč vynechá,
   vytvoř soubor ručně přes *Add file → Create new file* s cestou `.github/workflows/build.yml`
   a vlož do něj obsah stejnojmenného souboru ze ZIPu.
3. Otevři záložku **Actions**. Spustí se dvě úlohy:
   - **app-only** (asi 5 minut) – aplikace bez slicovacího jádra, jen na vyzkoušení rozhraní,
   - **full** (napoprvé 2–3 hodiny, pak výrazně rychleji díky cache) – kompletní aplikace s PrusaSlicerem.
4. Po doběhnutí klikni na běh a dole v sekci **Artifacts** stáhni `KESlicer-release`. Uvnitř je APK.
5. APK nainstaluj v telefonu (povol instalaci z neznámých zdrojů).

Když některý krok skončí chybou, otevři ho, zkopíruj posledních ~100 řádků logu a pošli je –
chyby v buildu se opravují podle logu.

## Odeslání do tiskárny přes Wi-Fi

Tlačítka *Nahrát* a *Nahrát a tisknout* používají API **Moonraker** (port 7125). Na Ender 3 V3 KE
ho zprovozníš rootnutím tiskárny v nastavení a instalací Moonrakeru + Fluidd/Mainsail, například
přes *Creality Helper Script*. Bez Moonrakeru ulož G-code na USB flash disk a tisk spusť z displeje.

## Profil tiskárny

Profil vychází z **oficiálního profilu Creality** pro Ender-3 V3 KE (tryska 0,4 mm), který Creality dodává
do OrcaSlicer / Creality Print (PrusaSlicer 2.9 ho nemá). Převzato a převedeno do formátu PrusaSliceru:

- tiskárna: plocha 220 × 220 × 245 mm, Klipper, limity os (8000 mm/s², 500 mm/s), retrakce 0,5 mm / 30 mm/s,
  z-hop 0,2 mm, wipe, oficiální start a end G-code (makro PRINTER_PARAM, automatické vyrovnání podložky 5×5,
  čisticí čára) a EXCLUDE_OBJECT,
- tisk „Standard“: šířky čar, rychlosti (stěny 200/300, výplň 300, cesty 400 mm/s), zrychlení, 4 horní/spodní vrstvy,
  kompenzace sloní nohy,
- materiály PLA, PETG, TPU, ABS, ASA: teploty, ventilátor, max. průtok, průtokový koeficient, retrakce TPU.

Profily „Kvalita“ a „Rychlý“ jsou odvozené úpravy, oficiální je jen „Standard“. Náhledové obrázky pro displej
tiskárny (thumbnails) zatím aplikace negeneruje. Vše jde přepsat v sekci *Expert*.

## Struktura projektu

```
app/                     Android aplikace (Kotlin, Jetpack Compose, OpenGL ES 2.0)
  engine/NativeSlicer.kt   JNI rozhraní k jádru
  profile/                 nastavení tisku → konfigurace PrusaSliceru (.ini)
  gcode/                   čtení G-code pro náhled vrstev
  render/                  3D náhled (podložka, model, dráhy)
  printer/                 nahrání do tiskárny (Moonraker)
  ui/                      obrazovky
native/
  CMakeLists.txt           sestavení libslic3r bez GUI pro Android
  jni/slicer_jni.cpp       most mezi aplikací a libslic3r
  cmake/                   toolchain pro Android NDK (arm64-v8a, Android 9+)
scripts/
  fetch_prusaslicer.sh     stáhne PrusaSlicer a upraví recepty závislostí pro Android
  build_deps.sh            zkompiluje závislosti (Boost, TBB, CGAL, OpenVDB, z3…)
  build_native.sh          zkompiluje libkeslicer.so a vloží ho do aplikace
.github/workflows/build.yml  sestavení v GitHub Actions
```

Lokální sestavení na Linuxu: nastav `ANDROID_NDK_HOME`, spusť skripty ve složce `scripts/` v uvedeném
pořadí a pak `./gradlew assembleRelease`.

## Licence

Projekt je pod licencí **GNU AGPL v3** (soubor `LICENSE`), stejně jako PrusaSlicer, jehož jádro používá.
Pokud aplikaci komukoliv dáš nebo zveřejníš, musíš zpřístupnit i její zdrojový kód.
PrusaSlicer © Prusa Research a přispěvatelé, <https://github.com/prusa3d/PrusaSlicer>.
