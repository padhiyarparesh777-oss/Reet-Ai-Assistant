# Keep provider/JSON model classes used via reflection-free serialization paths.
-keep class com.reet.reetu2.ai.** { *; }
-keep class com.reet.reetu2.voice.NativeEspeakG2p { *; }
-keep class com.chaquo.python.** { *; }
-keep class ai.onnxruntime.** { *; }
-keepattributes Signature
-dontwarn org.apache.pdfbox.**
-dontwarn org.apache.fontbox.**
