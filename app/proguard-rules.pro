# Rules for the optimized build (R8), as in the NewPipe app.

## NewPipeExtractor: the date patterns ("3 days ago") are loaded by name.
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
## The protobuf messages (requests to YouTube) use reflection on fields.
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

## Rhino: YouTube's JavaScript (signatures and the "n" parameter) runs in here.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**

## jsoup and findbugs: optional classes not present on Android.
-dontwarn org.jspecify.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.re2j.**
