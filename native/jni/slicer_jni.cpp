// KE Slicer – JNI bridge between the Android app and PrusaSlicer's libslic3r.
//
// Copyright (c) 2026 KE Slicer contributors
// Released under the terms of the GNU Affero General Public License v3 or later,
// the same licence as PrusaSlicer, whose slicing core this file links against.

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cmath>
#include <exception>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include <libslic3r/libslic3r.h>
#include "libslic3r_version.h"
#include <libslic3r/BoundingBox.hpp>
#include <libslic3r/BuildVolume.hpp>
#include <libslic3r/Config.hpp>
#include <libslic3r/FileReader.hpp>
#include <libslic3r/Model.hpp>
#include <libslic3r/MultipleBeds.hpp>
#include <libslic3r/Print.hpp>
#include <libslic3r/PrintBase.hpp>
#include <libslic3r/PrintConfig.hpp>
#include <libslic3r/TriangleMesh.hpp>
#include <libslic3r/Utils.hpp>

#define LOG_TAG "KESlicerNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

using namespace Slic3r;

namespace {

struct Session
{
    std::mutex          model_mutex;
    Model               original;          // model exactly as loaded from the file
    Model               model;             // model with the user's transformation applied
    bool                loaded { false };

    double              scale { 1.0 };     // uniform scale factor
    Vec3d               rotation_deg { 0., 0., 0. };
    double              bed_min_x { 0. };
    double              bed_min_y { 0. };
    double              bed_max_x { 220. };
    double              bed_max_y { 220. };
    double              max_height { 240. };

    // Slicing progress, polled from Kotlin (status callbacks may come from TBB worker threads,
    // so we never call back into the JVM from them).
    std::atomic<int>    progress { 0 };
    std::mutex          status_mutex;
    std::string         status_text;

    std::mutex          print_mutex;
    Print*              active_print { nullptr };
};

Session& session()
{
    static Session s;
    return s;
}

std::string to_std(JNIEnv* env, jstring js)
{
    if (js == nullptr)
        return {};
    const char* c = env->GetStringUTFChars(js, nullptr);
    std::string out(c ? c : "");
    if (c)
        env->ReleaseStringUTFChars(js, c);
    return out;
}

jstring to_java(JNIEnv* env, const std::string& s)
{
    return env->NewStringUTF(s.c_str());
}

std::string json_escape(const std::string& s)
{
    std::string out;
    out.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
        case '"':  out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        default:
            if (c < 0x20) {
                char buf[8];
                snprintf(buf, sizeof(buf), "\\u%04x", c);
                out += buf;
            } else
                out += char(c);
        }
    }
    return out;
}

std::string error_json(const std::string& msg)
{
    return std::string("{\"ok\":false,\"error\":\"") + json_escape(msg) + "\"}";
}

constexpr double deg2rad(double d) { return d * M_PI / 180.; }

// Rebuild session().model from session().original using the current transformation.
// Objects are laid on the bed and placed next to each other in a row, the whole group
// is centered on the bed. Caller must hold model_mutex.
void rebuild_transformed_model(Session& s)
{
    s.model = s.original;
    const Vec3d rot(deg2rad(s.rotation_deg.x()), deg2rad(s.rotation_deg.y()), deg2rad(s.rotation_deg.z()));

    for (ModelObject* obj : s.model.objects) {
        for (ModelInstance* inst : obj->instances) {
            inst->set_offset(Vec3d::Zero());
            inst->set_rotation(rot);
            inst->set_scaling_factor(Vec3d(s.scale, s.scale, s.scale));
        }
        obj->invalidate_bounding_box();
        obj->ensure_on_bed();
    }

    // Simple row layout for multi-object files, 10 mm gap.
    double cursor_x = 0.;
    for (ModelObject* obj : s.model.objects) {
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            ModelInstance* inst = obj->instances[i];
            const BoundingBoxf3 bb = obj->instance_bounding_box(i, false);
            const Vec3d off = inst->get_offset();
            inst->set_offset(Vec3d(off.x() + cursor_x - bb.min.x(), off.y() - bb.center().y(), off.z()));
            cursor_x += bb.size().x() + 10.;
        }
        obj->invalidate_bounding_box();
    }
    s.model.center_instances_around_point(Vec2d((s.bed_min_x + s.bed_max_x) * 0.5, (s.bed_min_y + s.bed_max_y) * 0.5));
}

