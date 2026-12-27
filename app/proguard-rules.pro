# SMB2 library uses reflective service wiring and logging facade at runtime.
-keep class com.hierynomus.** { *; }
-dontwarn com.hierynomus.**
-keep class net.engio.mbassy.** { *; }
-dontwarn net.engio.mbassy.**
-dontwarn org.slf4j.**

# Minimal BouncyCastle stub read by smbj NTLMv2.
-keep class org.bouncycastle.util.Arrays { *; }
-dontwarn org.bouncycastle.**

-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
