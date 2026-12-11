# Keep rules for classes created by name at run time whose libraries' own
# rules don't keep enough of them.

# Glance creates each ActionCallback (actionRunCallback) from its class name,
# with its no-argument constructor. Glance's rule keeps only the class: R8 then
# sees it never created and removes the constructor and onAction, and the press
# does nothing.
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback {
    <init>();
}
