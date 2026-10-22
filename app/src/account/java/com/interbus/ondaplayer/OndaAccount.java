package com.interbus.ondaplayer;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.CancellationSignal;
import androidx.credentials.*;
import androidx.credentials.exceptions.*;
import com.google.android.libraries.identity.googleid.*;
import com.google.firebase.*;
import com.google.firebase.auth.*;
import com.google.firebase.functions.*;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory;
import java.util.*;
import org.json.*;

/** Optional native boundary. Firebase/Google tokens never enter the WebView. */
final class OndaAccount implements AutoCloseable {
  interface Listener { void update(JSONObject state); }
  private final Activity activity;
  private final Listener listener;
  private final SharedPreferences cache;
  private final FirebaseAuth auth;
  private final FirebaseFunctions functions;
  private final CredentialManager credentials;
  private CancellationSignal cancellation;
  private boolean busy, closed;
  private int generation;
  private String campaign = "unavailable", error = "";
  private JSONArray entitlements = new JSONArray();
  private final FirebaseAuth.AuthStateListener authListener;

  OndaAccount(Activity activity, Listener listener) {
    this.activity = activity; this.listener = listener;
    cache = activity.getSharedPreferences("onda-account", Activity.MODE_PRIVATE);
    FirebaseApp app;
    try {
      try { app = FirebaseApp.getInstance("onda-account"); }
      catch (IllegalStateException missing) {
        app = FirebaseApp.initializeApp(activity, new FirebaseOptions.Builder()
          .setApplicationId(resource("onda_firebase_app_id")).setApiKey(resource("onda_firebase_api_key"))
          .setProjectId(resource("onda_firebase_project_id")).build(), "onda-account");
      }
      resource("onda_google_web_client_id");
    } catch (RuntimeException unconfigured) {
      // SDK compilation is possible without inventing configuration. An APK
      // without the owner's real public identifiers remains local-only.
      auth = null; functions = null; credentials = null; authListener = null;
      return;
    }
    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance());
    auth = FirebaseAuth.getInstance(app);
    functions = FirebaseFunctions.getInstance(app, "southamerica-east1");
    credentials = CredentialManager.create(activity);
    authListener = source -> {
      if (closed) return;
      generation++; busy = false; campaign = "unavailable";
      entitlements = new JSONArray();
      FirebaseUser user = source.getCurrentUser();
      if (user != null) {
        try { entitlements = new JSONArray(cache.getString("rights:" + user.getUid(), "[]")); }
        catch (JSONException ignored) { }
      }
      publish();
      if (!busy) call("ondaCollection");
    };
    auth.addAuthStateListener(authListener);
  }
  // Four owner-provided resources are intentionally absent in unconfigured APKs.
  @android.annotation.SuppressLint("DiscouragedApi")
  private String resource(String name) {
    int id = activity.getResources().getIdentifier(name, "string", activity.getPackageName());
    if (id == 0) throw new IllegalStateException("Conta Onda sem configuração: " + name);
    return activity.getString(id);
  }
  private String uid() { return auth == null || auth.getCurrentUser() == null ? "" : auth.getCurrentUser().getUid(); }
  private boolean current(int serial, String uid) { return !closed && serial == generation && uid.equals(uid()); }
  private void publish() {
    if (closed) return;
    try {
      JSONObject state = new JSONObject().put("configured", auth != null).put("development", BuildConfig.DEBUG)
        .put("busy", busy).put("campaign", campaign).put("error", error).put("entitlements", entitlements);
      FirebaseUser user = auth == null ? null : auth.getCurrentUser();
      if (user != null) state.put("user", new JSONObject().put("uid", user.getUid())
        .put("name", user.getDisplayName() == null ? "Conta Onda" : user.getDisplayName()));
      listener.update(state);
    } catch (JSONException ignored) { }
  }
  void command(String action) {
    if (closed) return;
    if (auth == null) { publish(); return; }
    if (busy) { publish(); return; }
    error = "";
    if ("logout".equals(action)) { logout(); return; }
    if ("login".equals(action)) { login(); return; }
    if ("snapshot".equals(action) || "refresh".equals(action)) { call("ondaCollection"); return; }
    if ("redeem".equals(action) && !uid().isEmpty()) call("ondaRedeem");
    if ("delete".equals(action) && !uid().isEmpty()) call("ondaDeleteAccount");
  }
  private void call(String name) {
    final String owner = uid(); final int serial = ++generation;
    busy = true; publish();
    HttpsCallableReference callable = functions.getHttpsCallable(name);
    callable.setTimeout(20, java.util.concurrent.TimeUnit.SECONDS);
    callable.call(Collections.emptyMap()).addOnCompleteListener(activity, task -> {
      if (!current(serial, owner)) return;
      busy = false;
      if (!task.isSuccessful()) {
        Exception exception = task.getException();
        String code = exception instanceof FirebaseFunctionsException ? ((FirebaseFunctionsException) exception).getCode().name() : "UNAVAILABLE";
        error = "ondaDeleteAccount".equals(name) && "FAILED_PRECONDITION".equals(code) ? "REAUTH_REQUIRED" : code;
        campaign = "unavailable"; publish(); return;
      }
      try {
        Object data = task.getResult().getData();
        if (!(data instanceof Map)) throw new JSONException("response");
        JSONObject result = new JSONObject((Map<?, ?>) data);
        if ("ondaDeleteAccount".equals(name)) {
          if (!result.optBoolean("deleted")) throw new JSONException("deletion");
          logout(); return;
        }
        if ("ondaRedeem".equals(name)) {
          JSONObject right = result.getJSONObject("entitlement");
          if (!validRight(right)) throw new JSONException("entitlement");
          // One known campaign today. Preserve future server-confirmed entries.
          JSONArray updated = new JSONArray();
          for (int i = 0; i < entitlements.length(); i++) {
            JSONObject old = entitlements.optJSONObject(i);
            if (old != null && !right.getString("themeId").equals(old.optString("themeId"))) updated.put(old);
          }
          entitlements = updated.put(right);
        } else {
          JSONArray rights = result.getJSONArray("entitlements"), valid = new JSONArray();
          for (int i = 0; i < rights.length(); i++) if (validRight(rights.optJSONObject(i))) valid.put(rights.getJSONObject(i));
          entitlements = valid; campaign = result.optString("campaign", "unavailable");
        }
        if (!owner.isEmpty()) cache.edit().putString("rights:" + owner, entitlements.toString()).apply();
      } catch (JSONException exception) { error = "INVALID_RESPONSE"; }
      publish();
    });
  }
  private boolean validRight(JSONObject right) {
    return right != null && "interbus_onda_limited_2026".equals(right.optString("themeId"))
      && right.optString("themeId").equals(right.optString("campaignId"))
      && right.optBoolean("permanent") && right.optLong("redeemedAt") > 0;
  }
  private void login() {
    busy = true; final int serial = ++generation; final String owner = uid(); publish();
    cancellation = new CancellationSignal();
    GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(resource("onda_google_web_client_id")).build();
    credentials.getCredentialAsync(activity, new GetCredentialRequest.Builder().addCredentialOption(option).build(),
      cancellation, activity::runOnUiThread, new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
        @Override public void onResult(GetCredentialResponse response) {
          if (!current(serial, owner)) return;
          try {
            Credential credential = response.getCredential();
            if (!(credential instanceof CustomCredential) || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) throw new IllegalArgumentException();
            String token = GoogleIdTokenCredential.createFrom(((CustomCredential) credential).getData()).getIdToken();
            AuthCredential google = GoogleAuthProvider.getCredential(token, null);
            com.google.android.gms.tasks.Task<?> task = auth.getCurrentUser() == null
              ? auth.signInWithCredential(google) : auth.getCurrentUser().reauthenticate(google);
            task.addOnCompleteListener(activity, result -> {
              if (closed) return;
              busy = false;
              if (!result.isSuccessful()) { error = "LOGIN_FAILED"; publish(); }
              else { call("ondaCollection"); }
            });
          } catch (Exception exception) { busy = false; error = "LOGIN_FAILED"; publish(); }
        }
        @Override public void onError(GetCredentialException exception) {
          if (!current(serial, owner)) return;
          busy = false;
          error = exception instanceof GetCredentialCancellationException ? "CANCELLED"
            : exception instanceof NoCredentialException ? "NO_CREDENTIAL" : "LOGIN_FAILED";
          publish();
        }
      });
  }
  private void logout() {
    generation++; if (cancellation != null) cancellation.cancel();
    auth.signOut(); cache.edit().clear().apply(); entitlements = new JSONArray(); busy = false;
    campaign = "unavailable"; error = ""; publish();
    credentials.clearCredentialStateAsync(new ClearCredentialStateRequest(), new CancellationSignal(), activity::runOnUiThread,
      new CredentialManagerCallback<Void, ClearCredentialException>() {
        @Override public void onResult(Void result) { }
        @Override public void onError(ClearCredentialException exception) { }
      });
  }
  @Override public void close() {
    closed = true; generation++;
    if (cancellation != null) cancellation.cancel();
    if (auth != null) auth.removeAuthStateListener(authListener);
  }
}
