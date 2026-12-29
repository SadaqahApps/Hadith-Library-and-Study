# Keep Room entities and serialization models
-keepclassmembers class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep @kotlinx.serialization.Serializable class * { *; }
