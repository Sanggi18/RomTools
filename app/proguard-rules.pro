-repackageclasses ''

-keep class com.dandatools.root.RootMain {
    public static void main(java.lang.String[]);
}

-keepnames class com.github.luben.zstd.**
-keepclassmembers class com.github.luben.zstd.** {
    native <methods>;
    <fields>;
}

-dontwarn org.antlr.stringtemplate.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn com.google.errorprone.annotations.**
