# Keep the SSH provider metadata used through Java security/provider discovery.
-keep class org.apache.sshd.** { *; }
-dontwarn org.apache.sshd.**

# SSHD uses the optional SLF4J 1.x runtime binder when one is present.
# Android runs without that optional implementation.
-dontwarn org.slf4j.impl.StaticLoggerBinder

# Remove verbose Android logging calls from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
-keep class libXray.** { *; }
-keep class go.** { *; }
