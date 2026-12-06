-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }

-keepclassmembers class com.pavluu.lockgo.**$$serializer { *; }
-keepclassmembers class com.pavluu.lockgo.** { *** Companion; }
-keepclasseswithmembers class com.pavluu.lockgo.** {
    kotlinx.serialization.KSerializer serializer(...);
}
