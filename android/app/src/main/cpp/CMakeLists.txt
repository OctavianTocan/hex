cmake_minimum_required(VERSION 3.22)
project(hexspeech LANGUAGES C CXX)

include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Link Whisper and ggml into the JNI library" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "")
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "")
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "")
set(GGML_NATIVE OFF CACHE BOOL "")
set(GGML_OPENMP OFF CACHE BOOL "")
set(GGML_LLAMAFILE OFF CACHE BOOL "")
set(GGML_CPU_ARM_ARCH armv8-a CACHE STRING "")
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# Interactive decoding needs optimized kernels even in the debuggable APK.
add_compile_options($<$<CONFIG:Debug>:-O2>)
# Only the JNI entry points (JNIEXPORT) are exported; unused code, such as ggml's backend loader, is dropped.
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
add_compile_options(-fvisibility=hidden -ffunction-sections -fdata-sections)
# A keyboard's process should not carry code that forks, executes programs, sets a ptracer or loads shared objects from
# a path: the patch keeps ggml_abort's backtrace in process (stock ggml forks gdb or lldb). A bump it no longer fits fails.
# whisper-state-timings.patch reads a decode's encoder and decoder time from its own state, and whisper-threadpool.patch
# lets a decode's state run on a thread pool kept with the model, which dictation keeps and Labs › Diagnostics compares.
# whisper-language-choice.patch lets Labs › Automatic listens for the language pick a decode's language among a few, from
# the first window the decode encodes anyway.
find_program(PATCH_EXECUTABLE patch REQUIRED)
FetchContent_Declare(whisper_cpp
    URL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/d1be6fde11ac6e0407606b4e42fe72d34add8037
    URL_HASH SHA256=645445da884df6dbd52b30f82d7be7c01d1767c938714e477e786b88d529e9f4
    TLS_VERIFY ON
    PATCH_COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/ggml-no-debugger.patch
          COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/whisper-state-timings.patch
          COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/whisper-threadpool.patch
          COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/whisper-language-choice.patch)
FetchContent_MakeAvailable(whisper_cpp)

add_library(hexspeech SHARED hexspeech.cpp)
target_compile_features(hexspeech PRIVATE cxx_std_17)
target_link_libraries(hexspeech PRIVATE whisper android log)
target_link_options(hexspeech PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
add_custom_command(TARGET hexspeech POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexspeech> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)

# Faster English dictation (Labs): transcribe.cpp at the commit desktop Hex pins, in a library of its own,
# libhexenglish.so, loaded only when that switch is on. It vendors its own ggml, which builds whisper.cpp's targets'
# names, so it is a separate CMake build. The same patch keeps ggml_abort in process; failing to apply fails the build.
# Every family of models stays in: Settings › Dictation model runs the Mac app's (own.cpp).
include(ExternalProject)
set(HEXENGLISH_FLAGS "-fvisibility=hidden -ffunction-sections -fdata-sections")
# Separate object files by revision. Archive timestamps can predate an existing build.
set(TRANSCRIBE_REV e5570b1e4584eacfb075d245366dc22a940e0f6e)
ExternalProject_Add(transcribe_cpp
    BINARY_DIR ${CMAKE_CURRENT_BINARY_DIR}/transcribe-build-${TRANSCRIBE_REV}
    BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --parallel 3
    URL https://codeload.github.com/anomalyco/transcribe.cpp/tar.gz/${TRANSCRIBE_REV}
    URL_HASH SHA256=bf3057dfcc8f30fb6a65037429923876ac93822a171c4ad92f56b2a7b1fd0b96
    TLS_VERIFY ON
    DOWNLOAD_EXTRACT_TIMESTAMP ON
    PATCH_COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/ggml-no-debugger.patch
    CMAKE_ARGS -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE} -DANDROID_ABI=${ANDROID_ABI}
        -DANDROID_PLATFORM=${ANDROID_PLATFORM} -DANDROID_STL=${ANDROID_STL}
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=${ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES}
        -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM} -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON
        "-DCMAKE_C_FLAGS=${HEXENGLISH_FLAGS}" "-DCMAKE_CXX_FLAGS=${HEXENGLISH_FLAGS} -fvisibility-inlines-hidden"
        -DTRANSCRIBE_BUILD_TESTS=OFF -DTRANSCRIBE_BUILD_EXAMPLES=OFF -DTRANSCRIBE_BUILD_TOOLS=OFF -DTRANSCRIBE_METAL=OFF
        -DTRANSCRIBE_VULKAN=OFF -DTRANSCRIBE_USE_SYSTEM_BLAS=OFF -DTRANSCRIBE_USE_OPENMP=OFF -DTRANSCRIBE_BUILD_SHARED=OFF
        -DTRANSCRIBE_GGML_BACKEND_DL=OFF -DTRANSCRIBE_INSTALL=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF
        -DGGML_CPU_ARM_ARCH=armv8-a
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS <BINARY_DIR>/src/libtranscribe.a <BINARY_DIR>/ggml/src/libggml.a
        <BINARY_DIR>/ggml/src/libggml-cpu.a <BINARY_DIR>/ggml/src/libggml-base.a)
