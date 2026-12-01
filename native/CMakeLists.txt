# KE Slicer – native part.
#
# Builds PrusaSlicer's slicing core (libslic3r and the libraries it needs) for Android
# and links it into libkeslicer.so together with the JNI bridge in jni/slicer_jni.cpp.
#
# This is a trimmed copy of PrusaSlicer's own top-level CMakeLists.txt: the GUI, OpenGL,
# wxWidgets, networking (CURL) and STEP import are left out. Everything else comes
# straight from the PrusaSlicer source tree given in PS_SOURCE_DIR.
#
# Licence: AGPL-3.0-or-later (same as PrusaSlicer).

cmake_minimum_required(VERSION 3.20)
project(KESlicerNative C CXX)

set(PS_SOURCE_DIR "" CACHE PATH "Path to the PrusaSlicer source tree")
if (NOT EXISTS "${PS_SOURCE_DIR}/src/libslic3r/Print.cpp")
    message(FATAL_ERROR "PS_SOURCE_DIR does not point to PrusaSlicer sources: '${PS_SOURCE_DIR}'")
endif ()

include("${PS_SOURCE_DIR}/version.inc")
include(GNUInstallDirs)

set(SLIC3R_RESOURCES_DIR "${PS_SOURCE_DIR}/resources")
set(SLIC3R_STATIC ON)
set(SLIC3R_GUI OFF)
set(SLIC3R_PCH OFF)
set(SLIC3R_ENC_CHECK OFF)
set(SLIC3R_BUILD_TESTS OFF)
set(SLIC3R_ENABLE_FORMAT_STEP OFF)

if (NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)
endif ()

set(CMAKE_FIND_PACKAGE_PREFER_CONFIG ON)
list(APPEND CMAKE_MODULE_PATH "${PS_SOURCE_DIR}/cmake/modules/")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

add_compile_options(
    -fsigned-char
    -Wno-reorder
    -Werror=return-type
    -Wno-ignored-attributes
    -Wno-deprecated-declarations
    -Wno-misleading-indentation
    -Wno-unused-variable
    -Wno-unused-function
    -ffunction-sections
    -fdata-sections
)
add_definitions(-DwxUSE_UNICODE -D_UNICODE -DUNICODE -DWXINTL_NO_GETTEXT_MACRO -DwxNO_UNSAFE_WXSTRING_CONV)

# ---- helper functions PrusaSlicer's CMake files expect -----------------------------------------
function(slic3r_remap_configs targets from_Cfg to_Cfg)
endfunction()
function(encoding_check TARGET)
endfunction()
function(prusaslicer_copy_dlls target)
endfunction()

# ---- dependencies (built by scripts/build_deps.sh into CMAKE_PREFIX_PATH) ----------------------
set(Boost_USE_STATIC_LIBS ON)
set(MINIMUM_BOOST_VERSION "1.83.0")
set(_boost_components "system;filesystem;thread;log;locale;regex;chrono;atomic;date_time;iostreams;nowide")
find_package(Boost ${MINIMUM_BOOST_VERSION} REQUIRED COMPONENTS ${_boost_components})
find_package(Eigen3 3.3.7 REQUIRED)

add_library(boost_libs INTERFACE)
add_library(boost_headeronly INTERFACE)
if (TARGET Boost::system)
    target_link_libraries(boost_headeronly INTERFACE Boost::boost)
    set(_boost_targets "")
    foreach(comp ${_boost_components})
        list(APPEND _boost_targets "Boost::${comp}")
    endforeach()
    target_link_libraries(boost_libs INTERFACE boost_headeronly ${_boost_targets})
else ()
    target_include_directories(boost_headeronly INTERFACE ${Boost_INCLUDE_DIRS})
    target_link_libraries(boost_libs INTERFACE boost_headeronly ${Boost_LIBRARIES})
endif ()

set(TBB_STATIC 1)
find_package(TBB REQUIRED)

find_package(ZLIB REQUIRED)

find_package(EXPAT REQUIRED)
add_library(libexpat INTERFACE)
if (TARGET EXPAT::EXPAT)
    target_link_libraries(libexpat INTERFACE EXPAT::EXPAT)
