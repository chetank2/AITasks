# Keep manifest data classes for reflective JSON parsing
-keep class com.localskills.app.skill.manifest.** { *; }
-keepclassmembers class com.localskills.app.skill.manifest.** { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.localskills.app.**$$serializer { *; }
-keepclassmembers class com.localskills.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.localskills.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# MediaPipe GenAI references protobuf metadata annotations that are not
# packaged in protobuf-javalite at runtime. They are not needed by the app.
-dontwarn com.google.protobuf.Internal$ProtoMethodMayReturnNull
-dontwarn com.google.protobuf.Internal$ProtoNonnullApi
-dontwarn com.google.protobuf.ProtoField
-dontwarn com.google.protobuf.ProtoPresenceBits
-dontwarn com.google.protobuf.ProtoPresenceCheckedField
