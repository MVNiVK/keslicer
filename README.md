# KE Slicer – slicer pro Android postavený na jádru PrusaSliceru

Aplikace pro Android, která připraví 3D model k tisku přímo v telefonu: výběr tiskárny (Creality, Bambu Lab),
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
- **Export**: uložení G-code (na USB flash / microSD přes OTG, do Stažených…) a sdílení.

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

## Tiskárny

V aplikaci je 66 tiskáren s tryskou 0,4 mm – 57 od Creality (Ender, K1, K2, CR, Hi, Sermoon…) a 9 od Bambu Lab
(A1, A1 mini, P1P, P1S, P2S, X1, X1 Carbon, X1E, H2S). Profily vznikly převodem **oficiálních profilů výrobců**,
které Creality a Bambu Lab dodávají do OrcaSliceru (`resources/profiles/Creality` a `BBL`):

- tiskárna: tvar a velikost podložky, výška, firmware, limity os, retrakce, z-hop, start/end G-code a G-code při
  změně vrstvy (proměnné OrcaSliceru přeložené na proměnné PrusaSliceru),
- výchozí tisk „0.20mm Standard“: rychlosti, zrychlení, šířky čar, počet stěn a vrstev,
- materiály PLA, PETG, TPU, ABS, ASA z profilů výrobce (teploty, ventilátor, max. průtok, průtokový koeficient),
- 3D model podložky (bez log a fotek výrobců – ty se s `--branding` dají vygenerovat jen pro vlastní použití).

Start G-code všech tiskáren je ověřený parserem G-code ze samotného PrusaSliceru (`tools/validator`).
Vynechané jsou Bambu Lab H2D, H2D Pro, H2C, X2D a A2L – jejich start G-code potřebuje proměnné pro více trysek,
které PrusaSlicer nemá. Profily „Kvalita“ a „Rychlý“ jsou odvozené od oficiálního „Standard“.
Náhledové obrázky pro displej tiskárny (thumbnails) zatím aplikace negeneruje.

Bambu Lab: G-code se tiskne z microSD karty přes displej tiskárny (obyčejný `.gcode`, ne `.gcode.3mf`).

Přegenerování databáze (např. po aktualizaci OrcaSliceru):

```
git clone --depth 1 https://github.com/SoftFever/OrcaSlicer.git /tmp/orca
python3 tools/gen_printers.py /tmp/orca/resources/profiles app/src/main/assets/printers --validator <cesta k validátoru>
```

S `--branding` navíc potřebuje `rsvg-convert` a Python s knihovnou Pillow. Validátor (`tools/validator`) se překládá proti zdrojákům
PrusaSliceru.

## Struktura projektu

```
app/                     Android aplikace (Kotlin, Jetpack Compose, OpenGL ES 2.0)
  engine/NativeSlicer.kt   JNI rozhraní k jádru
  profile/                 databáze tiskáren, nastavení tisku → konfigurace PrusaSliceru (.ini)
  assets/printers/         profily tiskáren, modely a textury podložek, obrázky
  gcode/                   čtení G-code pro náhled vrstev
  render/                  3D náhled (podložka, model, dráhy)
  ui/                      obrazovky
native/
  CMakeLists.txt           sestavení libslic3r bez GUI pro Android
  jni/slicer_jni.cpp       most mezi aplikací a libslic3r
  cmake/                   toolchain pro Android NDK (arm64-v8a, Android 9+)
tools/
  gen_printers.py          převod oficiálních profilů Creality / Bambu Lab
  validator/               kontrola start G-code parserem PrusaSliceru
scripts/
  fetch_prusaslicer.sh     stáhne PrusaSlicer a upraví recepty závislostí pro Android
  build_deps.sh            zkompiluje závislosti (Boost, TBB, CGAL, OpenVDB, z3…)
  build_native.sh          zkompiluje libkeslicer.so a vloží ho do aplikace
.github/workflows/build.yml  sestavení v GitHub Actions
```

Lokální sestavení na Linuxu: nastav `ANDROID_NDK_HOME`, spusť skripty ve složce `scripts/` v uvedeném
pořadí a pak `./gradlew assembleRelease`.

## Google Play

Workflow kromě APK sestaví i **App Bundle (AAB)** pro Google Play (artefakt `KESlicer-GooglePlay-bundle`).
Číslo verze roste s každým během (`versionCode = 100 + číslo běhu`).

Podepisování: když jsou v repozitáři nastavená tajemství (Settings → Secrets and variables → Actions)

| Název | Obsah |
|---|---|
| `PLAY_UPLOAD_KEYSTORE_BASE64` | nahrávací klíč (.jks) zakódovaný v Base64 |
| `PLAY_UPLOAD_KEYSTORE_PASSWORD` | heslo ke klíči |
| `PLAY_UPLOAD_KEY_ALIAS` | `upload` |

podepíše se jím APK i AAB. Bez nich se použije dočasný ladicí klíč, se kterým Google Play balíček nepřijme.
V Play Console zapni *Play App Signing* – Google pak aplikaci pro uživatele podepisuje vlastním klíčem a ztracený
nahrávací klíč jde nechat vyměnit.

Zásady ochrany osobních údajů: [PRIVACY.md](PRIVACY.md).

## Licence

Projekt je pod licencí **GNU AGPL v3** (soubor `LICENSE`), stejně jako PrusaSlicer, jehož jádro používá.
Pokud aplikaci komukoliv dáš nebo zveřejníš, musíš zpřístupnit i její zdrojový kód.
PrusaSlicer © Prusa Research a přispěvatelé, <https://github.com/prusa3d/PrusaSlicer>.
Profily tiskáren vycházejí z OrcaSliceru (AGPL v3), <https://github.com/SoftFever/OrcaSlicer>.

KE Slicer je neoficiální aplikace, není spojená se společnostmi Creality ani Bambu Lab. Názvy tiskáren slouží
jen k určení kompatibility a patří jejich vlastníkům.
