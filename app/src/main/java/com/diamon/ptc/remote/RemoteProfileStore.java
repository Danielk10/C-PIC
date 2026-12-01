package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Persistencia local de perfiles de host. */
public final class RemoteProfileStore {
    private static final String TAG = "RemoteProfileStore";
    private static final String PREFS = "cpic_remote_agents";
    private static final String KEY_PROFILES = "profiles";
    private static final String KEY_ACTIVE = "active_profile";

    private final SharedPreferences preferences;

    public RemoteProfileStore(Context context) {
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<RemoteProfile> list() {
        List<RemoteProfile> profiles = new ArrayList<>();
        String raw = preferences.getString(KEY_PROFILES, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object != null) {
                    profiles.add(RemoteProfile.fromJson(object));
                }
            }
        } catch (JSONException error) {
            Log.e(TAG, "Perfiles corruptos, se descartan", error);
        }
        return profiles;
    }

    public RemoteProfile find(String id) {
        if (id == null) {
            return null;
        }
        for (RemoteProfile profile : list()) {
            if (id.equals(profile.id)) {
                return profile;
            }
        }
        return null;
    }

    public RemoteProfile getActive() {
        String id = preferences.getString(KEY_ACTIVE, null);
        RemoteProfile profile = find(id);
        if (profile != null) {
            return profile;
        }
        List<RemoteProfile> all = list();
        return all.isEmpty() ? null : all.get(0);
    }

    public String getActiveId() {
        return preferences.getString(KEY_ACTIVE, null);
    }

    public void setActive(String id) {
        preferences.edit().putString(KEY_ACTIVE, id).apply();
    }

    public void save(RemoteProfile profile) {
        List<RemoteProfile> profiles = list();
        boolean replaced = false;
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id.equals(profile.id)) {
                profiles.set(i, profile);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            profiles.add(profile);
        }
        persist(profiles);
        setActive(profile.id);
    }

    public void delete(String id) {
        List<RemoteProfile> profiles = list();
        for (int i = profiles.size() - 1; i >= 0; i--) {
            if (profiles.get(i).id.equals(id)) {
                profiles.remove(i);
            }
        }
        persist(profiles);
        if (id != null && id.equals(getActiveId())) {
            preferences.edit().remove(KEY_ACTIVE).apply();
        }
    }

    private void persist(List<RemoteProfile> profiles) {
        JSONArray array = new JSONArray();
        for (RemoteProfile profile : profiles) {
            try {
                array.put(profile.toJson());
            } catch (JSONException error) {
                Log.e(TAG, "No se pudo serializar el perfil " + profile.id, error);
            }
        }
        preferences.edit().putString(KEY_PROFILES, array.toString()).apply();
    }
}
