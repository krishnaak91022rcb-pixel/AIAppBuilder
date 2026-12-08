# Project-specific ProGuard/R8 rules.
# Part 2 (ZIP import) needs no extra rules: project metadata is written/read with org.json (part of Android)
# and no reflection or serialization library is used.

# Part 4: libraries that use reflection / optional classes
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.naming.**
