package ca.pkay.rcloneexplorer.Database.json;

import static ca.pkay.rcloneexplorer.util.ActivityHelper.DARK;
import static ca.pkay.rcloneexplorer.util.ActivityHelper.FOLLOW_SYSTEM;
import static ca.pkay.rcloneexplorer.util.ActivityHelper.LIGHT;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import ca.pkay.rcloneexplorer.DualPane.DualPaneStateStore;
import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.RemoteConfig.SmbConfigUtils;

public class SharedPreferencesBackup {

    public static String export(Context context) throws JSONException {

        //General Settings
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        boolean showThumbnails = sharedPreferences.getBoolean(context.getString(R.string.pref_key_show_thumbnails), false);
        boolean isWifiOnly = sharedPreferences.getBoolean(context.getString(R.string.pref_key_wifi_only_transfers), false);
        boolean allowWhileIdle = sharedPreferences.getBoolean(context.getString(R.string.shared_preferences_allow_sync_trigger_while_idle), false);
        boolean useProxy = sharedPreferences.getBoolean(context.getString(R.string.pref_key_use_proxy), false);
        String proxyProtocol = sharedPreferences.getString(context.getString(R.string.pref_key_proxy_protocol), "http");
        String proxyHost = sharedPreferences.getString(context.getString(R.string.pref_key_proxy_host), "localhost");
        int proxyPort = sharedPreferences.getInt(context.getString(R.string.pref_key_proxy_port), 8080);
        String proxyUser = sharedPreferences.getString(context.getString(R.string.pref_key_proxy_username), "");

        // File Access
        boolean safEnabled = sharedPreferences.getBoolean(context.getString(R.string.pref_key_enable_saf), false);
        boolean refreshLaEnabled = sharedPreferences.getBoolean(context.getString(R.string.pref_key_refresh_local_aliases), true);
        boolean vcpEnabled = sharedPreferences.getBoolean(context.getString(R.string.pref_key_enable_vcp), false);
        boolean vcpDeclareLocal = sharedPreferences.getBoolean(context.getString(R.string.pref_key_vcp_declare_local), true);
        boolean vcpGrantAll = sharedPreferences.getBoolean(context.getString(R.string.pref_key_vcp_grant_all), false);

        // Look and Feel
        int oldTheme = sharedPreferences.getInt(context.getString(R.string.pref_key_theme_old), FOLLOW_SYSTEM);
        String newTheme = sharedPreferences.getString(context.getString(R.string.pref_key_theme), String.valueOf(oldTheme));
        boolean isWrapFilenames = sharedPreferences.getBoolean(context.getString(R.string.pref_key_wrap_filenames), true);

        // Notifications
        boolean appUpdates = sharedPreferences.getBoolean(context.getString(R.string.pref_key_app_updates), false);

        // Logging
        boolean useLogs = sharedPreferences.getBoolean(context.getString(R.string.pref_key_logs), false);


        // Remote preferences, Dual-Pane state, and SMB share overrides
        Set<String> pinnedRemotes = sharedPreferences.getStringSet(
                context.getString(R.string.shared_preferences_pinned_remotes), Collections.emptySet());
        Set<String> drawerPinnedRemotes = sharedPreferences.getStringSet(
                context.getString(R.string.shared_preferences_drawer_pinned_remotes), Collections.emptySet());
        Set<String> hiddenRemotes = sharedPreferences.getStringSet(
                context.getString(R.string.shared_preferences_hidden_remotes), Collections.emptySet());
        Set<String> renamedRemotes = sharedPreferences.getStringSet(
                context.getString(R.string.pref_key_renamed_remotes), Collections.emptySet());

        JSONObject renamedRemoteMap = new JSONObject();
        if (renamedRemotes != null) {
            for (String remoteName : renamedRemotes) {
                String displayName = sharedPreferences.getString(
                        context.getString(R.string.pref_key_renamed_remote_prefix, remoteName), remoteName);
                renamedRemoteMap.put(remoteName, displayName);
            }
        }

        JSONObject smbDefaultShares = new JSONObject();
        for (Map.Entry<String, ?> entry : sharedPreferences.getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(SmbConfigUtils.PREF_SMB_DEFAULT_SHARE_PREFIX)
                    && entry.getValue() instanceof String) {
                smbDefaultShares.put(key, entry.getValue());
            }
        }

        JSONObject main = new JSONObject();

