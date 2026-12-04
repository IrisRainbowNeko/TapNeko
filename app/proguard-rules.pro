# Shizuku starts the user service in its own process by class name (reflection on its constructor).
-keep class com.local.phoneagent.ShellService { <init>(...); *; }
# AIDL interface used across that process boundary.
-keep class com.local.phoneagent.IShellService { *; }
-keep class com.local.phoneagent.IShellService$* { *; }
# Shizuku's binder is handed to other apps in a parcel that names this class (see ShellService.sendShizukuBinder).
-keep class moe.shizuku.api.BinderContainer { *; }
# Keep stack traces readable in the run log.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# JSch creates its ciphers, key exchanges and signatures by class name from its config table.
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.**
-dontwarn javax.naming.**
-dontwarn org.ietf.jgss.**
