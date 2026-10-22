package com.interbus.ondaplayer;

import android.app.Activity;
import org.json.JSONObject;

/** Offline build: no Firebase classes, permissions, credentials or network. */
final class OndaAccount implements AutoCloseable {
  interface Listener { void update(JSONObject state); }
  private final Listener listener;
  OndaAccount(Activity activity, Listener listener) { this.listener = listener; }
  void command(String action) {
    try {
      JSONObject state = new JSONObject().put("configured", false).put("development", BuildConfig.DEBUG)
          .put("busy", false).put("campaign", "unavailable").put("entitlements", new org.json.JSONArray());
      listener.update(state);
    } catch (org.json.JSONException ignored) { }
  }
  @Override public void close() { }
}
