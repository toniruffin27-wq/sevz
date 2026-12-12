# Sevz 0.1.7: R8 shrink/optimize for the release APK. Keep what native code and Android look up by name.
# JNI: libgsllm.so binds Java_com_sourceai_sevz_LocalLlm_* and calls LocalLlm$Piece.onPiece([B) back by name.
-keep class com.sourceai.sevz.LocalLlm { native <methods>; }
-keep interface com.sourceai.sevz.LocalLlm$Piece { *; }
-keepclassmembers class * implements com.sourceai.sevz.LocalLlm$Piece { public void onPiece(byte[]); }
# readable stack traces in Sevz's own logs
-keepattributes SourceFile,LineNumberTable

# 0.1.29 offline speech: Vosk binds libvosk.so through JNA (looked up by name at runtime)
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**
