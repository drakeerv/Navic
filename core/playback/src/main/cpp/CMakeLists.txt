cmake_minimum_required(VERSION 3.22)
project(directat CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(directat SHARED direct_audio_track.cpp)

target_compile_options(directat PRIVATE -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections -Os)
target_link_options(directat PRIVATE -Wl,--gc-sections)
target_link_libraries(directat PRIVATE log dl)

if (ANDROID)
    # android 16 target needs 16kb page alignment
    target_link_options(directat PRIVATE -Wl,-z,max-page-size=16384)
endif ()
