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

# Intentionally omitted optional Play Services FIDO2 / Tasks classes referenced by
# GeckoView WebAuthnTokenManager (WebAuthn/FIDO2 disabled in runtime YAML for zero-GMS).
-dontwarn com.google.android.gms.fido.Fido
-dontwarn com.google.android.gms.fido.common.Transport
-dontwarn com.google.android.gms.fido.fido2.Fido2ApiClient
-dontwarn com.google.android.gms.fido.fido2.api.common.Algorithm
-dontwarn com.google.android.gms.fido.fido2.api.common.Attachment
-dontwarn com.google.android.gms.fido.fido2.api.common.AttestationConveyancePreference
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticationExtensions$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticationExtensions
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticationExtensionsClientOutputs
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticationExtensionsCredPropsOutputs
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorAssertionResponse
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorAttestationResponse
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorErrorResponse
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorResponse
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorSelectionCriteria$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.AuthenticatorSelectionCriteria
-dontwarn com.google.android.gms.fido.fido2.api.common.BrowserPublicKeyCredentialCreationOptions$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.BrowserPublicKeyCredentialCreationOptions
-dontwarn com.google.android.gms.fido.fido2.api.common.BrowserPublicKeyCredentialRequestOptions$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.BrowserPublicKeyCredentialRequestOptions
-dontwarn com.google.android.gms.fido.fido2.api.common.EC2Algorithm
-dontwarn com.google.android.gms.fido.fido2.api.common.ErrorCode
-dontwarn com.google.android.gms.fido.fido2.api.common.FidoAppIdExtension
-dontwarn com.google.android.gms.fido.fido2.api.common.FidoCredentialDetails
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredential
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialCreationOptions$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialCreationOptions
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialDescriptor
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialParameters
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialRequestOptions$Builder
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialRequestOptions
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialRpEntity
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialType
-dontwarn com.google.android.gms.fido.fido2.api.common.PublicKeyCredentialUserEntity
-dontwarn com.google.android.gms.fido.fido2.api.common.RSAAlgorithm
-dontwarn com.google.android.gms.fido.fido2.api.common.ResidentKeyRequirement
-dontwarn com.google.android.gms.tasks.OnFailureListener
-dontwarn com.google.android.gms.tasks.OnSuccessListener
-dontwarn com.google.android.gms.tasks.Task

# Optional Guava classes referenced by GeckoView HLS media wrapper without POM metadata.
-dontwarn com.google.common.base.Predicate
-dontwarn com.google.common.collect.ImmutableList
-dontwarn com.google.common.collect.UnmodifiableIterator

# Strip verbose/debug/info Log calls in release builds (preserve Log.w / Log.e).
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
