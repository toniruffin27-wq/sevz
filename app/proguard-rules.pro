# Sevz 0.1.30: R8 shrink/optimize for the release APK. Keep what native code and Android look up by name.
# JNI: libgsllm.so binds Java_com_sourceai_sevz_LocalLlm_* and calls LocalLlm$Piece.onPiece([B) back by name.
-keep class com.sourceai.sevz.LocalLlm { native <methods>; }
-keep interface com.sourceai.sevz.LocalLlm$Piece { *; }
-keepclassmembers class * implements com.sourceai.sevz.LocalLlm$Piece { public void onPiece(byte[]); }
# readable stack traces in Sevz's own logs
-keepattributes SourceFile,LineNumberTable

# 0.1.30 offline speech: sherpa-onnx streaming Zipformer JNI bindings (libsherpa-onnx-jni.so + libonnxruntime.so)
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn kotlin.**
-dontwarn com.k2fsa.sherpa.onnx.**
