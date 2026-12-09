package com.vex.multispace.domain

import com.vex.multispace.domain.model.ProvisioningText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The adb command and the QR payload are strings Android parses exactly, so they are pinned here. */
class ProvisioningTextTest {
  private val pkg = "com.vex.multispace"
  private val admin = "com.vex.multispace/com.vex.multispace.admin.MultiSpaceAdminReceiver"

  @Test
  fun `adb command uses the short class form`() {
    assertEquals(
      "adb shell dpm set-device-owner com.vex.multispace/.admin.MultiSpaceAdminReceiver",
      ProvisioningText.adbDeviceOwnerCommand(pkg, admin),
    )
  }

  @Test
  fun `adb command also accepts the short form as input`() {
    assertEquals(
      "adb shell dpm set-device-owner com.vex.multispace/.admin.MultiSpaceAdminReceiver",
      ProvisioningText.adbDeviceOwnerCommand(pkg, ".admin.MultiSpaceAdminReceiver"),
    )
    assertEquals(
      "adb shell dpm set-device-owner com.vex.multispace/.admin.MultiSpaceAdminReceiver",
      ProvisioningText.adbDeviceOwnerCommand(pkg, "com.vex.multispace.admin.MultiSpaceAdminReceiver"),
    )
  }

  @Test
  fun `full component always comes out in the package slash class form`() {
    assertEquals(admin, ProvisioningText.fullComponent(pkg, admin))
    assertEquals(admin, ProvisioningText.fullComponent(pkg, ".admin.MultiSpaceAdminReceiver"))
    assertEquals(
      admin,
      ProvisioningText.fullComponent(pkg, "com.vex.multispace.admin.MultiSpaceAdminReceiver"),
    )
  }

  @Test
  fun `qr payload carries the documented keys in a fixed order`() {
    val json =
      ProvisioningText.deviceOwnerQrJson(
        adminComponent = admin,
        apkUrl = "https://example.com/multispace.apk",
        checksum = "AbC-_123",
      )
    assertEquals(
      "{\"android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME\":" +
        "\"com.vex.multispace/com.vex.multispace.admin.MultiSpaceAdminReceiver\"," +
        "\"android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION\":" +
        "\"https://example.com/multispace.apk\"," +
        "\"android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM\":\"AbC-_123\"," +
        "\"android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED\":true}",
      json,
    )
  }

  @Test
  fun `qr payload escapes a url that contains quotes`() {
    val json =
      ProvisioningText.deviceOwnerQrJson(
        adminComponent = admin,
        apkUrl = "https://example.com/a\"b.apk",
        checksum = "x",
      )
    assertTrue(json.contains("a\\\"b.apk"))
  }

  @Test
  fun `only public https links are accepted`() {
    assertTrue(ProvisioningText.isUsableApkUrl("https://example.com/app.apk"))
    assertFalse(ProvisioningText.isUsableApkUrl("http://example.com/app.apk"))
    assertFalse(ProvisioningText.isUsableApkUrl("https://"))
    assertFalse(ProvisioningText.isUsableApkUrl("ftp://example.com/app.apk"))
    assertFalse(ProvisioningText.isUsableApkUrl(""))
    assertFalse(ProvisioningText.isUsableApkUrl("https://example.com/my app.apk"))
  }
}
