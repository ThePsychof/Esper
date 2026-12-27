-dontobfuscate
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Native and reflection-based libraries
-keep class io.github.anilbeesetti.nextlib.** { *; }
-keep class com.jcraft.jsch.** { *; }
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class com.emc.ecs.nfsclient.** { *; }
-keep class org.jboss.netty.** { *; }

# Optional desktop classes these libraries mention
-dontwarn javax.el.**
-dontwarn javax.naming.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.**
-dontwarn java.lang.management.**

# Optional Netty 3 integrations that don't exist on Android
-dontwarn com.google.protobuf.**
-dontwarn javax.servlet.**
-dontwarn org.apache.tomcat.jni.**
-dontwarn org.eclipse.jetty.npn.**
-dontwarn org.jboss.logging.**
-dontwarn org.jboss.marshalling.**
-dontwarn org.osgi.**
-dontwarn sun.security.**