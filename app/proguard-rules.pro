# Keep Tink classes used via reflection/registry
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Keep Room generated classes
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Keep CameraX / Hilt / WorkManager reflective classes
-keep class androidx.hilt.work.** { *; }
-keep class com.example.securegallery.data.worker.** { *; }
-dontwarn com.google.common.util.concurrent.**
