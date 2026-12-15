package com.winlator.box86_64.rc;

import android.content.Context;

import com.winlator.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.TreeMap;

public class RCManager {
    private LinkedList<RCFile> rcfiles;
    private final Context context;
    private int maxRCFileId;
    private boolean rcfilesLoaded = false;

    public RCManager(Context context) {
        this.context = context;
    }

    public static File getRCFilesDir(Context context) {
        File rcfilesDir = new File(context.getFilesDir(), "rcfiles");
        if (!rcfilesDir.isDirectory()) rcfilesDir.mkdir();
        return rcfilesDir;
    }

    public List<RCFile> getRCFiles() {
        if (!rcfilesLoaded) loadRCFiles();
        return rcfiles;
    }

    private void copyAssetRCFilesIfNeeded() {
        File rcfilesDir = RCManager.getRCFilesDir(context);
        if (FileUtils.isEmpty(rcfilesDir))
            FileUtils.copy(context, "box86_64/rcfiles", rcfilesDir);
    }

    public void loadRCFiles() {
        File rcfilesDir = RCManager.getRCFilesDir(context);
        copyAssetRCFilesIfNeeded();

        LinkedList<RCFile> rcfiles = new LinkedList<>();
        File[] files = rcfilesDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getPath().endsWith(".rcp")) {
                    try {
                        RCFile rcfile = loadRCFile(context, file);
                        maxRCFileId = Math.max(maxRCFileId, rcfile.id);
                        rcfiles.add(rcfile);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        }

        Collections.sort(rcfiles);
        this.rcfiles = rcfiles;
        rcfilesLoaded = true;
    }

    public static RCFile loadRCFile(Context context, File file) {
        if (file.exists() && file.isFile()) return loadRCFile(context, FileUtils.readString(file));
        return null;
    }

    public static RCFile loadRCFile(Context context, String json) {
        try {
            return loadRCFile(context, new JSONObject(json));
        } catch (JSONException e) {
            return null;
        }
    }

    public static RCFile loadRCFile(Context context, JSONObject obj) {
        try {
            JSONObject rcfileJSONObject = obj;
            int rcfileId = rcfileJSONObject.getInt("id");
            String rcfileName = rcfileJSONObject.getString("name");
            LinkedList<RCGroup> groups = new LinkedList<>();
            JSONArray groupsJSONArray = rcfileJSONObject.getJSONArray("groups");

            for (int i = 0; i < groupsJSONArray.length(); i++) {
                JSONObject groupJSONObject = groupsJSONArray.getJSONObject(i);
                String groupName = groupJSONObject.getString("name");
                String groupDesc = groupJSONObject.getString("desc");
                boolean groupEnabled = groupJSONObject.getBoolean("enabled");
                LinkedList<RCItem> items = new LinkedList<>();
                JSONArray itemsJSONArray = groupJSONObject.getJSONArray("items");

                for (int j = 0; j < itemsJSONArray.length(); j++) {
                    JSONObject itemJSONObject = itemsJSONArray.getJSONObject(j);
                    String processName = itemJSONObject.getString("processName");
                    String itemDesc = itemJSONObject.getString("desc");
                    TreeMap<String, String> map = new TreeMap<>();

                    JSONObject varsJSONObject = itemJSONObject.getJSONObject("vars");
                    Iterator<String> keys = varsJSONObject.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        String value = varsJSONObject.getString(key);
                        map.put(key, value);
                    }

                    RCItem item = new RCItem(processName, itemDesc, map);
                    items.add(item);
                }
                RCGroup group = new RCGroup(groupName, groupDesc, groupEnabled, items);
                groups.add(group);
            }

            RCFile rcfile = new RCFile(context, rcfileId);
            rcfile.setName(rcfileName);
            for (RCGroup group : groups)
                rcfile.getGroups().add(group);

            return rcfile;
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return null;
    }

    public RCFile getRcfile(int id) {
        for (RCFile rcfile : getRCFiles()) if (rcfile.id == id) return rcfile;
        return null;
    }
}