ExternalProject_Get_Property(transcribe_cpp SOURCE_DIR BINARY_DIR)
add_library(hexenglish SHARED hexenglish.cpp own.cpp)
add_dependencies(hexenglish transcribe_cpp)
target_compile_features(hexenglish PRIVATE cxx_std_17)
target_include_directories(hexenglish PRIVATE ${SOURCE_DIR}/include)
target_link_libraries(hexenglish PRIVATE -Wl,--start-group ${BINARY_DIR}/src/libtranscribe.a ${BINARY_DIR}/ggml/src/libggml.a
    ${BINARY_DIR}/ggml/src/libggml-cpu.a ${BINARY_DIR}/ggml/src/libggml-base.a -Wl,--end-group android log)
target_link_options(hexenglish PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
add_custom_command(TARGET hexenglish POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexenglish> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)

# Our own: llama.cpp at v1.2.0 for the language models (own/speech/Language.kt), in a library of its own that is loaded only once one
# of them was downloaded. Its ggml is another one again, so it is built like transcribe.cpp. llama-no-loader.patch takes out
# the calls that would look for more backends in files: the processor's is linked in. It needs a processor with the dot
# product instructions, which Language.kt asks for before it loads this.
ExternalProject_Add(llama_cpp
    URL https://codeload.github.com/ggml-org/llama.cpp/tar.gz/7b923e60af99239b876f33c192b736623ab573cf
    URL_HASH SHA256=f9de435f3b356d0be32198a3db551c100dcf2f6a4c85afb9c0f69a986a422fc0
    TLS_VERIFY ON
    DOWNLOAD_EXTRACT_TIMESTAMP ON
    PATCH_COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/ggml-no-debugger.patch
          COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/llama-no-loader.patch
    CMAKE_ARGS -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE} -DANDROID_ABI=${ANDROID_ABI}
        -DANDROID_PLATFORM=${ANDROID_PLATFORM} -DANDROID_STL=${ANDROID_STL}
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=${ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES}
        -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM} -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON
        "-DCMAKE_C_FLAGS=${HEXENGLISH_FLAGS}" "-DCMAKE_CXX_FLAGS=${HEXENGLISH_FLAGS} -fvisibility-inlines-hidden"
        -DBUILD_SHARED_LIBS=OFF -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_TOOLS=OFF
        -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_SERVER=OFF -DLLAMA_BUILD_APP=OFF -DLLAMA_BUILD_UI=OFF
        -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_OPENSSL=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF
        -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16
    BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --target llama
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS <BINARY_DIR>/src/libllama.a <BINARY_DIR>/ggml/src/libggml.a
        <BINARY_DIR>/ggml/src/libggml-cpu.a <BINARY_DIR>/ggml/src/libggml-base.a)
ExternalProject_Get_Property(llama_cpp SOURCE_DIR BINARY_DIR)
add_library(hexwords SHARED words.cpp)
add_dependencies(hexwords llama_cpp)
target_compile_features(hexwords PRIVATE cxx_std_17)
target_include_directories(hexwords PRIVATE ${SOURCE_DIR}/include ${SOURCE_DIR}/ggml/include)
target_link_libraries(hexwords PRIVATE -Wl,--start-group ${BINARY_DIR}/src/libllama.a ${BINARY_DIR}/ggml/src/libggml.a
    ${BINARY_DIR}/ggml/src/libggml-cpu.a ${BINARY_DIR}/ggml/src/libggml-base.a -Wl,--end-group android log)
