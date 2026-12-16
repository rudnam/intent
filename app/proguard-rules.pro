# kotlinx.serialization keeps what it needs through its own consumer rules.

# Glance makes a widget's tap handlers from their class names, with their no-argument
# constructor. Its own rule keeps the classes but not the constructors, which R8's full
# mode then removes, so a tap on a widget did nothing in release builds.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
