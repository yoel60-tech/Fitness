# Credential Manager finds its Play Services provider by reflection.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# Readable crash reports in the Play Console (the mapping file travels in the bundle).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
