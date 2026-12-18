# JNI entry points of libhgbridge.so are resolved by exact class and method name.
-keep class dev.margbug.myhongguo.bridge.NativeBridge { *; }

# Keep kotlinx.serialization companions and serializers across model and data packages
# (including LocalWatchEntry and cold-start feed startup metadata cache).
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers class dev.margbug.myhongguo.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.margbug.myhongguo.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class dev.margbug.myhongguo.data.** {
    *** Companion;
}
-keepclasseswithmembers class dev.margbug.myhongguo.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3 & OkHttp defensive rules
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory { *; }
-keep class androidx.media3.exoplayer.dash.DashMediaSource$Factory { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
