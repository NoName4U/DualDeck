package com.winlator.core;

import android.content.Context;

import com.winlator.core.envvars.EnvVars;
import com.winlator.xenvironment.ImageFs;

import java.io.File;

public class DXVKHelper {
    public static final String DEFAULT_CONFIG = "version="+DefaultVersion.DXVK+",framerate=0,maxDeviceMemory=0";

    public static KeyValueSet parseConfig(Object config) {
        String data = config != null && !config.toString().isEmpty() ? config.toString() : DEFAULT_CONFIG;
        return new KeyValueSet(data);
    }

    public static void setEnvVars(Context context, KeyValueSet config, EnvVars envVars) {
        ImageFs imageFs = ImageFs.find(context);
        envVars.put("DXVK_STATE_CACHE_PATH", "/data/data/" + app.gamenative.BuildConfig.APPLICATION_ID + "/files/imagefs"+ImageFs.CACHE_PATH);
        envVars.put("DXVK_LOG_LEVEL", "none");

        File rootDir = ImageFs.find(context).getRootDir();
        File dxvkConfigFile = new File(imageFs.config_path+"/dxvk.conf");

        String content = "\"";
        String maxDeviceMemory = config.get("maxDeviceMemory");
        if (!maxDeviceMemory.isEmpty() && !maxDeviceMemory.equals("0")) {
            content += "dxgi.maxDeviceMemory = "+maxDeviceMemory+"\n";
            content += "dxgi.maxSharedMemory = "+maxDeviceMemory+"\n";
        }

        String maxFeatureLevel = config.get("maxFeatureLevel");
        if (!maxFeatureLevel.isEmpty() && !maxFeatureLevel.equals("0")) {
            content += "d3d11.maxFeatureLevel = "+maxFeatureLevel+"\n";
            envVars.put("DXVK_FEATURE_LEVEL", maxFeatureLevel);
        }


        String framerate = config.get("framerate");
        if (!framerate.isEmpty() && !framerate.equals("0")) {
            envVars.put("DXVK_FRAME_RATE", framerate);
        }
        String customDevice = config.get("customDevice");
        if (customDevice.contains(":")) {
            String[] parts = customDevice.split(":");
            content = (((((content + "dxgi.customDeviceId = " + parts[0] + "\n") + "dxgi.customVendorId = " + parts[1] + "\n") + "d3d9.customDeviceId = " + parts[0] + "\n") + "d3d9.customVendorId = " + parts[1] + "\n") + "dxgi.customDeviceDesc = \"" + parts[2] + "\"\n") + "d3d9.customDeviceDesc = \"" + parts[2] + "\"\n";
        }
        if (config.getBoolean("constantBufferRangeCheck")) {
            content = content + "d3d11.constantBufferRangeCheck = \"True\"\n";
        }

        // DX9 games on shared-memory GPUs: drop DXVK's system-memory copy of managed textures once
        // they are uploaded, and compile on fewer threads. Without it Android killed A Hat in Time for low memory.
        if (config.getBoolean("lowMemory")) {
            content += "d3d9.evictManagedOnUnlock = True\n";
            if (config.get("numCompilerThreads").isEmpty() || config.get("numCompilerThreads").equals("0"))
                content += "dxvk.numCompilerThreads = 2\n";
        }

        String numCompilerThreads = config.get("numCompilerThreads");
        if (!numCompilerThreads.isEmpty() && !numCompilerThreads.equals("0")) {
            content += "dxvk.numCompilerThreads = "+numCompilerThreads+"\n";
        }

        String async = config.get("async");
        if (!async.isEmpty() && !async.equals("0"))
            envVars.put("DXVK_ASYNC", "1");

        String asyncCache = config.get("asyncCache");
        if (!asyncCache.isEmpty() && !asyncCache.equals("0"))
            envVars.put("DXVK_GPLASYNCCACHE", "1");
        content = content + '\"';


        envVars.put("DXVK_CONFIG_FILE", configFileForGuest(imageFs, rootDir, content));
        envVars.put("DXVK_CONFIG", content);
    }

    /**
     * DXVK before 2.1 ignores DXVK_CONFIG and reads only DXVK_CONFIG_FILE, opened from inside Wine, where a
     * Linux path does not resolve. Writes the settings (after any existing ~/.config/dxvk.conf, which game
     * fixes write) to C:/dualdeck/dxvk.conf in the prefix and returns that Windows path, so every DXVK
     * version gets them. Falls back to the old path if the file cannot be written.
     */
    private static String configFileForGuest(ImageFs imageFs, File rootDir, String quotedContent) {
        String legacyPath = rootDir + ImageFs.CONFIG_PATH + "/dxvk.conf";
        try {
            StringBuilder text = new StringBuilder();
            File legacy = new File(legacyPath);
            if (legacy.isFile()) {
                String existing = FileUtils.readString(legacy);
                if (existing != null && !existing.isEmpty()) text.append(existing).append(existing.endsWith("\n") ? "" : "\n");
            }
            String generated = quotedContent;
            if (generated.startsWith("\"")) generated = generated.substring(1);
            if (generated.endsWith("\"")) generated = generated.substring(0, generated.length() - 1);
            text.append(generated);
            File dir = new File(imageFs.wineprefix, "drive_c/dualdeck");
            if (!dir.isDirectory() && !dir.mkdirs()) return legacyPath;
            if (!FileUtils.writeString(new File(dir, "dxvk.conf"), text.toString())) return legacyPath;
            return "C:/dualdeck/dxvk.conf";
        } catch (Exception e) {
            return legacyPath;
        }
    }

    public static void setVKD3DEnvVars(Context context, KeyValueSet config, EnvVars envVars) {
        String featureLevel = config.get("vkd3dFeatureLevel", "12_1");
        envVars.put("VKD3D_FEATURE_LEVEL", featureLevel);
    }
}
