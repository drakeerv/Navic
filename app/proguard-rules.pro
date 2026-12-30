-dontobfuscate

-keepattributes SourceFile, LineNumberTable
-keepattributes *Annotation*

-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
# KTagLib constructs Metadata/AudioProperties from JNI and binds native methods by name
-keep class com.simplecityapps.ktaglib.** { *; }
-keepnames class paige.navic.**,dev.zt64.** { *; }

# org.jellyfin.sdk:jellyfin-core-android's blanket consumer rule is ignored in app/build.gradle.kts
# so R8 can shrink unused models. Keep exception types and WebSocket message subtypes used by ApiSerializer.
-keep class org.jellyfin.sdk.api.client.exception.**.* { *; }
-keep class * implements org.jellyfin.sdk.model.api.InboundWebSocketMessage { *; }
-keep class * implements org.jellyfin.sdk.model.api.OutboundWebSocketMessage { *; }

# net.i2p.crypto:eddsa references a jdk-only class in an instanceof check, dead on android
-dontwarn sun.security.x509.X509Key
