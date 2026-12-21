# Preserve JNI bridges, Tauri plugin annotations/reflection, and gomobile bindings for R8 release builds.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keep @app.tauri.annotation.TauriPlugin class * { *; }
-keep @app.tauri.annotation.InvokeArg class * { *; }
-keepclassmembers class * {
    @app.tauri.annotation.Command <methods>;
    @app.tauri.annotation.ActivityCallback <methods>;
    @app.tauri.annotation.PermissionCallback <methods>;
}

-keep class app.tauri.** { *; }
-keep class io.github.clash_verge_rev.clash_verge_rev.** { *; }
-keep class go.** { *; }
-keep class lib.** { *; }

-dontwarn go.**
-dontwarn lib.**
-dontwarn app.tauri.**
