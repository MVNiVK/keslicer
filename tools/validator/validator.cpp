#include <libslic3r/PlaceholderParser.hpp>
#include <libslic3r/PrintConfig.hpp>
#include <fstream>
#include <iostream>
#include <sstream>
using namespace Slic3r;
static std::string slurp(const char* p){ std::ifstream f(p); std::stringstream s; s<<f.rdbuf(); return s.str(); }
int main(int argc, char** argv) {
    // argv[1] = ini, argv[2..] = gcode template files
    DynamicPrintConfig cfg;
    cfg.apply(FullPrintConfig::defaults());
    try { cfg.load(argv[1], ForwardCompatibilitySubstitutionRule::Enable); }
    catch (std::exception& e) { std::cout << "INIFAIL\t" << e.what() << "\n"; return 2; }
    cfg.normalize_fdm();
    PlaceholderParser pp;
    pp.apply_config(cfg);
    pp.update_timestamp();
    pp.set("initial_extruder", 0); pp.set("initial_tool", 0); pp.set("current_extruder", 0);
    pp.set("num_extruders", 1); pp.set("has_wipe_tower", false); pp.set("has_single_extruder_multi_material_priming", false);
    pp.set("total_toolchanges", 0); pp.set("current_object_idx", 0); pp.set("total_layer_count", 100);
    pp.set("input_filename_base", "test");
    pp.set("zhop", new ConfigOptionFloat(0.));
    pp.set("is_extruder_used", new ConfigOptionBools({true}));
    pp.set("first_layer_print_min", new ConfigOptionFloats({50., 50.}));
    pp.set("first_layer_print_max", new ConfigOptionFloats({100., 100.}));
    pp.set("first_layer_print_size", new ConfigOptionFloats({50., 50.}));
    pp.set("first_layer_print_convex_hull", new ConfigOptionPoints({Vec2d(50,50), Vec2d(100,50), Vec2d(100,100)}));
    pp.set("print_bed_min", new ConfigOptionFloats({0., 0.}));
    pp.set("print_bed_max", new ConfigOptionFloats({220., 220.}));
    pp.set("print_bed_size", new ConfigOptionFloats({220., 220.}));
    pp.set("extruded_volume", new ConfigOptionFloats({0.})); pp.set("extruded_weight", new ConfigOptionFloats({0.}));
    pp.set("extruded_volume_total", new ConfigOptionFloat(0.)); pp.set("extruded_weight_total", new ConfigOptionFloat(0.));
    DynamicConfig extra;
    extra.set_key_value("layer_num", new ConfigOptionInt(5));
    extra.set_key_value("layer_z", new ConfigOptionFloat(1.2));
    extra.set_key_value("max_layer_z", new ConfigOptionFloat(30.));
    extra.set_key_value("previous_extruder", new ConfigOptionInt(-1));
    extra.set_key_value("next_extruder", new ConfigOptionInt(0));
    int bad = 0;
    for (int i = 2; i < argc; ++i) {
        try { pp.process(slurp(argv[i]), 0, &extra, nullptr); std::cout << "OK\t" << argv[i] << "\n"; }
        catch (std::exception& e) { ++bad; std::string w = e.what(); std::cout << "FAIL\t" << argv[i] << "\t" << w.substr(0, 400) << "\n"; }
    }
    return bad ? 1 : 0;
}
