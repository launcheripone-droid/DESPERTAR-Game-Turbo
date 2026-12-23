# Keep all DESPERTAR classes, services, activities, views, and ViewBinding
-keep class com.despertar.gameturbo.** { *; }
-keepclassmembers class com.despertar.gameturbo.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Suppress harmless warnings for optional Android reflection / coroutines
-dontwarn android.app.ActivityOptions
-dontwarn kotlin.**
-dontwarn kotlinx.coroutines.**
