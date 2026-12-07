# SPDX-License-Identifier: GPL-3.0-or-later

# JNA calls into its own classes reflectively and maps native structs by
# field layout; both break under R8 renaming/shrinking.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { public *; }
-dontwarn com.sun.jna.**

# The uniffi-generated bindings are addressed by JNA's Native.register() /
# Structure field reflection using their original names.
-keep class uniffi.ishell_core_ffi.** { *; }
-dontwarn uniffi.ishell_core_ffi.**
