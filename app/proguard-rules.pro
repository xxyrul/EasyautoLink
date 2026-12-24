# EasyautoLink R8 / ProGuard rules
# Keep source filenames and line numbers so diagnostic logs remain readable.
-keepattributes SourceFile,LineNumberTable

# Required for Shizuku Binder IPC (server loads moe.shizuku.api.BinderContainer by exact class name).
-keep class moe.shizuku.api.BinderContainer { *; }
