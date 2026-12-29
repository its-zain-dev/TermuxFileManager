-keepattributes Signature,InnerClasses,EnclosingMethod

# SSH algorithms are looked up by class name. Optional providers are not installed.
-keep class com.jcraft.jsch.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn com.jcraft.jzlib.**
-dontwarn org.newsclub.net.unix.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.log4j.**
# Pageant is Windows-only. Only password and publickey authentication are enabled.
-dontwarn com.sun.jna.Memory
-dontwarn com.sun.jna.Pointer
-dontwarn com.sun.jna.platform.win32.**
-dontwarn org.ietf.jgss.**
