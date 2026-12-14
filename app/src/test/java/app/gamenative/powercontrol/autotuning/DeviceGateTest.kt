package app.gamenative.powercontrol.autotuning

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test for DeviceGate.isDeviceSupported covering device detection logic and normalization.
 * This gate controls runtime defaults for enableAutoTuning, adaptiveFpsCapEnabled,
 * enablePerClusterTuning, enableGamePinning, and enableFanControl in PServerDriver.getDefaultProfile().
 */
class DeviceGateTest {

    private companion object {
        val TESTED = arrayOf("retroid pocket 6")
    }


    @Test
    fun `retroid pocket 6 is supported with exact lowercase match`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid pocket 6"))
    }

    @Test
    fun `retroid pocket 6 is supported with mixed case`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "Retroid Pocket 6"))
    }

    @Test
    fun `retroid pocket 6 is supported with uppercase`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "RETROID POCKET 6"))
    }

    @Test
    fun `retroid pocket 6 is supported with underscores`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid_pocket_6"))
    }

    @Test
    fun `retroid pocket 6 is supported with hyphens`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid-pocket-6"))
    }

    @Test
    fun `retroid pocket 6 is supported with extra whitespace`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid  pocket   6"))
    }

    @Test
    fun `retroid pocket 6 is supported with leading and trailing whitespace`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "  retroid pocket 6  "))
    }

    @Test
    fun `odin3 is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "odin3"))
    }

    @Test
    fun `odin3 is not supported as substring in longer model name`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "AYN Odin3 Pro"))
    }

    @Test
    fun `generic android device is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "Generic Android Device"))
    }

    @Test
    fun `samsung galaxy is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "Samsung Galaxy S23"))
    }

    @Test
    fun `pixel device is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "Pixel 8 Pro"))
    }

    @Test
    fun `empty string is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = ""))
    }

    @Test
    fun `whitespace only is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "   "))
    }

    @Test
    fun `retroid pocket 5 is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid pocket 5"))
    }

    @Test
    fun `odin2 is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "odin2"))
    }

    @Test
    fun `partial match retroid is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid"))
    }

    @Test
    fun `partial match pocket is not supported`() {
        assertFalse(DeviceGate.isDeviceSupported(tested = TESTED, model = "pocket"))
    }

    @Test
    fun `normalization collapses multiple spaces`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid     pocket     6"))
    }

    @Test
    fun `normalization handles mixed delimiters`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "retroid_pocket-6"))
    }

    @Test
    fun `normalization handles complex manufacturer prefix`() {
        assertTrue(DeviceGate.isDeviceSupported(tested = TESTED, model = "Moorechip_Retroid-Pocket_6-Gaming"))
    }
}

class DeviceGateDefaultsTest {
    @Test
    fun `no device gets the tuned defaults until one is tested`() {
        assertFalse(DeviceGate.isDeviceSupported("Retroid Pocket 6"))
        assertFalse(DeviceGate.isDeviceSupported("Retroid Pocket Nova"))
    }
}