target_link_options(hexwords PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
add_custom_command(TARGET hexwords POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexwords> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)

# Our own: audio.cpp for the voices that read aloud (own/speech/Voices.kt) and for knowing somebody's voice again in another
# meeting (own/meeting/MeetingVoices.kt), in a library of its own that is loaded only once a model for one of them was downloaded.
# It has more than a hundred models; AUDIOCPP_MODELS names the ones the app offers. Kokoro, Kitten, Chotu and sanoTTS need eSpeak-ng to know how words sound:
# audio-espeak.patch builds that for Android too, and its data is in assets/espeak. Its ggml.c mixes both kinds of line endings,
# which the patch doesn't fit, so those go first. Like llama.cpp, it needs a processor with the dot product instructions.
find_program(SED_EXECUTABLE sed REQUIRED)
ExternalProject_Add(audio_cpp
    URL https://codeload.github.com/0xShug0/audio.cpp/tar.gz/75530533603eacd70e2402625d17bda7fe15d1f3
    URL_HASH SHA256=0c3903c76c68614346a334e375a4c985db918a695a7ce4599d989e51976ef84a
    TLS_VERIFY ON
    DOWNLOAD_EXTRACT_TIMESTAMP ON
    LIST_SEPARATOR |
    PATCH_COMMAND ${SED_EXECUTABLE} -i "s/\\r$//" external/ggml/src/ggml.c
          COMMAND ${CMAKE_COMMAND} -DPATCH=${PATCH_EXECUTABLE} -DIN=external -DFILE=${CMAKE_CURRENT_LIST_DIR}/ggml-no-debugger.patch -P ${CMAKE_CURRENT_LIST_DIR}/patch-once.cmake
          COMMAND ${CMAKE_COMMAND} -DPATCH=${PATCH_EXECUTABLE} -DIN=. -DFILE=${CMAKE_CURRENT_LIST_DIR}/audio-no-loader.patch -P ${CMAKE_CURRENT_LIST_DIR}/patch-once.cmake
          COMMAND ${CMAKE_COMMAND} -DPATCH=${PATCH_EXECUTABLE} -DIN=. -DFILE=${CMAKE_CURRENT_LIST_DIR}/audio-espeak.patch -P ${CMAKE_CURRENT_LIST_DIR}/patch-once.cmake
    CMAKE_ARGS -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE} -DANDROID_ABI=${ANDROID_ABI}
        -DANDROID_PLATFORM=${ANDROID_PLATFORM} -DANDROID_STL=${ANDROID_STL}
        -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=${ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES}
        -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM} -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON
        "-DCMAKE_C_FLAGS=${HEXENGLISH_FLAGS}" "-DCMAKE_CXX_FLAGS=${HEXENGLISH_FLAGS} -fvisibility-inlines-hidden"
        -DAUDIOCPP_DEPLOYMENT_BUILD=ON -DAUDIOCPP_MODEL_SET=custom
        -DAUDIOCPP_MODELS=pocket_tts|pocket_tts_small|supertonic|neutts_mini|kokoro_tts|lfm3_audio|tiny_voca|chotu_tts|pokka_tts|sanotts|kitten_tts|zonos3|speaker_encoders -DAUDIOCPP_STATIC_ESPEAK=ON
        -DAUDIOCPP_BUILD_C_API=ON -DAUDIOCPP_BUILD_C_API_STATIC=ON -DENGINE_ENABLE_OPENMP=OFF -DGGML_OPENMP=OFF
        -DENGINE_ENABLE_LLAMAFILE=OFF -DENGINE_ENABLE_NATIVE_CPU=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16
    BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --target audiocpp_static --parallel 4
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS <BINARY_DIR>/bin/libaudiocpp.a <BINARY_DIR>/libengine_runtime.a <BINARY_DIR>/libcjson_vendor.a
        <BINARY_DIR>/libyaml_vendor.a <BINARY_DIR>/external/sentencepiece/src/libsentencepiece.a <BINARY_DIR>/ggml/src/libggml.a
        <BINARY_DIR>/_deps/espeak-static/build/lib/libespeak-ng.a <BINARY_DIR>/_deps/espeak-static/build/lib/libucd.a
        <BINARY_DIR>/ggml/src/libggml-cpu.a <BINARY_DIR>/ggml/src/libggml-base.a)
ExternalProject_Add_StepDependencies(audio_cpp patch ${CMAKE_CURRENT_LIST_DIR}/patch-once.cmake ${CMAKE_CURRENT_LIST_DIR}/ggml-no-debugger.patch
    ${CMAKE_CURRENT_LIST_DIR}/audio-no-loader.patch ${CMAKE_CURRENT_LIST_DIR}/audio-espeak.patch)
ExternalProject_Get_Property(audio_cpp SOURCE_DIR BINARY_DIR)
add_library(hexvoice SHARED voices.cpp)
add_dependencies(hexvoice audio_cpp)
target_compile_features(hexvoice PRIVATE cxx_std_17)
target_include_directories(hexvoice PRIVATE ${SOURCE_DIR}/include)
target_link_libraries(hexvoice PRIVATE -Wl,--start-group ${BINARY_DIR}/bin/libaudiocpp.a ${BINARY_DIR}/libengine_runtime.a
    ${BINARY_DIR}/libcjson_vendor.a ${BINARY_DIR}/libyaml_vendor.a ${BINARY_DIR}/external/sentencepiece/src/libsentencepiece.a
    ${BINARY_DIR}/_deps/espeak-static/build/lib/libespeak-ng.a ${BINARY_DIR}/_deps/espeak-static/build/lib/libucd.a
    ${BINARY_DIR}/ggml/src/libggml.a ${BINARY_DIR}/ggml/src/libggml-cpu.a ${BINARY_DIR}/ggml/src/libggml-base.a
    -Wl,--end-group android log)
