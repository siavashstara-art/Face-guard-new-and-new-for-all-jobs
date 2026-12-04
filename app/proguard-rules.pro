# FaceCard / AFRINA ProGuard & R8 Keep Rules

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room entities and database subclasses
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Moshi / JSON & reflection safety
-keepclasseswithmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep class com.example.afrina.facecard.model.** { *; }
-keep class com.example.afrina.core.model.** { *; }

# CameraX & Lifecycle safety
-keep class androidx.camera.** { *; }