std::string model_info_json(Session& s)
{
    const BoundingBoxf3 bb = s.model.bounding_box_exact();
    const Vec3d size = bb.size();
    size_t triangles = 0;
    for (const ModelObject* obj : s.model.objects)
        for (const ModelVolume* v : obj->volumes)
            if (v->is_model_part())
                triangles += v->mesh().its.indices.size() * obj->instances.size();

    const bool fits = bb.min.x() >= s.bed_min_x - 0.01 && bb.min.y() >= s.bed_min_y - 0.01 &&
                      bb.max.x() <= s.bed_max_x + 0.01 && bb.max.y() <= s.bed_max_y + 0.01 &&
                      size.z() <= s.max_height + 0.01;

    std::ostringstream o;
    o << "{\"ok\":true"
      << ",\"objects\":" << s.model.objects.size()
      << ",\"triangles\":" << triangles
      << ",\"sizeX\":" << size.x() << ",\"sizeY\":" << size.y() << ",\"sizeZ\":" << size.z()
      << ",\"fits\":" << (fits ? "true" : "false")
      << ",\"name\":\"" << json_escape(s.model.objects.empty() ? std::string() : s.model.objects.front()->name) << "\""
      << "}";
    return o.str();
}

} // namespace

extern "C" {

// ---------------------------------------------------------------------------------------------
// cz.keslicer.engine.NativeSlicer
// ---------------------------------------------------------------------------------------------

JNIEXPORT jstring JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeVersion(JNIEnv* env, jclass)
{
    return to_java(env, std::string(SLIC3R_APP_NAME) + " " + SLIC3R_VERSION);
}

JNIEXPORT void JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeInit(JNIEnv* env, jclass, jstring jDataDir, jstring jTempDir, jstring jResourcesDir)
{
    const std::string data_dir = to_std(env, jDataDir);
    const std::string res_dir  = to_std(env, jResourcesDir);
    set_logging_level(1);
    set_data_dir(data_dir);
    set_resources_dir(res_dir);
    set_var_dir(res_dir + "/icons");
    set_local_dir(res_dir + "/localization");
    set_sys_shapes_dir(res_dir + "/shapes");
    set_custom_gcodes_dir(res_dir + "/custom_gcodes");
    // Boost.Filesystem uses TMPDIR for temp_directory_path(); Android has no /tmp.
    const std::string tmp = to_std(env, jTempDir);
    if (!tmp.empty())
        setenv("TMPDIR", tmp.c_str(), 1);
    LOGI("libslic3r initialised, data dir %s", data_dir.c_str());
}

JNIEXPORT void JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeSetBed(JNIEnv*, jclass, jdouble minX, jdouble minY, jdouble maxX, jdouble maxY, jdouble maxHeight)
{
    Session& s = session();
    std::lock_guard<std::mutex> lock(s.model_mutex);
    s.bed_min_x = minX;
    s.bed_min_y = minY;
    s.bed_max_x = maxX;
    s.bed_max_y = maxY;
    s.max_height = maxHeight;
    if (s.loaded)
        rebuild_transformed_model(s);
}

// Loads STL / 3MF / OBJ / AMF. Returns JSON with model info or an error.
JNIEXPORT jstring JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeLoadModel(JNIEnv* env, jclass, jstring jPath)
{
    const std::string path = to_std(env, jPath);
    Session& s = session();
    try {
        FileReader::LoadStats stats;
        Model m = FileReader::load_model(path, FileReader::LoadAttribute::AddDefaultInstances, &stats);
        if (m.objects.empty())
            return to_java(env, error_json("Soubor neobsahuje žádný model."));

        for (ModelObject* obj : m.objects)
            obj->center_around_origin();

        // Model saved in meters or inches – convert to millimeters like PrusaSlicer GUI suggests.
        if (stats.looks_like_saved_in_meters)
            for (ModelObject* obj : m.objects)
                obj->scale(1000.);
        else if (stats.looks_like_imperial_units)
            for (ModelObject* obj : m.objects)
                obj->scale(25.4);

        std::lock_guard<std::mutex> lock(s.model_mutex);
        s.original     = std::move(m);
        s.scale        = 1.0;
        s.rotation_deg = Vec3d::Zero();
        s.loaded       = true;
        rebuild_transformed_model(s);
        return to_java(env, model_info_json(s));
    } catch (const std::exception& ex) {
        LOGE("load_model failed: %s", ex.what());
        return to_java(env, error_json(ex.what()));
    } catch (...) {
        return to_java(env, error_json("Neznámá chyba při načítání modelu."));
    }
}

JNIEXPORT jstring JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeSetTransform(JNIEnv* env, jclass, jdouble scale, jdouble rotX, jdouble rotY, jdouble rotZ)
{
    Session& s = session();
    std::lock_guard<std::mutex> lock(s.model_mutex);
    if (!s.loaded)
        return to_java(env, error_json("Není načtený žádný model."));
    try {
        s.scale        = std::max(0.01, (double)scale);
        s.rotation_deg = Vec3d(rotX, rotY, rotZ);
        rebuild_transformed_model(s);
        return to_java(env, model_info_json(s));
    } catch (const std::exception& ex) {
        return to_java(env, error_json(ex.what()));
    }
}

// Returns the transformed model as a flat triangle soup: x,y,z for 3 vertices per triangle,
// in bed coordinates (millimeters). Used by the OpenGL viewer.
JNIEXPORT jfloatArray JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeGetMesh(JNIEnv* env, jclass)
{
    Session& s = session();
    std::vector<float> out;
    {
        std::lock_guard<std::mutex> lock(s.model_mutex);
        if (s.loaded) {
            for (const ModelObject* obj : s.model.objects) {
                for (const ModelInstance* inst : obj->instances) {
                    for (const ModelVolume* vol : obj->volumes) {
                        if (!vol->is_model_part())
                            continue;
                        const Transform3d trafo = inst->get_matrix() * vol->get_matrix();
                        const indexed_triangle_set& its = vol->mesh().its;
                        out.reserve(out.size() + its.indices.size() * 9);
                        for (const stl_triangle_vertex_indices& f : its.indices)
                            for (int k = 0; k < 3; ++k) {
                                const Vec3d p = trafo * its.vertices[f[k]].cast<double>();
                                out.push_back(float(p.x()));
                                out.push_back(float(p.y()));
                                out.push_back(float(p.z()));
                            }
                    }
                }
            }
        }
    }
    jfloatArray arr = env->NewFloatArray(jsize(out.size()));
    if (arr != nullptr && !out.empty())
        env->SetFloatArrayRegion(arr, 0, jsize(out.size()), out.data());
    return arr;
}

// Slices the current model with the configuration stored in an ini file and exports G-code.
// Blocking – call it from a background thread. Returns JSON with statistics or an error.
JNIEXPORT jstring JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeSlice(JNIEnv* env, jclass, jstring jIniPath, jstring jOutputPath)
{
    const std::string ini_path = to_std(env, jIniPath);
    const std::string out_path = to_std(env, jOutputPath);
    Session& s = session();

    s.progress = 0;
    {
        std::lock_guard<std::mutex> lock(s.status_mutex);
        s.status_text = "Příprava";
    }

    Model model;
    {
        std::lock_guard<std::mutex> lock(s.model_mutex);
        if (!s.loaded)
            return to_java(env, error_json("Není načtený žádný model."));
        model = s.model;
    }

    try {
        // 1) Configuration: PrusaSlicer defaults <- profile ini written by the app.
        DynamicPrintConfig config;
        config.apply(FullPrintConfig::defaults());
        ConfigSubstitutions subs = config.load(ini_path, ForwardCompatibilitySubstitutionRule::Enable);
        for (const ConfigSubstitution& sub : subs)
            LOGI("config substitution: %s", sub.opt_def ? sub.opt_def->opt_key.c_str() : "?");
        config.option<ConfigOptionEnum<PrinterTechnology>>("printer_technology", true)->value = ptFFF;
        config.normalize_fdm();

        FullPrintConfig fff;
        fff.apply(config, true);
        config.apply(fff, true);

        const std::string cfg_err = config.validate();
        if (!cfg_err.empty())
            return to_java(env, error_json("Neplatné nastavení: " + cfg_err));

        // 2) Print object.
        auto print = std::make_unique<Print>();
        print->set_status_callback([&s](const PrintBase::SlicingStatus& st) {
            if (st.percent >= 0) {
                s.progress = st.percent;
                std::lock_guard<std::mutex> lock(s.status_mutex);
                s.status_text = st.text;
            }
        });
        print->set_cancel_callback([]() {});
        {
            std::lock_guard<std::mutex> lock(s.print_mutex);
            s.active_print = print.get();
        }
        struct ClearActive {
            Session& s;
            ~ClearActive() { std::lock_guard<std::mutex> lock(s.print_mutex); s.active_print = nullptr; }
        } clear_active { s };

        for (ModelObject* mo : model.objects)
            print->auto_assign_extruders(mo);

        // Same sequence as PrusaSlicer's command line slicer.
        const Pointfs bed_shape = config.option<ConfigOptionPoints>("bed_shape")->values;
        BuildVolume build_volume(bed_shape, config.opt_float("max_print_height"));
        s_multiple_beds.update_build_volume(BoundingBoxf(bed_shape));
        model.update_print_volume_state(build_volume);

        std::vector<std::string> apply_warnings;
        MultipleBedsUtils::with_single_bed_model_fff(model, 0, [&]() {
            print->apply(model, config, &apply_warnings);
        });

        std::vector<std::string> warnings;
        const std::string err = print->validate(&warnings);
        if (!err.empty())
            return to_java(env, error_json(err));
        if (print->empty())
            return to_java(env, error_json("Není co tisknout – model je prázdný nebo leží mimo tiskovou plochu."));

        print->process();
        s.progress = 95;
        {
            std::lock_guard<std::mutex> lock(s.status_mutex);
            s.status_text = "Export G-code";
        }
        const std::string written = print->export_gcode(out_path, nullptr, nullptr);
        s.progress = 100;

        const PrintStatistics& ps = print->print_statistics();
        std::ostringstream o;
        o << "{\"ok\":true"
          << ",\"path\":\"" << json_escape(written) << "\""
          << ",\"printTimeSeconds\":" << ps.normal_print_time_seconds
          << ",\"printTime\":\"" << json_escape(ps.estimated_normal_print_time) << "\""
          << ",\"filamentMm\":" << ps.total_used_filament
          << ",\"filamentGrams\":" << ps.total_weight
          << ",\"volumeMm3\":" << ps.total_extruded_volume
          << ",\"cost\":" << ps.total_cost
          << ",\"layers\":" << (print->objects().empty() ? 0 : print->objects().front()->layers().size())
          << ",\"warnings\":[";
        bool first = true;
        auto add_warn = [&](const std::string& w) { o << (first ? "" : ",") << "\"" << json_escape(w) << "\""; first = false; };
        for (const std::string& w : apply_warnings) add_warn(w);
        for (const std::string& w : warnings) add_warn(w);
        o << "]}";
        return to_java(env, o.str());
    } catch (const CanceledException&) {
        return to_java(env, "{\"ok\":false,\"canceled\":true,\"error\":\"Slicování zrušeno.\"}");
    } catch (const std::exception& ex) {
        LOGE("slicing failed: %s", ex.what());
        return to_java(env, error_json(ex.what()));
    } catch (...) {
        return to_java(env, error_json("Neznámá chyba při slicování."));
    }
}

JNIEXPORT void JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeCancel(JNIEnv*, jclass)
{
    Session& s = session();
    std::lock_guard<std::mutex> lock(s.print_mutex);
    if (s.active_print != nullptr)
        s.active_print->cancel();
}

JNIEXPORT jint JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeGetProgress(JNIEnv*, jclass)
{
    return session().progress.load();
}

JNIEXPORT jstring JNICALL
Java_cz_keslicer_engine_NativeSlicer_nativeGetStatus(JNIEnv* env, jclass)
{
    Session& s = session();
    std::lock_guard<std::mutex> lock(s.status_mutex);
    return to_java(env, s.status_text);
}

} // extern "C"
