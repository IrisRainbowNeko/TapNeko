# Shizuku starts the user service in its own process by class name (reflection on its constructor).
-keep class com.local.phoneagent.ShellService { <init>(...); *; }
# AIDL interface used across that process boundary.
-keep class com.local.phoneagent.IShellService { *; }
-keep class com.local.phoneagent.IShellService$* { *; }
# Keep stack traces readable in the run log.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