        main.put("showThumbnails", showThumbnails);
        main.put("isWifiOnly", isWifiOnly);
        main.put("allowWhileIdle", allowWhileIdle);
        main.put("useProxy", useProxy);
        main.put("proxyProtocol", proxyProtocol);
        main.put("proxyHost", proxyHost);
        main.put("proxyPort", proxyPort);
        main.put("proxyUser", proxyUser);
        main.put("safEnabled", safEnabled);
        main.put("refreshLaEnabled", refreshLaEnabled);
        main.put("vcpEnabled", vcpEnabled);
        main.put("vcpDeclareLocal", vcpDeclareLocal);
        main.put("vcpGrantAll", vcpGrantAll);
        main.put("isDarkTheme", newTheme);
        main.put("isWrapFilenames", isWrapFilenames);
        main.put("appUpdates", appUpdates);
        main.put("useLogs", useLogs);
        main.put("pinnedRemotes", stringSetToJsonArray(pinnedRemotes));
        main.put("drawerPinnedRemotes", stringSetToJsonArray(drawerPinnedRemotes));
        main.put("hiddenRemotes", stringSetToJsonArray(hiddenRemotes));
        main.put("renamedRemotes", stringSetToJsonArray(renamedRemotes));
        main.put("renamedRemoteMap", renamedRemoteMap);
        main.put("smbDefaultShares", smbDefaultShares);

        if (sharedPreferences.contains(DualPaneStateStore.KEY_BOOKMARKS)) {
            main.put("dualPaneBookmarks", sharedPreferences.getString(DualPaneStateStore.KEY_BOOKMARKS, ""));
        }
        if (sharedPreferences.contains(DualPaneStateStore.KEY_SORT_MODE)) {
            main.put("dualPaneSortMode", sharedPreferences.getInt(DualPaneStateStore.KEY_SORT_MODE, 0));
        }
        if (sharedPreferences.contains(DualPaneStateStore.KEY_SHOW_HIDDEN)) {
            main.put("dualPaneShowHidden", sharedPreferences.getBoolean(DualPaneStateStore.KEY_SHOW_HIDDEN, false));
        }
        if (sharedPreferences.contains(DualPaneStateStore.KEY_SPLIT_RATIO)) {
            main.put("dualPaneSplitRatio", (double) sharedPreferences.getFloat(DualPaneStateStore.KEY_SPLIT_RATIO, 0.5f));
        }

