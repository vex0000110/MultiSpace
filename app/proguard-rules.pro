# Components named in the manifest are kept by the rules AGP generates. These cover the rest.

# The bridge contract is used across the profile boundary by name.
-keepnames class com.vex.multispace.bridge.BridgeContract { *; }
-keepnames class com.vex.multispace.bridge.BridgeContract$Command { *; }
-keepnames class com.vex.multispace.admin.MultiSpaceAdminReceiver
-keepnames class com.vex.multispace.bridge.BridgeActivity

# Device policy exceptions are caught by type, so their names must survive.
-keep class android.os.UserManager$UserOperationException { *; }

# Readable stack traces in the field.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