# The C++ library marks the types behind std::function as visible, whatever the flags say; the list hides them again.
target_link_options(hexvoice PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL
    -Wl,--version-script=${CMAKE_CURRENT_LIST_DIR}/only-jni.map)
add_custom_command(TARGET hexvoice POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexvoice> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)

# Our own: Freya's Miskal, a very small model for English, on its authors' engine in Rust, in a library of its own that loads only
# once that model is chosen (own/speech/Freya.kt). miskal-in-app.patch lets a dictation be stopped halfway and keeps a fault inside
# the call: as published, one would end the app. Cargo checks what the engine needs against the hashes in its Cargo.lock.
# Needs cargo and `rustup target add aarch64-linux-android`.
find_program(CARGO_EXECUTABLE cargo HINTS $ENV{HOME}/.cargo/bin REQUIRED)
ExternalProject_Add(miskal
    URL https://codeload.github.com/freyavoiceai/miskal/tar.gz/8bd09632c250f84f52153f9a3393c2b67b28cbce
    URL_HASH SHA256=8e4fca91a77c6d2f34f28b1a9dbea92be970f1919d137751c0ddbd57a9f85bce
    TLS_VERIFY ON
    DOWNLOAD_EXTRACT_TIMESTAMP ON
    PATCH_COMMAND ${PATCH_EXECUTABLE} -p1 -N -t -F0 -i ${CMAKE_CURRENT_LIST_DIR}/miskal-in-app.patch
    CONFIGURE_COMMAND ""
    # One of those crates is also built as a shared library, which takes the phone's linker.
    BUILD_COMMAND ${CMAKE_COMMAND} -E env CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=${ANDROID_TOOLCHAIN_ROOT}/bin/aarch64-linux-android${ANDROID_PLATFORM_LEVEL}-clang
        ${CARGO_EXECUTABLE} rustc --release --locked --lib --crate-type staticlib --target aarch64-linux-android
        --manifest-path <SOURCE_DIR>/Cargo.toml --target-dir <BINARY_DIR>
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS <BINARY_DIR>/aarch64-linux-android/release/liblct_engine.a)
ExternalProject_Get_Property(miskal SOURCE_DIR BINARY_DIR)
add_library(hexfreya SHARED freya.cpp)
add_dependencies(hexfreya miskal)
target_compile_features(hexfreya PRIVATE cxx_std_17)
target_include_directories(hexfreya PRIVATE ${SOURCE_DIR}/include)
target_link_libraries(hexfreya PRIVATE ${BINARY_DIR}/aarch64-linux-android/release/liblct_engine.a)
target_link_options(hexfreya PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
add_custom_command(TARGET hexfreya POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexfreya> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)

# Our own: what the desktop makes of an annotation (own/annotate/), from its own files, which android/annotate links to. Cargo
# itself knows whether anything changed. One of its crates is C, which takes the phone's compiler.
ExternalProject_Add(annotate
    SOURCE_DIR ${CMAKE_CURRENT_LIST_DIR}/../../../../annotate
    DOWNLOAD_COMMAND ""
    CONFIGURE_COMMAND ""
    BUILD_ALWAYS ON
    BUILD_COMMAND ${CMAKE_COMMAND} -E env CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=${ANDROID_TOOLCHAIN_ROOT}/bin/aarch64-linux-android${ANDROID_PLATFORM_LEVEL}-clang
        CC_aarch64_linux_android=${ANDROID_TOOLCHAIN_ROOT}/bin/aarch64-linux-android${ANDROID_PLATFORM_LEVEL}-clang AR_aarch64_linux_android=${CMAKE_AR}
        ${CARGO_EXECUTABLE} rustc --release --locked --lib --crate-type staticlib --target aarch64-linux-android
        --manifest-path <SOURCE_DIR>/Cargo.toml --target-dir <BINARY_DIR>
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS <BINARY_DIR>/aarch64-linux-android/release/libhexannotate.a)
ExternalProject_Get_Property(annotate BINARY_DIR)
add_library(hexannotate SHARED annotate.cpp)
add_dependencies(hexannotate annotate)
target_compile_features(hexannotate PRIVATE cxx_std_17)
target_link_libraries(hexannotate PRIVATE ${BINARY_DIR}/aarch64-linux-android/release/libhexannotate.a)
target_link_options(hexannotate PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
add_custom_command(TARGET hexannotate POST_BUILD VERBATIM
    COMMAND ${CMAKE_COMMAND} -DNM=${CMAKE_NM} -DLIB=$<TARGET_FILE:hexannotate> -P ${CMAKE_CURRENT_LIST_DIR}/check-imports.cmake)
