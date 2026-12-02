#!/usr/bin/env python3
"""
Generates app/src/main/assets/printers/ from the official printer profiles that Creality and
Bambu Lab ship in OrcaSlicer (resources/profiles/Creality, resources/profiles/BBL).

For every printer with a 0.4 mm nozzle it produces:
  * PrusaSlicer configuration keys (bed, limits, retraction, start/end/layer G-code, speeds,
    accelerations, line widths of the default 0.20 mm process),
  * material presets (PLA, PETG, TPU, ABS, ASA) from the vendor's filament profiles,
  * the 3D model and texture of the print bed and a cover picture.

OrcaSlicer placeholders in the G-code are translated to PrusaSlicer ones. With --validator the
G-code of every printer is checked by PrusaSlicer's own PlaceholderParser; printers that fail
are left out and listed.

usage: gen_printers.py <OrcaSlicer/resources/profiles> <output dir> [--validator path] [--branding]

Without --branding the vendors' bed textures (logos) and printer photos are left out – the build
published on Google Play must not carry other companies' trademarks.
"""
import glob
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile

MATERIALS = ["PLA", "PETG", "TPU", "ABS", "ASA"]
VENDORS = {"Creality": "Creality", "BBL": "Bambu Lab"}

# ----------------------------------------------------------------------------------------------
# profile loading with inheritance
# ----------------------------------------------------------------------------------------------

class Profiles:
    def __init__(self, root):
        self.root = root
        self.idx = {}
        self.files = {}
        for vendor in VENDORS:
            for kind in ("machine", "process", "filament"):
                for f in glob.glob(f"{root}/{vendor}/{kind}/**/*.json", recursive=True):
                    try:
                        d = json.load(open(f, encoding="utf-8"))
                    except Exception:
                        continue
                    if "name" in d:
                        self.idx[(vendor, kind, d["name"])] = d
                        self.files[(vendor, kind, d["name"])] = f

    def load(self, vendor, kind, name, depth=0):
        d = self.idx.get((vendor, kind, name))
        if d is None or depth > 20:
            return {}
        out = {}
        if d.get("inherits"):
            out.update(self.load(vendor, kind, d["inherits"], depth + 1))
        out.update(d)
        return out


def first(v, default=None):
    if isinstance(v, list):
        v = v[0] if v else default
    if v in (None, "", "nil"):
        return default
    return v


def num(v, default=None):
    v = first(v, None)
    if v is None:
        return default
    try:
        return float(str(v).rstrip("%"))
    except ValueError:
        return default


def fmt(x):
    if isinstance(x, float):
        s = f"{x:.4f}".rstrip("0").rstrip(".")
        return s if s else "0"
    return str(x)

# ----------------------------------------------------------------------------------------------
# G-code placeholder translation OrcaSlicer -> PrusaSlicer
# ----------------------------------------------------------------------------------------------

# Values fixed at generation time (they describe the printer's state, which PrusaSlicer does not model).
STATIC = {
    "curr_bed_type": '"Textured PEI Plate"',
    "scan_first_layer": "false",
    "print_sequence": '"by layer"',
    "timelapse_type": "0",
    "is_all_bbl_filament": "false",
    "has_tpu_in_first_layer": "false",
    "cooling_filter_enabled": "false",
    "hold_chamber_temp_for_flat_print": "false",
    "spiral_mode": "spiral_vase",
    "min_vitrification_temperature": "55",
    "initial_nozzle_id": "0",
    "current_nozzle_id": "0",
}

RENAME = {
    "nozzle_temperature_initial_layer": "first_layer_temperature",
    "nozzle_temperature": "temperature",
    "bed_temperature_initial_layer": "first_layer_bed_temperature",
    "hot_plate_temp_initial_layer": "first_layer_bed_temperature",
    "hot_plate_temp": "bed_temperature",
    "printable_height": "max_print_height",
    "initial_no_support_extruder": "initial_extruder",
    "initial_layer_print_height": "first_layer_height",
    "retraction_length": "retract_length",
    "z_hop": "retract_lift",
    "outer_wall_acceleration": "external_perimeter_acceleration",
    "max_print_z": "max_print_height",
    "flush_temperatures": "temperature",
    "initial_no_support_filament_id": "initial_extruder",
    "initial_filament_id": "initial_extruder",
    "current_filament_id": "current_extruder",
    "nozzle_diameter_at_nozzle_id": "nozzle_diameter",
    "overall_chamber_temperature": "chamber_temperature",
    "flush_volumetric_speeds": "filament_max_volumetric_speed",
}


