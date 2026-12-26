# Keep provider/JSON model classes used via reflection-free serialization paths.
-keep class com.reet.ai.ai.** { *; }
-keepattributes Signature
-dontwarn org.apache.pdfbox.**
-dontwarn org.apache.fontbox.**
