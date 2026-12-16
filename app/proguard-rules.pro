-keepclassmembers class * {
    @kotlinx.serialization.Serializable <methods>;
}
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-dontwarn okhttp3.**
-dontwarn okio.**
