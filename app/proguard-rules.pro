# ProGuard rules for Old Keep

# Remove all logging calls for release builds to reduce size and prevent logging of sensitive data
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
    public static *** w(...);
}

# Keep Room database entities and DAOs
-keep class dev.catone.old_keep.data.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Keep Hilt components
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.lifecycle.HiltViewModel { *; }

# Keep Compose classes
-keep class androidx.compose.** { *; }

# Keep JSON parsing classes (org.json)
-keep class org.json.** { *; }

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Parcelable and Serializable
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
-keepnames class * implements java.io.Serializable

# Keep data classes (for JSON serialization/deserialization)
-keep class dev.catone.old_keep.data.Note { *; }

# Keep Hilt Android entry points
-keep class * extends dagger.hilt.android.EntryPoint { *; }

# Keep Dagger component interfaces
-keep interface * extends dagger.Module { *; }

# Remove Log.wtf (What a Terrible Failure) as well
-assumenosideeffects class android.util.Log {
    public static *** wtf(...);
}
