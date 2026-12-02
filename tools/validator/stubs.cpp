#include <libslic3r/Utils.hpp>
#include <libslic3r/Point.hpp>
#include <libslic3r/PrintConfig.hpp>
#include <libslic3r/Flow.hpp>
#include <libslic3r/GCode/Thumbnails.hpp>
#include <LibBGCode/binarize/binarize.hpp>
#include <cstdio>
#include <cstdlib>
#include <cstddef>
#include <boost/nowide/cstdlib.hpp>
#define DIE { fprintf(stderr, "stub called: %s\n", __func__); abort(); }
namespace Slic3r {
size_t get_utf8_sequence_length(const char *seq, size_t size) { unsigned char c = seq[0]; if (c < 0x80) return 1; if ((c & 0xE0) == 0xC0) return 2; if ((c & 0xF0) == 0xE0) return 3; return 4; }
std::string header_slic3r_generated() { return "; generated"; }
bool is_gcode_file(const std::string &) { return false; }
std::ostream& operator<<(std::ostream &stm, const Vec2d &p) { return stm << p.x() << "," << p.y(); }
const std::vector<std::string>& tilt_options() { static std::vector<std::string> v; return v; }
double Flow::extrusion_width(const std::string &, const ConfigOptionFloatOrPercent *, const ConfigOptionResolver &, const unsigned int) { return 0.45; }
double Flow::extrusion_width(const std::string &, const ConfigOptionResolver &, const unsigned int) { return 0.45; }
namespace GCodeThumbnails {
std::pair<GCodeThumbnailDefinitionsList, ThumbnailErrors> make_and_check_thumbnail_list(const std::string&, const std::string_view) { return {}; }
std::string get_error_string(const ThumbnailErrors&) { return ""; }
}
}
namespace bgcode { namespace core {
FileHeader::FileHeader() {}
EResult is_valid_binary_gcode(FILE&, bool, std::byte*, size_t) { return EResult::InvalidMagicNumber; }
EResult read_header(FILE&, FileHeader&, const uint32_t*) DIE
EResult read_next_block_header(FILE&, const FileHeader&, BlockHeader&, EBlockType, std::byte*, size_t) DIE
std::string_view translate_result(EResult) { return "x"; }
}
namespace binarize { core::EResult SlicerMetadataBlock::read_data(FILE&, const core::FileHeader&, const core::BlockHeader&) DIE }
}
namespace boost { namespace nowide { int setenv(const char* k, const char* v, int o) { return ::setenv(k, v, o); } } }
extern "C" { void* scalable_malloc(size_t n) { return malloc(n); } void scalable_free(void* p) { free(p); }
}
