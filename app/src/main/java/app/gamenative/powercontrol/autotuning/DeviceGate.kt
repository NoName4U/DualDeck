package app.gamenative.powercontrol.autotuning

import android.os.Build

/**
 * Devices whose power control settings were measured and tuned by hand. The list decides the
 * defaults a fresh profile starts with, never whether a feature is available: availability comes
 * from the driver and from the nodes it can reach.
 */
object DeviceGate {
    const val MODEL_ODIN_3 = "odin3"

    /**
     * No device is on the list yet: GameNative's hand-tuned defaults were for its phones and handhelds,
     * not DualDeck's. Add the Retroid Pocket Duo and AYN Thor here (lowercase model names, as
     * [normalizedModel] gives them) once power control has been tested on them.
     */
    private val testedModels = emptyArray<String>()

    fun isDeviceSupported(model: String = Build.MODEL ?: ""): Boolean = isDeviceSupported(model, testedModels)

    internal fun isDeviceSupported(model: String, tested: Array<String>): Boolean {
        val normalized = normalize(model)
        return normalized.isNotEmpty() && tested.any { normalized.contains(it) }
    }

    fun normalizedModel(model: String = Build.MODEL ?: ""): String {
        return normalize(model)
    }

    private fun normalize(value: String): String {
        return value.lowercase()
            .replace('_', ' ')
            .replace('-', ' ')
            .replace("\\s+".toRegex(), " ")
            .trim()
    }
}
