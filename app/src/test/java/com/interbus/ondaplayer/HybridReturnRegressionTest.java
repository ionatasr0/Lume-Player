package com.interbus.ondaplayer;

import android.content.*;
import android.os.Looper;
import android.webkit.WebView;
import androidx.media3.common.Player;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import java.util.Map;
import static org.junit.Assert.*;

/** Actual Android owners/Media3 object; playWhenReady is an intent, not physical audio evidence. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class HybridReturnRegressionTest {
  @Test public void nativeDetailsKeepTheWebViewEngineAndDurableBookmarkAcrossEveryTheme()throws Exception {
    ServiceController<PlaybackService> serviceLife=Robolectric.buildService(PlaybackService.class).create();
    PlaybackService service=serviceLife.get();
    Player player=ReflectionHelpers.getField(service,"player");
    ActivityController<MainActivity> mainLife=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity main=mainLife.get();WebView web=ReflectionHelpers.getField(main,"web");
    try {
      player.setPlayWhenReady(true);player.setVolume(.42f);
      player.setRepeatMode(Player.REPEAT_MODE_ALL);player.setShuffleModeEnabled(true);
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      JSONObject track=new JSONObject().put("id","stage5-a").put("title","Saved title");
      JSONArray queue=new JSONArray().put(track).put(new JSONObject().put("id","stage5-b"));
      NativeSessionStore.save(main,track,queue,"all",12345,180000,.42f,false);
      String url=web.getUrl();
      for(String theme:new String[]{"dark","classic","light"}) {
        NativeSessionStore.setTheme(main,theme);
        Map<String,?> bookmark=main.getSharedPreferences("onda_native_session",Context.MODE_PRIVATE).getAll();
        assertTrue(DeviceInfoNavigator.open(main,theme,55,"{\"model\":\"Galaxy M34\"}"));
        Intent request=Shadows.shadowOf(main).getNextStartedActivity();assertNotNull(request);
        mainLife.pause();
        ActivityController<OndaDeviceInfoActivity> detailsLife=Robolectric.buildActivity(OndaDeviceInfoActivity.class,request).setup();
        detailsLife.get().finish();detailsLife.pause().stop().destroy();mainLife.resume();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(web,ReflectionHelpers.getField(main,"web"));assertEquals(url,web.getUrl());
        assertEquals(bookmark,main.getSharedPreferences("onda_native_session",Context.MODE_PRIVATE).getAll());
        assertSame(service,PlaybackService.instance);assertSame(player,ReflectionHelpers.getField(service,"player"));
        assertTrue(player.getPlayWhenReady());assertEquals(.42f,player.getVolume(),.0001f);
        assertEquals(Player.REPEAT_MODE_ALL,player.getRepeatMode());assertTrue(player.getShuffleModeEnabled());
        assertFalse(main.isFinishing());
      }
    } finally { mainLife.pause().stop().destroy();serviceLife.destroy(); }
  }
}
