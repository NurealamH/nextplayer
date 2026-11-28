# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-dontwarn org.xmlpull.v1.**
-dontnote org.xmlpull.v1.**

# SMBJ loads the SPNEGO authenticator factory through Class.forName().
-keep class com.hierynomus.smbj.auth.SpnegoAuthenticator$Factory { <init>(); }

# mbassador discovers SMBJ event handlers by their @Handler annotation.
-keepclassmembers class com.hierynomus.** {
    @net.engio.mbassy.listener.Handler <methods>;
}

# Bouncy Castle registers JCA implementations by class name. SFTP uses an
# app-specific provider name so Android's stripped platform BC is untouched.
-keep class org.bouncycastle.jcajce.provider.** { public <init>(...); }
-keep class org.bouncycastle.jce.provider.** { public <init>(...); }

# mbassador creates the default handler invocation through Class.getConstructor().
-keepclassmembers,allowobfuscation class net.engio.mbassy.dispatch.ReflectiveHandlerInvocation {
    public <init>(net.engio.mbassy.subscription.SubscriptionContext);
}

# Optional runtime dependencies of the network libraries (smbj, mbassador,
# okhttp/bouncycastle) that are not present on Android. Safe to ignore.
-dontwarn javax.el.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.ietf.jgss.**
-dontwarn org.openjsse.**
-dontwarn java.rmi.UnmarshalException

# Preserve filenames and line numbers for CrashCatcher stack traces
-keepattributes SourceFile,LineNumberTable
-keep class dev.anilbeesetti.nextplayer.crash.** { *; }

# Preserve NextLib JNI classes & Media3 extensions / playback services
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keepclassmembers class * extends androidx.media3.common.Player { *; }
-keepclassmembers class * extends androidx.media3.exoplayer.Renderer { *; }
-keep class * extends androidx.media3.session.MediaSessionService { *; }
-keep class * extends androidx.media3.session.MediaLibraryService { *; }

# Preserve FileProvider & AndroidManifest components
-keep class androidx.core.content.FileProvider { *; }

# Preserve Room Database implementations & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }

# Preserve Koin DI modules, ViewModels, & Serializable models
-keep class dev.anilbeesetti.nextplayer.NextPlayerApplication { *; }
-keep @org.koin.core.annotation.KoinViewModel class * { *; }
-keep @org.koin.core.annotation.Module class * { *; }
-keep @org.koin.core.annotation.Single class * { *; }
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
-keep,includedescriptorclasses class dev.anilbeesetti.nextplayer.core.model.**$$serializer { *; }
-keepclassmembers class dev.anilbeesetti.nextplayer.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.anilbeesetti.nextplayer.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve MX Share P2P engine, foreground service, and QR pairing stack
-keep class dev.anilbeesetti.nextplayer.feature.share.** { *; }
-keep class androidx.camera.** { *; }
-keepclassmembers class * extends androidx.camera.core.impl.Config$Option { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
-dontwarn androidx.camera.**
