# SPDX-License-Identifier: MPL-2.0

# Preserve annotations, generics, inner classes, and stack-trace line info.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Native method signatures and enclosing class names.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# GeckoView & Gecko runtime classes accessed over JNI and reflection.
-keep class org.mozilla.gecko.** { *; }
-keep class org.mozilla.geckoview.** { *; }
-keep class * extends org.mozilla.gecko.mozglue.JNIObject { *; }

# Gecko JNI and reflection target annotations.
-keep @interface org.mozilla.gecko.annotation.WrapForJNI
-keep @org.mozilla.gecko.annotation.WrapForJNI class *
-keepclassmembers,includedescriptorclasses class * {
    @org.mozilla.gecko.annotation.WrapForJNI *;
}
-keepclasseswithmembers,includedescriptorclasses class * {
    @org.mozilla.gecko.annotation.WrapForJNI <methods>;
}
-keepclasseswithmembers,includedescriptorclasses class * {
    @org.mozilla.gecko.annotation.WrapForJNI <fields>;
}
-keepclassmembers,includedescriptorclasses @org.mozilla.gecko.annotation.WrapForJNI class * {
    *;
}

-keep @interface org.mozilla.gecko.annotation.JNITarget
-keep @org.mozilla.gecko.annotation.JNITarget class *
-keepclassmembers @org.mozilla.gecko.annotation.JNITarget class * { *; }
-keepclassmembers class * {
    @org.mozilla.gecko.annotation.JNITarget *;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.JNITarget <methods>;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.JNITarget <fields>;
}

-keep @interface org.mozilla.gecko.annotation.WebRTCJNITarget
-keep @org.mozilla.gecko.annotation.WebRTCJNITarget class *
-keepclassmembers @org.mozilla.gecko.annotation.WebRTCJNITarget class * { *; }
-keepclassmembers class * {
    @org.mozilla.gecko.annotation.WebRTCJNITarget *;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.WebRTCJNITarget <methods>;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.WebRTCJNITarget <fields>;
}

-keep @interface org.mozilla.gecko.annotation.ReflectionTarget
-keep @org.mozilla.gecko.annotation.ReflectionTarget class *
-keepclassmembers @org.mozilla.gecko.annotation.ReflectionTarget class * { *; }
-keepclassmembers class * {
    @org.mozilla.gecko.annotation.ReflectionTarget *;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.ReflectionTarget <methods>;
}
-keepclasseswithmembers class * {
    @org.mozilla.gecko.annotation.ReflectionTarget <fields>;
}

# Room database, entities, and generated DAO implementations.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class io.github.word_sys.corsac.storage.CorsacDatabase* { *; }
-keep class io.github.word_sys.corsac.storage.entity.** { *; }
-keep class io.github.word_sys.corsac.storage.dao.** { *; }

# PreferenceFragmentCompat subclasses and Preference widgets inflated by XML class names.
-keep public class * extends androidx.preference.PreferenceFragmentCompat {
    public <init>();
}
-keep public class * extends androidx.preference.Preference {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
    public <init>(android.content.Context, android.util.AttributeSet, int, int);
}

# Custom XML Views inflated by layout XML (e.g., HomeView, BrowserToolbarView).
-keep public class io.github.word_sys.corsac.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# SnakeYAML classes used by GeckoView DebugConfig for runtime YAML parsing.
-keep class org.yaml.snakeyaml.constructor.** { public <init>(...); public <methods>; }
-keep class org.yaml.snakeyaml.introspector.** { public <init>(...); public <methods>; }
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.FeatureDescriptor
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor

# Standard Parcelable and Enum keep rules.
-keepclassmembers class * implements android.os.Parcelable {
    static android.os.Parcelable$Creator CREATOR;
}
-keepclassmembers class * extends java.lang.Enum {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
