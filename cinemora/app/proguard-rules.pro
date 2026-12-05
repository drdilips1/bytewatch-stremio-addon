# Cinemora release rules. R8 removes unused code; names are kept (-dontobfuscate) so crash reports stay
# readable and nothing found by reflection is renamed.
-dontobfuscate

# SMB (smbj) and its event bus and crypto are found reflectively (JCE providers, annotated handlers).
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn com.hierynomus.**
-dontwarn net.engio.mbassy.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn javax.naming.**
-dontwarn javax.annotation.**

# kotlinx.serialization is used through JsonElement only (no generated serializers), nothing to keep.
-dontwarn kotlinx.serialization.**

# OkHttp optional platforms.
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Keep line numbers in crash traces.
-keepattributes SourceFile,LineNumberTable

# The FFmpeg audio renderer is created by reflection in DefaultRenderersFactory.
-keep class androidx.media3.decoder.ffmpeg.** { *; }

# The video effect pipeline is created by reflection when colour adjustment is on.
-keep class androidx.media3.effect.** { *; }

# dcerpc (share listing) builds java.rmi.UnmarshalException only for malformed server replies; Android has no
# java.rmi, so that path raises NoClassDefFoundError, which Smb.listShares catches as a Throwable.
-dontwarn java.rmi.**

# Google Cast finds its options class by name (manifest meta-data).
-keep class com.cinemora.app.core.cast.CastOptionsProvider { <init>(); }
