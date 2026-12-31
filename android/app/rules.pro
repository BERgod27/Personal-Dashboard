# What R8 can't see being used.

# Google's engine for the language model is called from its C++ part, by name.
-keep class com.google.ai.edge.litertlm.** { *; }

# Rhino runs the website's checks for the tutor, and finds its own parts by name. Some are for a Java that Android isn't.
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
