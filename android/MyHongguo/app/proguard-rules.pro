-keep class dev.margbug.myhongguo.bridge.NativeBridge { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class dev.margbug.myhongguo.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.margbug.myhongguo.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
