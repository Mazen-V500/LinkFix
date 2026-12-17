# Shizuku API, AIDL server stubs, provider, and reflection-invoked helpers
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Shizuku UserService (loaded in a separate privileged process) and AIDL IPC contract
-keep class com.linkfix.app.shizuku.ShellUserService { *; }
-keep class com.linkfix.app.IShellService { *; }
-keep class com.linkfix.app.IShellService$** { *; }
-keep class com.linkfix.app.security.InputValidator { *; }

# AndroidX AppCompat per-app locale metadata service (Android 12)
-keep class androidx.appcompat.app.AppLocalesMetadataHolderService { *; }

# JSON backup codec and models
-keep class com.linkfix.app.data.BackupCodec { *; }
-keep class com.linkfix.app.data.ParsedBackup { *; }
-keep class com.linkfix.app.data.PackageBackupEntry { *; }

# Preserve generic signatures, annotations, and any future JNI native method signatures
-keepattributes Signature,InnerClasses,EnclosingMethod,Exceptions,*Annotation*
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
