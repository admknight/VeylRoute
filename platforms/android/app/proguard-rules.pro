# Preserve application and native engine entry points, names and callbacks. Shrink unused
# dependency code/resources; do not rename JNI symbols or remove classes called by native code.
-dontobfuscate
-keep class com.admknight.veylroute.** { *; }
-keep class org.torproject.** { *; }
-keep class hev.** { *; }
-keep class IPtProxy.** { *; }
-keep class go.** { *; }
-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.google.zxing.** { *; }