def translate_gcode(g, outer_wall_volumetric_speed):
    def fix_expr(expr):
        # string literals stay untouched
        parts = re.split(r'("[^"]*")', expr)
        for i in range(0, len(parts), 2):
            p = parts[i]
            p = re.sub(r"\bbed_temperature_initial_layer_single\b", "first_layer_bed_temperature[0]", p)
            p = re.sub(r"\bfirst_layer_center_no_wipe_tower\[(\d)\]",
                       r"((first_layer_print_min[\1] + first_layer_print_max[\1]) / 2)", p)
            p = re.sub(r"\bouter_wall_volumetric_speed\b", fmt(outer_wall_volumetric_speed), p)
            p = re.sub(r"\boverall_chamber_temperature\b", "chamber_temperature[0]", p)
            p = re.sub(r"\bposition\[2\]", "max_layer_z", p)
            # auxiliary (chamber) fan settings of the P2S – PrusaSlicer has none, use the vendor defaults
            for aux, val in (("close_additional_fan_first_x_layers", "1"), ("additional_fan_full_speed_layer", "3"),
                             ("first_x_layer_fan_speed", "0"), ("max_additional_fan", "70"),
                             ("additional_cooling_fan_speed", "70")):
                p = re.sub(rf"\b{aux}(\s*\[[^\]]*\])?", val, p)
            for k, v in STATIC.items():
                p = re.sub(rf"\b{k}\b", v, p)
            for k, v in RENAME.items():
                p = re.sub(rf"\b{k}\b", v, p)
            # vector options used as scalars in OrcaSlicer expressions
            for vec in ("nozzle_diameter", "filament_max_volumetric_speed", "temperature", "first_layer_temperature",
                        "bed_temperature", "first_layer_bed_temperature", "retract_length", "retract_lift"):
                p = re.sub(rf"\b{vec}\b(?!\s*\[)", f"{vec}[0]", p)
            parts[i] = p
        return "".join(parts)

    # legacy [variable] / [variable_index] syntax
    def fix_square(m):
        name = m.group(1)
        if name == "bed_temperature_initial_layer_single":
            return "[first_layer_bed_temperature]"
        if name == "outer_wall_volumetric_speed":
            return fmt(outer_wall_volumetric_speed)
        if name in STATIC:
            return STATIC[name].strip('"')
        return "[" + RENAME.get(name, name) + (m.group(2) or "") + "]"

    g = re.sub(r"\{([^{}]*)\}", lambda m: "{" + fix_expr(m.group(1)) + "}", g)
    g = re.sub(r"\[([A-Za-z_][A-Za-z0-9_]*)(_\d+)?\]", fix_square, g)
    return g

# ----------------------------------------------------------------------------------------------
# bed model / texture
# ----------------------------------------------------------------------------------------------

def read_stl(path):
    data = open(path, "rb").read()
    tris = []
    if data[:5] == b"solid" and b"facet" in data[:400]:
        vs = [tuple(map(float, m)) for m in re.findall(rb"vertex\s+(\S+)\s+(\S+)\s+(\S+)", data)]
        tris = [vs[i:i + 3] for i in range(0, len(vs) - 2, 3)]
    else:
        n = struct.unpack("<I", data[80:84])[0]
        for i in range(n):
            o = 84 + i * 50 + 12
            tris.append([struct.unpack("<3f", data[o + k * 12:o + k * 12 + 12]) for k in range(3)])
    return tris


def write_bed_mesh(stl_path, out_path, bed_min, bed_max):
    """Writes the bed model as little-endian float32 triangle soup, placed on the bed, top at z = -0.05."""
    tris = read_stl(stl_path)
    xs = [v[0] for t in tris for v in t]
    ys = [v[1] for t in tris for v in t]
    zs = [v[2] for t in tris for v in t]
    sx, sy = max(xs) - min(xs), max(ys) - min(ys)
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    bed_c = ((bed_min[0] + bed_max[0]) / 2, (bed_min[1] + bed_max[1]) / 2)
    # Models centred around the origin are moved to the bed centre; corner-origin models stay.
    if abs(cx) < 0.25 * sx and abs(cy) < 0.25 * sy:
        dx, dy = bed_c
    else:
        dx, dy = 0.0, 0.0
    dz = -0.05 - max(zs)
    with open(out_path, "wb") as f:
        for t in tris:
            for v in t:
                f.write(struct.pack("<3f", v[0] + dx, v[1] + dy, v[2] + dz))
    return (min(xs) + dx, min(ys) + dy, max(xs) + dx, max(ys) + dy)


