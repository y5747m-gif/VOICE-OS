# FARES BLUR — ProGuard / R8 rules

# TensorFlow Lite keeps interpreter classes reachable through reflection.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Room generated implementations
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**

# WorkManager instantiates workers by name.
-keep class com.faresblur.network.** extends androidx.work.ListenableWorker { <init>(...); }

# Keep entities/enums used by Room type converters
-keepclassmembers enum com.faresblur.core.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Accessibility + VPN services are referenced from the manifest only.
-keep class com.faresblur.services.accessibility.FaresAccessibilityService { *; }
-keep class com.faresblur.services.vpn.FaresVpnService { *; }
