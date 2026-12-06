cmake_minimum_required(VERSION 3.16)

project(bitchord_audio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

foreach(suffix "" _DEBUG _RELEASE _RELWITHDEBINFO _MINSIZEREL)
    set(CMAKE_LIBRARY_OUTPUT_DIRECTORY${suffix} ${CMAKE_BINARY_DIR})
    set(CMAKE_RUNTIME_OUTPUT_DIRECTORY${suffix} ${CMAKE_BINARY_DIR})
endforeach()

set(BITCHORD_AUDIO_SOURCES
    wasapi_exclusive.cpp
    asio_engine.cpp
)

add_library(bitchord_audio SHARED
    ${BITCHORD_AUDIO_SOURCES}
    audio_jni.cpp
)
set_target_properties(bitchord_audio PROPERTIES PREFIX "")

if(DEFINED ENV{JAVA_HOME})
    target_include_directories(bitchord_audio PRIVATE
        $ENV{JAVA_HOME}/include
        $ENV{JAVA_HOME}/include/win32
    )
else()
    find_package(JNI REQUIRED)
    target_include_directories(bitchord_audio PRIVATE ${JNI_INCLUDE_DIRS})
endif()

target_link_libraries(bitchord_audio PRIVATE ole32 uuid avrt advapi32 user32)

add_executable(bitchord_audio_tests
    ${BITCHORD_AUDIO_SOURCES}
    audio_tests.cpp
)
target_link_libraries(bitchord_audio_tests PRIVATE ole32 uuid avrt advapi32 user32)

if(MINGW)
    target_link_options(bitchord_audio PRIVATE -static -static-libgcc -static-libstdc++)
    target_link_options(bitchord_audio_tests PRIVATE -static -static-libgcc -static-libstdc++)
endif()
