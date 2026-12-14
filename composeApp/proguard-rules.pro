# R8 / ProGuard rules for the release build.
# AndroidX / Compose / CameraX / ML Kit / kotlinx.* ship their own consumer rules.

# Filament: JNI がクラス・フィールド・メソッド名で参照するため、難読化・削除しない。
-keep class com.google.android.filament.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
