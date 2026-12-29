# 入口由 LSPosed 通过 META-INF/xposed/java_init.list 载入。保留模块类和框架回调。
-keep class com.colorkit.module.** { *; }
-keep class dev.local.folderpaging.** { *; }
-keep class dev.local.savenamecompat.** { *; }
-keep class local.kwikpaste.sogou.** { *; }
-keep class io.github.libxposed.service.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keepattributes InnerClasses,EnclosingMethod,Signature,*Annotation*,LineNumberTable,SourceFile
