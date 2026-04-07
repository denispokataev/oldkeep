# ProGuard rules for Old Keep - Updated Version
# This file addresses issues found after refactoring (see PROGUARD_ANALYSIS.md)

# ============================================================================
# Android Components - CRITICAL
# Classes referenced by Android system via reflection MUST be kept
# ============================================================================
-keep class dev.catone.old_keep.OldKeepApplication { *; }
-keep class dev.catone.old_keep.ui.MainActivity { *; }
-keep class dev.catone.old_keep.receivers.ReminderReceiver { *; }
-keep class dev.catone.old_keep.receivers.BootReceiver { *; }

# ============================================================================
# Hilt (Dagger) Dependency Injection
# ============================================================================
# Keep Hilt Android Entry Points
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }

# Keep Hilt components
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Keep Hilt ViewModels
-keep class * extends dagger.hilt.android.lifecycle.HiltViewModel { *; }

# Keep Hilt Android entry points interface
-keep class * extends dagger.hilt.android.EntryPoint { *; }

# Keep Dagger modules (both interfaces and classes)
-keep interface * extends dagger.Module { *; }
-keep class * extends dagger.Module { *; }

# Keep Dagger component interfaces
-keep interface * extends dagger.Component { *; }

# ============================================================================
# Room Database
# ============================================================================
# Keep all data classes (entities, DAOs, repositories, etc.)
-keep class dev.catone.old_keep.data.** { *; }

# Explicitly keep Room annotations (redundant but safe)
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Migration class * { *; }

# ============================================================================
# WorkManager
# ============================================================================
# Keep Worker classes (required for WorkManager to instantiate workers)
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }

# ============================================================================
# Kotlin Serialization
# ============================================================================
# Keep classes with @Serializable annotation
-keep @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers class * extends kotlinx.serialization.KSerializer {
    *** serialize(...);
    *** deserialize(...);
}

# ============================================================================
# Parcelable and Serializable
# ============================================================================
# Keep Parcelable implementations and their CREATOR fields
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# Keep Serializable class names (but allow member obfuscation)
-keepnames class * implements java.io.Serializable

# ============================================================================
# Kotlin Objects (Singletons)
# ============================================================================
# Preserve Kotlin object class names (singletons accessed via static INSTANCE field)
-keep class dev.catone.old_keep.utils.TimestampFormatter { *; }
-keep class dev.catone.old_keep.utils.PermissionHelper { *; }
-keep class dev.catone.old_keep.ui.theme.Theme { *; }
-keep class dev.catone.old_keep.ui.theme.Color { *; }

# ============================================================================
# Services and Business Logic
# ============================================================================
-keep class dev.catone.old_keep.services.ReminderScheduler { *; }
-keep class dev.catone.old_keep.reminder.ReminderManager { *; }

# ============================================================================
# Optional: Full packages (use if errors persist with selective rules)
# Uncomment if you encounter runtime ClassNotFoundException for these packages
# ============================================================================
#-keep class dev.catone.old_keep.ui.** { *; }
#-keep class dev.catone.old_keep.di.** { *; }

# ============================================================================
# Optional: Compose (usually not needed but can help with reflection issues)
# ============================================================================
-keep class androidx.compose.** { *; }

# ============================================================================
# Optional: Keep native methods
# ============================================================================
-keepclasseswithmembernames class * {
    native <methods>;
}

# ============================================================================
# Remove logging and debug code for release builds
# ============================================================================
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
    public static *** w(...);
    public static *** wtf(...);
}

# ============================================================================
# Keep generic signatures for reflection
# ============================================================================
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes RuntimeVisibleAnnotations
-keepattributes RuntimeInvisibleAnnotations
-keepattributes RuntimeVisibleParameterAnnotations
-keepattributes RuntimeInvisibleParameterAnnotations
-keepattributes EnclosingMethod

# ============================================================================
# Keep class members that may be accessed via reflection
# ============================================================================
-keepclassmembers class * {
    @androidx.room.* <methods>;
    @dagger.* <methods>;
    @javax.inject.* <methods>;
}

# ============================================================================
# Prevent obfuscation of classes referenced from XML (layouts, manifests)
# ============================================================================
-keep class * extends android.app.Application
-keep class * extends android.app.Service
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.content.ContentProvider
-keep class * extends android.app.backup.BackupAgentHelper
-keep class * extends android.preference.Preference

# ============================================================================
# SQLCipher / net.zetetic.database (for encrypted database)
# ============================================================================
-keep class net.zetetic.database.** { *; }
-keepclassmembers class net.zetetic.database.** { *; }