def svg_size(path):
    s = open(path, encoding="utf-8", errors="ignore").read(4000)
    m = re.search(r'viewBox="\s*([\d.\-]+)[ ,]+([\d.\-]+)[ ,]+([\d.]+)[ ,]+([\d.]+)', s)
    if m:
        return float(m.group(3)), float(m.group(4))
    w = re.search(r'width="([\d.]+)', s)
    h = re.search(r'height="([\d.]+)', s)
    return (float(w.group(1)), float(h.group(1))) if w and h else (1.0, 1.0)


def rasterize_svg(svg, png, size=1024):
    w, h = svg_size(svg)
    if w >= h:
        args = ["-w", str(size)]
    else:
        args = ["-h", str(size)]
    subprocess.run(["rsvg-convert", *args, "-o", png, svg], check=True)


def small_png(src, dst, size=256):
    from PIL import Image
    im = Image.open(src).convert("RGBA")
    im.thumbnail((size, size))
    im.save(dst, optimize=True)

# ----------------------------------------------------------------------------------------------
# conversion of one printer
# ----------------------------------------------------------------------------------------------

def width_mm(v, nozzle, default):
    if v is None:
        return default
    s = str(first(v, ""))
    if s.endswith("%"):
        return round(float(s[:-1]) / 100.0 * nozzle, 3)
    try:
        x = float(s)
        return x if x > 0 else default
    except ValueError:
        return default


