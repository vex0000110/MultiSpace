# R8 hardening & obfuscation rules for MultiSpace
-repackageclasses 'o'
-allowaccessmodification
-overloadaggressively

# Strip debug/verbose/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int d(...);
}

# Keep Android entry points declared in AndroidManifest.xml
-keep public class com.example.multispace.MainActivity
-keep public class com.example.multispace.data.admin.MultiSpaceDeviceAdminReceiver
-keep public class com.example.multispace.data.admin.ProvisioningModeActivity
-keep public class com.example.multispace.data.admin.AdminPolicyComplianceActivity
-keep public class com.example.multispace.data.bridge.BridgeActivity
-keep public class com.example.multispace.data.bridge.ApkInstallResultReceiver
