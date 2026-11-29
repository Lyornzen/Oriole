# Oriole R8 / ProGuard rules
-keepattributes Signature,InnerClasses,EnclosingMethod

# Keep enum values intact for Compose state & collections
-keepclassmembers class * extends java.lang.Enum {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Coroutines & Compose compatibility
-dontwarn kotlinx.coroutines.**
-dontwarn androidx.compose.**