def convert_printer(P, vendor, name, filaments):
    m = P.load(vendor, "machine", name)
    model = P.load(vendor, "machine", m.get("printer_model", ""))
    nozzle = num(m.get("nozzle_diameter"), 0.4)
    area = m.get("printable_area") or ["0x0", "220x0", "220x220", "0x220"]
    if isinstance(area, str):
        area = area.split(",")
    pts = []
    for p in area:
        mm = re.match(r"\s*(-?[\d.]+)\s*x\s*(-?[\d.]+)", p)
        if mm:
            pts.append((float(mm.group(1)), float(mm.group(2))))
    bmin = (min(p[0] for p in pts), min(p[1] for p in pts))
    bmax = (max(p[0] for p in pts), max(p[1] for p in pts))
    height = num(m.get("printable_height"), 250.0)

    # Bambu printers keep the real start/end G-code in separate template files.
    def template(field):
        t = P.load(vendor, "machine", f"{name} template {field}")
        return t.get(field)

    start = template("machine_start_gcode") or m.get("machine_start_gcode", "")
    end = template("machine_end_gcode") or m.get("machine_end_gcode", "")
    layer = template("layer_change_gcode") or m.get("layer_change_gcode", "")
    before_layer = m.get("before_layer_change_gcode", "")

    proc = P.load(vendor, "process", m.get("default_print_profile", ""))
    if not proc:
        cands = [n for (v, k, n), d in P.idx.items() if v == vendor and k == "process" and name in (d.get("compatible_printers") or [])]
        cands.sort(key=lambda n: (0 if "0.20mm" in n else 1, n))
        proc = P.load(vendor, "process", cands[0]) if cands else {}

    def pspeed(key, default):
        return num(proc.get(key), default)

    outer = pspeed("outer_wall_speed", 150)
    inner = pspeed("inner_wall_speed", 200)
    acc_default = pspeed("default_acceleration", 3000) or 3000

    def pacc(key):
        v = first(proc.get(key))
        if v is None:
            return acc_default
        s = str(v)
        if s.endswith("%"):
            return round(acc_default * float(s[:-1]) / 100.0)
        return float(s) or acc_default

    lh = num(proc.get("layer_height"), 0.2)
    owvs = round(outer * width_mm(proc.get("outer_wall_line_width"), nozzle, nozzle) * lh, 1)

    flavor = first(m.get("gcode_flavor"), "marlin2")
    if flavor not in ("klipper", "marlin2", "marlin", "reprap", "reprapfirmware", "repetier", "smoothie", "teacup", "makerware", "sailfish", "mach3", "machinekit", "no-extrusion"):
        flavor = "marlin2"
    retract = num(m.get("retraction_length"), 0.8)

    c = {}  # PrusaSlicer keys
    c["printer_technology"] = "FFF"
    c["bed_shape"] = ",".join(f"{fmt(p[0])}x{fmt(p[1])}" for p in pts)
    c["max_print_height"] = fmt(height)
    c["nozzle_diameter"] = fmt(nozzle)
    c["gcode_flavor"] = flavor
    c["use_relative_e_distances"] = "1" if str(first(m.get("use_relative_e_distances"), "1")) in ("1", "true") else "0"
    c["use_firmware_retraction"] = "0"
    c["binary_gcode"] = "0"
    c["arc_fitting"] = "disabled"
    c["thumbnails"] = ""
    c["gcode_label_objects"] = "firmware" if flavor == "klipper" and str(first(proc.get("exclude_object"), "0")) in ("1", "true") else "octoprint"
    c["machine_limits_usage"] = "time_estimate_only"
    for axis in ("x", "y", "z", "e"):
        acc = first(m.get(f"machine_max_acceleration_{axis}"))
        if acc is not None:
            c[f"machine_max_acceleration_{axis}"] = f"{acc},{acc}"
        sp = first(m.get(f"machine_max_speed_{axis}"))
        if sp is not None:
            c[f"machine_max_feedrate_{axis}"] = f"{sp},{sp}"
        j = first(m.get(f"machine_max_jerk_{axis}"))
        if j is not None:
            c[f"machine_max_jerk_{axis}"] = f"{j},{j}"
    for k_orca, k_ps in (("machine_max_acceleration_extruding", "machine_max_acceleration_extruding"),
                         ("machine_max_acceleration_retracting", "machine_max_acceleration_retracting"),
                         ("machine_max_acceleration_travel", "machine_max_acceleration_travel")):
        v = first(m.get(k_orca))
        if v is not None:
            c[k_ps] = f"{v},{v}"
    c["retract_length"] = fmt(retract)
    c["retract_speed"] = fmt(num(m.get("retraction_speed"), 40))
    c["deretract_speed"] = fmt(num(m.get("deretraction_speed"), 0))
    c["retract_lift"] = fmt(num(m.get("z_hop"), 0.0))
    c["retract_lift_below"] = fmt(height - 1)
    c["retract_before_travel"] = fmt(num(m.get("retraction_minimum_travel"), 2))
    c["retract_layer_change"] = "1" if str(first(m.get("retract_when_changing_layer"), "1")) in ("1", "true") else "0"
    c["wipe"] = "1" if str(first(m.get("wipe"), "0")) in ("1", "true") else "0"
    c["retract_before_wipe"] = str(first(m.get("retract_before_wipe"), "70%"))
    c["z_offset"] = fmt(num(m.get("z_offset"), 0.0))
    c["start_gcode"] = translate_gcode(start or "", owvs)
    c["end_gcode"] = translate_gcode(end or "", owvs)
    c["layer_gcode"] = translate_gcode(layer or "", owvs)
    c["before_layer_gcode"] = translate_gcode(before_layer or "", owvs)

    # default process (official "0.20mm Standard")
    c["external_perimeter_speed"] = fmt(outer)
    c["perimeter_speed"] = fmt(inner)
    c["infill_speed"] = fmt(pspeed("sparse_infill_speed", inner))
    c["solid_infill_speed"] = fmt(pspeed("internal_solid_infill_speed", inner))
    c["top_solid_infill_speed"] = fmt(pspeed("top_surface_speed", outer))
    c["gap_fill_speed"] = fmt(pspeed("gap_infill_speed", outer))
    c["travel_speed"] = fmt(pspeed("travel_speed", 250))
    c["first_layer_speed"] = fmt(pspeed("initial_layer_speed", 30))
    c["bridge_speed"] = fmt(pspeed("bridge_speed", 50))
    c["support_material_speed"] = fmt(pspeed("support_speed", inner))
    c["small_perimeter_speed"] = fmt(min(outer, pspeed("small_perimeter_speed", outer) if not str(first(proc.get("small_perimeter_speed"), "")).endswith("%") else outer))
    c["default_acceleration"] = fmt(acc_default)
    c["external_perimeter_acceleration"] = fmt(pacc("outer_wall_acceleration"))
    c["perimeter_acceleration"] = fmt(pacc("inner_wall_acceleration"))
    c["infill_acceleration"] = fmt(pacc("sparse_infill_acceleration"))
    c["solid_infill_acceleration"] = fmt(pacc("internal_solid_infill_acceleration"))
    c["top_solid_infill_acceleration"] = fmt(pacc("top_surface_acceleration"))
    c["bridge_acceleration"] = fmt(min(acc_default, 2000))
    c["travel_acceleration"] = fmt(pacc("travel_acceleration"))
    c["first_layer_acceleration"] = fmt(pacc("initial_layer_acceleration"))
    c["extrusion_width"] = fmt(width_mm(proc.get("line_width"), nozzle, nozzle * 1.05))
    c["first_layer_extrusion_width"] = fmt(width_mm(proc.get("initial_layer_line_width"), nozzle, nozzle * 1.2))
    c["perimeter_extrusion_width"] = fmt(width_mm(proc.get("inner_wall_line_width"), nozzle, nozzle * 1.1))
    c["external_perimeter_extrusion_width"] = fmt(width_mm(proc.get("outer_wall_line_width"), nozzle, nozzle * 1.05))
    c["infill_extrusion_width"] = fmt(width_mm(proc.get("sparse_infill_line_width"), nozzle, nozzle * 1.1))
    c["solid_infill_extrusion_width"] = fmt(width_mm(proc.get("internal_solid_infill_line_width"), nozzle, nozzle * 1.1))
    c["top_infill_extrusion_width"] = fmt(width_mm(proc.get("top_surface_line_width"), nozzle, nozzle * 1.05))
    c["support_material_extrusion_width"] = fmt(width_mm(proc.get("support_line_width"), nozzle, nozzle * 1.05))
    c["elefant_foot_compensation"] = fmt(num(proc.get("elefant_foot_compensation"), 0.0))
    c["top_solid_min_thickness"] = fmt(num(proc.get("top_shell_thickness"), 0.6))
    c["bottom_solid_min_thickness"] = fmt(num(proc.get("bottom_shell_thickness"), 0.0))

    defaults = {
        "perimeters": int(num(proc.get("wall_loops"), 2)),
        "topLayers": int(num(proc.get("top_shell_layers"), 4)),
        "bottomLayers": int(num(proc.get("bottom_shell_layers"), 4)),
    }

    # materials
    mats = {}
    for mat in MATERIALS:
        f = pick_filament(P, vendor, name, mat, filaments)
        if not f:
            continue
        bed_first = num(f.get("textured_plate_temp_initial_layer"), None) or num(f.get("hot_plate_temp_initial_layer"), 60)
        bed = num(f.get("textured_plate_temp"), None) or num(f.get("hot_plate_temp"), bed_first)
        mats[mat] = {
            "profile": f["name"],
            "nozzleFirst": int(num(f.get("nozzle_temperature_initial_layer"), 210)),
            "nozzle": int(num(f.get("nozzle_temperature"), 210)),
            "bedFirst": int(bed_first), "bed": int(bed),
            "fanMin": int(num(f.get("fan_min_speed"), 100)), "fanMax": int(num(f.get("fan_max_speed"), 100)),
            "fanOffLayers": int(num(f.get("close_fan_the_first_x_layers"), 1)),
            "maxVolumetric": num(f.get("filament_max_volumetric_speed"), 12),
            "retractLength": num(f.get("filament_retraction_length"), retract),
            "density": num(f.get("filament_density"), 1.24),
            "flowRatio": num(f.get("filament_flow_ratio"), 1.0),
            "slowdownLayerTime": int(num(f.get("slow_down_layer_time"), 8)),
            "fanLayerTime": int(num(f.get("fan_cooling_layer_time"), 60)),
            "minSpeed": int(num(f.get("slow_down_min_speed"), 15)),
        }

    display = name.replace(" (0.4 nozzle)", "").replace(" 0.4 nozzle", "").replace("_CFS-C", " (CFS-C)")
    return {
        "id": re.sub(r"[^a-z0-9]+", "_", display.lower()).strip("_"),
        "name": display,
        "brand": VENDORS[vendor],
        "vendorDir": vendor,
        "model": m.get("printer_model", ""),
        "bedMin": [bmin[0], bmin[1]], "bedMax": [bmax[0], bmax[1]], "maxHeight": height,
        "nozzle": nozzle, "flavor": flavor,
        "config": c, "defaults": defaults, "materials": mats,
        "_bed_model": model.get("bed_model"), "_bed_texture": model.get("bed_texture"),
        "_source": {"machine": name, "process": proc.get("name", "")},
    }


