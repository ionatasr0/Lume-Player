package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.app.Activity;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Both source sets must open safely without owner configuration or network. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class OndaAccountFallbackTest {
  @Test public void missingConfigurationNeverCreatesAUserOrAnEntitlement() {
    Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    JSONObject[] last = {null};
    OndaAccount account = new OndaAccount(activity, state -> last[0] = state);
    try {
      for (String action : new String[]{"snapshot", "login", "redeem", "delete"}) {
        account.command(action);
        assertNotNull(last[0]);
        assertFalse(last[0].optBoolean("configured"));
        assertFalse(last[0].has("user"));
        assertEquals(0, last[0].optJSONArray("entitlements").length());
      }
    } finally { account.close(); activity.finish(); }
  }
}