elseif (TARGET expat::expat)
    target_link_libraries(libexpat INTERFACE expat::expat)
else ()
    target_link_libraries(libexpat INTERFACE ${EXPAT_LIBRARIES})
endif ()

find_package(PNG REQUIRED)

find_package(cereal REQUIRED)
add_library(libcereal INTERFACE)
if (NOT TARGET cereal::cereal)
    target_link_libraries(libcereal INTERFACE cereal)
else ()
    target_link_libraries(libcereal INTERFACE cereal::cereal)
endif ()

find_package(NLopt 1.4 REQUIRED)
find_package(NanoSVG REQUIRED)

set(OPENVDB_USE_STATIC_LIBS ON)
set(USE_BLOSC TRUE)
find_package(OpenVDB 5.0 COMPONENTS openvdb)
if (NOT OpenVDB_FOUND)
    message(FATAL_ERROR "OpenVDB not found in the dependency prefix")
endif ()

set(TOP_LEVEL_PROJECT_DIR ${PS_SOURCE_DIR})

# ---- bundled third-party code (subset of PrusaSlicer/bundled_deps, no GUI parts) ---------------
set(_bd "${PS_SOURCE_DIR}/bundled_deps")
add_subdirectory(${_bd}/admesh        bundled_deps/admesh)
add_subdirectory(${_bd}/miniz         bundled_deps/miniz)
add_subdirectory(${_bd}/glu-libtess   bundled_deps/glu-libtess)
add_subdirectory(${_bd}/agg           bundled_deps/agg)
add_subdirectory(${_bd}/libigl        bundled_deps/libigl)
add_subdirectory(${_bd}/libnest2d     bundled_deps/libnest2d)
add_subdirectory(${_bd}/prusa_fdm_mixer bundled_deps/prusa_fdm_mixer)

add_library(semver STATIC ${_bd}/semver/semver.c)
target_include_directories(semver PUBLIC ${_bd}/semver)
add_library(qoi STATIC ${_bd}/qoi/qoilib.c)
target_include_directories(qoi PUBLIC ${_bd}/qoi)
add_library(fastfloat INTERFACE)
target_include_directories(fastfloat INTERFACE ${_bd}/fast_float)
add_library(int128 INTERFACE)
target_include_directories(int128 INTERFACE ${_bd}/int128)
add_library(localesutils STATIC ${_bd}/localesutils/LocalesUtils.cpp)
target_include_directories(localesutils PUBLIC ${_bd}/localesutils)
target_link_libraries(localesutils PRIVATE fastfloat)
add_library(ankerl INTERFACE)
target_include_directories(ankerl INTERFACE ${_bd}/ankerl)
add_library(stb_dxt INTERFACE)
target_include_directories(stb_dxt INTERFACE ${_bd}/stb_dxt)
add_library(stb_image INTERFACE)
target_include_directories(stb_image INTERFACE ${_bd}/stb_image)
add_library(tcbspan INTERFACE)
target_include_directories(tcbspan INTERFACE ${_bd}/tcbspan)

# ---- PrusaSlicer core ---------------------------------------------------------------------------
set(_src "${PS_SOURCE_DIR}/src")
add_subdirectory(${_src}/clipper clipper)

find_package(Qhull 7.2 REQUIRED)
add_library(qhull INTERFACE)
target_link_libraries(qhull INTERFACE Qhull::qhullcpp Qhull::qhullstatic_r)

add_subdirectory(${_src}/sla-time-estimates sla-time-estimates)
add_subdirectory(${_src}/libslic3r          libslic3r)
add_subdirectory(${_src}/libseqarrange      libseqarrange)

# ---- JNI library loaded by the app -------------------------------------------------------------
add_library(keslicer SHARED jni/slicer_jni.cpp)
target_link_libraries(keslicer PRIVATE libslic3r log android)
target_link_options(keslicer PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
set_target_properties(keslicer PROPERTIES CXX_VISIBILITY_PRESET hidden)

install(TARGETS keslicer LIBRARY DESTINATION lib)
