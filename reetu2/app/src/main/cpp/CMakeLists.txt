cmake_minimum_required(VERSION 3.22.1)
project(mithi_espeak C)

add_library(ucd STATIC
    espeak-ng/ucd-tools/src/case.c
    espeak-ng/ucd-tools/src/categories.c
    espeak-ng/ucd-tools/src/ctype.c
    espeak-ng/ucd-tools/src/proplist.c
    espeak-ng/ucd-tools/src/scripts.c
    espeak-ng/ucd-tools/src/tostring.c
)
set_property(TARGET ucd PROPERTY POSITION_INDEPENDENT_CODE ON)
target_include_directories(ucd PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/ucd-tools/include)

add_library(espeak_ng_core STATIC
    espeak-ng/libespeak-ng/common.c
    espeak-ng/libespeak-ng/mnemonics.c
    espeak-ng/libespeak-ng/error.c
    espeak-ng/libespeak-ng/ieee80.c
    espeak-ng/libespeak-ng/compiledata.c
    espeak-ng/libespeak-ng/compiledict.c
    espeak-ng/libespeak-ng/dictionary.c
    espeak-ng/libespeak-ng/encoding.c
    espeak-ng/libespeak-ng/intonation.c
    espeak-ng/libespeak-ng/langopts.c
    espeak-ng/libespeak-ng/numbers.c
    espeak-ng/libespeak-ng/phoneme.c
    espeak-ng/libespeak-ng/phonemelist.c
    espeak-ng/libespeak-ng/readclause.c
    espeak-ng/libespeak-ng/setlengths.c
    espeak-ng/libespeak-ng/soundicon.c
    espeak-ng/libespeak-ng/spect.c
    espeak-ng/libespeak-ng/ssml.c
    espeak-ng/libespeak-ng/synthdata.c
    espeak-ng/libespeak-ng/synthesize.c
    espeak-ng/libespeak-ng/tr_languages.c
    espeak-ng/libespeak-ng/translate.c
    espeak-ng/libespeak-ng/translateword.c
    espeak-ng/libespeak-ng/voices.c
    espeak-ng/libespeak-ng/wavegen.c
    espeak-ng/libespeak-ng/speech.c
    espeak-ng/libespeak-ng/espeak_api.c
)
set_property(TARGET espeak_ng_core PROPERTY POSITION_INDEPENDENT_CODE ON)
target_include_directories(espeak_ng_core PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/include
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/include/compat
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/libespeak-ng
)
target_include_directories(espeak_ng_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/include
)
target_compile_definitions(espeak_ng_core PRIVATE
    LIBESPEAK_NG_EXPORT=1
    PATH_ESPEAK_DATA=\"/data/local/tmp/espeak-ng-data\"
)
target_compile_options(espeak_ng_core PRIVATE
    -fPIC
    -fno-exceptions
    -fwrapv
    -Wno-format-truncation
    -Wno-unused-parameter
)
target_link_libraries(espeak_ng_core PRIVATE ucd m)

add_library(mithi_espeak SHARED
    mithi_espeak_jni.c
)
target_include_directories(mithi_espeak PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak-ng/include
)
target_link_libraries(mithi_espeak PRIVATE espeak_ng_core m)
