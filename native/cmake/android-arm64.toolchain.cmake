# Wrapper around the Android NDK toolchain file.
#
# PrusaSlicer's dependency superbuild forwards only CMAKE_TOOLCHAIN_FILE to every
# sub-project, so the Android settings must live inside the toolchain file itself.

set(ANDROID_ABI arm64-v8a)
set(ANDROID_PLATFORM android-28)   # Android 9+, needed for iconv in bionic (Boost.Locale)
set(ANDROID_STL c++_static)
set(ANDROID_ARM_NEON ON)

if (NOT DEFINED ENV{ANDROID_NDK_HOME})
    message(FATAL_ERROR "ANDROID_NDK_HOME is not set")
endif ()
include("$ENV{ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake")

# Used by PrusaSlicer's GMP/MPFR recipes as the autotools --host triplet.
set(TOOLCHAIN_PREFIX aarch64-linux-android)

# The NDK toolchain restricts find_*() to the NDK sysroot. Add the prefix where the
# dependencies are installed, so that they are found too (paths already under a root are
# not re-rooted by CMake).
if (DEFINED ENV{KESLICER_DEPS_PREFIX})
    list(APPEND CMAKE_FIND_ROOT_PATH "$ENV{KESLICER_DEPS_PREFIX}")
endif ()

# No Fortran for Android (Eigen's tests would otherwise pick up the host gfortran),
# and no test suites of the dependencies.
set(CMAKE_Fortran_COMPILER "CMAKE_Fortran_COMPILER-NOTFOUND")
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
