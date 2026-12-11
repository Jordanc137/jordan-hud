# ---------------------------------------------------------------------------
# JORDAN HUD - R8 / ProGuard rules
#
# R8 shrinks, optimizes and obfuscates the RELEASE build. These rules keep the
# few entry points Android needs by reflection, and let everything else be
# renamed/stripped. This hardens the distributed APK against casual reverse
# engineering; it does not hide the published source.
# ---------------------------------------------------------------------------

# Keep the launcher Activity (declared in the manifest, resolved by name).
-keep class com.jordan.jarvislauncher.MainActivity { *; }

# Custom Views are inflated from XML by name, so keep their class names and the
# (Context, AttributeSet) constructors. Their internals can still be obfuscated.
-keepclasseswithmembers class * extends android.view.View {
    public <init>(android.content.Context, android.util.AttributeSet);
}

# Keep annotations and source-file/line info useful for crash reports.
-keepattributes *Annotation*, SourceFile, LineNumberTable

# Rename the source file in stack traces to a single token.
-renamesourcefileattribute SourceFile

# AndroidX ships its own consumer rules; nothing extra is required here.
