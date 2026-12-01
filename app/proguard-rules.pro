# NewPipeExtractor uses reflection and service discovery
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**

# Protobuf lite generated messages
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn com.google.protobuf.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
