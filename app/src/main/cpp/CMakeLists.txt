cmake_minimum_required(VERSION 3.22.1)
project("hyperadb")

set(CMAKE_CXX_STANDARD 17)
add_compile_options(-Os -fvisibility=hidden -fno-exceptions -fno-rtti -fdata-sections -ffunction-sections)
add_link_options(-Wl,--exclude-libs,ALL -Wl,--gc-sections)

find_package(boringssl REQUIRED CONFIG)
find_package(cxx REQUIRED CONFIG)

# Wireless-debugging pairing only (SPAKE2 + HKDF + AES-128-GCM). Ported from Shizuku, Apache 2.0.
add_library(hyperadb SHARED adb_pairing.cpp)
target_link_libraries(hyperadb log boringssl::crypto_static cxx::cxx)
