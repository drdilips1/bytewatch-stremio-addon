# The voice engine's native library finds these classes, fields and methods by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepattributes SourceFile,LineNumberTable
# The engine's native code calls this callback's invoke(float[]): Integer by name and signature.
-keep class com.hindiawaaz.app.CancelCheck { *; }