        return main.toString();
    }

    public static void importJson(String json, Context context) throws JSONException {
        JSONObject jsonObject = new JSONObject(json);

        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = sharedPreferences.edit();

        //General Settings
        editor.putBoolean(context.getString(R.string.pref_key_show_thumbnails), jsonObject.optBoolean("showThumbnails", false));
        editor.putBoolean(context.getString(R.string.pref_key_wifi_only_transfers), jsonObject.optBoolean("isWifiOnly", false));
        editor.putBoolean(context.getString(R.string.pref_key_use_proxy), jsonObject.optBoolean("useProxy", false));
        editor.putBoolean(context.getString(R.string.shared_preferences_allow_sync_trigger_while_idle), jsonObject.optBoolean("allowWhileIdle", false));
        editor.putString(context.getString(R.string.pref_key_proxy_protocol), jsonObject.optString("proxyProtocol", "http"));
        editor.putString(context.getString(R.string.pref_key_proxy_host), jsonObject.optString("proxyHost", "localhost"));
        editor.putInt(context.getString(R.string.pref_key_proxy_port), jsonObject.optInt("proxyPort", 8080));
        editor.putString(context.getString(R.string.pref_key_proxy_username), jsonObject.optString("proxyUser", ""));

        // File Access
        editor.putBoolean(context.getString(R.string.pref_key_enable_saf), jsonObject.optBoolean("safEnabled", false));
        editor.putBoolean(context.getString(R.string.pref_key_refresh_local_aliases), jsonObject.optBoolean("refreshLaEnabled", true));
        editor.putBoolean(context.getString(R.string.pref_key_enable_vcp), jsonObject.optBoolean("vcpEnabled", false));
        editor.putBoolean(context.getString(R.string.pref_key_vcp_declare_local), jsonObject.optBoolean("vcpDeclareLocal", true));
        editor.putBoolean(context.getString(R.string.pref_key_vcp_grant_all), jsonObject.optBoolean("vcpGrantAll", false));

        // Look and Feel
        // The type changed. So we try to use boolean first, and if it fails we use the proper int
        Object darkTheme = jsonObject.opt("isDarkTheme");
        int valueForTheme = FOLLOW_SYSTEM;
        if (darkTheme instanceof String) {
            try {
                valueForTheme = Integer.parseInt((String) darkTheme);
            } catch (NumberFormatException ignored) {
                valueForTheme = FOLLOW_SYSTEM;
            }
        } else if (darkTheme instanceof Boolean) {
            valueForTheme = ((Boolean) darkTheme) ? DARK : LIGHT;
        }
        editor.putString(context.getString(R.string.pref_key_theme), String.valueOf(valueForTheme));

        editor.putBoolean(context.getString(R.string.pref_key_wrap_filenames), jsonObject.optBoolean("isWrapFilenames", true));

        // Notifications
        editor.putBoolean(context.getString(R.string.pref_key_app_updates), jsonObject.optBoolean("appUpdates", false));

        // Logging
        editor.putBoolean(context.getString(R.string.pref_key_logs), jsonObject.optBoolean("useLogs", false));

        // Extended preferences (only overwrite if present in archive so older backups stay safe)
        if (jsonObject.has("pinnedRemotes")) {
            editor.putStringSet(context.getString(R.string.shared_preferences_pinned_remotes),
                    jsonArrayToStringSet(jsonObject.optJSONArray("pinnedRemotes")));
        }
        if (jsonObject.has("drawerPinnedRemotes")) {
            editor.putStringSet(context.getString(R.string.shared_preferences_drawer_pinned_remotes),
                    jsonArrayToStringSet(jsonObject.optJSONArray("drawerPinnedRemotes")));
        }
        if (jsonObject.has("hiddenRemotes")) {
            editor.putStringSet(context.getString(R.string.shared_preferences_hidden_remotes),
                    jsonArrayToStringSet(jsonObject.optJSONArray("hiddenRemotes")));
        }
        if (jsonObject.has("renamedRemotes")) {
            editor.putStringSet(context.getString(R.string.pref_key_renamed_remotes),
                    jsonArrayToStringSet(jsonObject.optJSONArray("renamedRemotes")));
        }
        JSONObject renamedMap = jsonObject.optJSONObject("renamedRemoteMap");
        if (renamedMap != null) {
            Iterator<String> keys = renamedMap.keys();
            while (keys.hasNext()) {
                String remoteName = keys.next();
                String displayName = renamedMap.optString(remoteName, remoteName);
                editor.putString(context.getString(R.string.pref_key_renamed_remote_prefix, remoteName), displayName);
            }
        }

        JSONObject smbShares = jsonObject.optJSONObject("smbDefaultShares");
        if (smbShares != null) {
            Iterator<String> keys = smbShares.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key.startsWith(SmbConfigUtils.PREF_SMB_DEFAULT_SHARE_PREFIX)) {
                    editor.putString(key, smbShares.optString(key, ""));
                }
            }
        }

        if (jsonObject.has("dualPaneBookmarks")) {
            editor.putString(DualPaneStateStore.KEY_BOOKMARKS, jsonObject.optString("dualPaneBookmarks", ""));
        }
        if (jsonObject.has("dualPaneSortMode")) {
            editor.putInt(DualPaneStateStore.KEY_SORT_MODE, jsonObject.optInt("dualPaneSortMode", 0));
        }
        if (jsonObject.has("dualPaneShowHidden")) {
            editor.putBoolean(DualPaneStateStore.KEY_SHOW_HIDDEN, jsonObject.optBoolean("dualPaneShowHidden", false));
        }
        if (jsonObject.has("dualPaneSplitRatio")) {
            float ratio = (float) jsonObject.optDouble("dualPaneSplitRatio", 0.5);
            editor.putFloat(DualPaneStateStore.KEY_SPLIT_RATIO, DualPaneStateStore.clampSplitRatio(ratio));
        }

        editor.apply();
    }

    private static JSONArray stringSetToJsonArray(Set<String> set) {
        JSONArray array = new JSONArray();
        if (set != null) {
            for (String item : set) {
                array.put(item);
            }
        }
        return array;
    }

    private static Set<String> jsonArrayToStringSet(JSONArray array) {
        Set<String> result = new HashSet<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                String item = array.optString(i, null);
                if (item != null && !item.isEmpty()) {
                    result.add(item);
                }
            }
        }
        return result;
    }

}
