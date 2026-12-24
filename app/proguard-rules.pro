# Preserve min2phase solver reflection/lookup integrity
-keep class cs.min2phase.** { *; }

# Keep CameraX and Coroutines metadata
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