def pick_filament(P, vendor, printer, mat, filaments):
    cands = [n for n in filaments.get((vendor, printer), []) if P.load(vendor, "filament", n).get("filament_type", [""])[0] == mat]
    def rank(n):
        base = n.split(" @")[0]
        order = [f"Generic {mat}", f"Bambu {mat} Basic", f"Bambu {mat}", f"CR-{mat}", f"Hyper {mat}", f"HP-{mat}"]
        for i, o in enumerate(order):
            if base == o:
                return (i, n)
        return (len(order), n)
    if not cands:
        return None
    cands.sort(key=rank)
    return P.load(vendor, "filament", cands[0])


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(1)
    root, out = sys.argv[1], sys.argv[2]
    validator = sys.argv[sys.argv.index("--validator") + 1] if "--validator" in sys.argv else None
    branding = "--branding" in sys.argv
    P = Profiles(root)

    # filament profiles per printer
    filaments = {}
    for (vendor, kind, n), d in P.idx.items():
        if kind != "filament" or d.get("instantiation") != "true":
            continue
        for p in d.get("compatible_printers") or []:
            filaments.setdefault((vendor, p), []).append(n)

    machines = sorted((v, n) for (v, k, n), d in P.idx.items()
                      if k == "machine" and d.get("instantiation") == "true" and re.search(r"[ (]0\.4 nozzle", n))

    if os.path.exists(out):
        shutil.rmtree(out)
    os.makedirs(f"{out}/beds")
    if "--branding" in sys.argv:
        os.makedirs(f"{out}/covers")

    printers, skipped = [], []
    tmp = tempfile.mkdtemp()
    for vendor, name in machines:
        p = convert_printer(P, vendor, name, filaments)
        if not p["materials"]:
            skipped.append((p["name"], "bez materiálových profilů"))
            continue
        if validator:
            ini = os.path.join(tmp, "p.ini")
            with open(ini, "w") as f:
                for k, v in p["config"].items():
                    if not k.endswith("gcode"):
                        f.write(f"{k} = {v}\n")
            files = []
            for k in ("start_gcode", "end_gcode", "layer_gcode", "before_layer_gcode"):
                fn = os.path.join(tmp, k)
                open(fn, "w").write(p["config"][k])
                files.append(fn)
            r = subprocess.run([validator, ini, *files], capture_output=True, text=True)
            if r.returncode != 0:
                reason = " | ".join(l.split("\t", 2)[-1].splitlines()[0] for l in r.stdout.splitlines() if l.startswith(("FAIL", "INIFAIL")))
                skipped.append((p["name"], reason[:200]))
                continue

        # bed model + texture + cover (deduplicated by file name)
        vdir = f"{root}/{vendor}"
        bm, bt = p.pop("_bed_model"), p.pop("_bed_texture")
        p["bedModel"] = p["bedTexture"] = p["cover"] = None
        if bm and os.path.exists(f"{vdir}/{bm}"):
            fn = f"{p['id']}.bed"
            bbox = write_bed_mesh(f"{vdir}/{bm}", f"{out}/beds/{fn}", p["bedMin"], p["bedMax"])
            p["bedModel"] = f"beds/{fn}"
            p["bedModelBox"] = [round(x, 2) for x in bbox]
        if branding and bt and os.path.exists(f"{vdir}/{bt}"):
            png = os.path.splitext(bt)[0] + ".png"
            if not os.path.exists(f"{out}/beds/{png}"):
                rasterize_svg(f"{vdir}/{bt}", f"{out}/beds/{png}")
            p["bedTexture"] = f"beds/{png}"
            tw, th = svg_size(f"{vdir}/{bt}")
            bw, bh = p["bedMax"][0] - p["bedMin"][0], p["bedMax"][1] - p["bedMin"][1]
            # texture over the printable area when the aspect ratios match, otherwise over the bed model
            if abs(tw / th - bw / bh) < 0.03 or not p.get("bedModelBox"):
                p["bedTextureRect"] = [p["bedMin"][0], p["bedMin"][1], p["bedMax"][0], p["bedMax"][1]]
            else:
                p["bedTextureRect"] = p["bedModelBox"]
        cover = f"{vdir}/{p['model']}_cover.png"
        if branding and os.path.exists(cover):
            fn = f"{p['id']}.png"
            small_png(cover, f"{out}/covers/{fn}")
            p["cover"] = f"covers/{fn}"
        p.pop("vendorDir")
        printers.append(p)

    printers.sort(key=lambda p: (p["brand"], p["name"]))
    json.dump({"source": "OrcaSlicer resources/profiles (Creality, BBL) – official vendor profiles", "printers": printers},
              open(f"{out}/printers.json", "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    print(f"{len(printers)} printers written")
    for n, r in skipped:
        print(f"SKIPPED {n}: {r}")


if __name__ == "__main__":
    main()
