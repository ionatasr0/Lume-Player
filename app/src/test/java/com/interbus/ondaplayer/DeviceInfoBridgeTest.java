package com.interbus.ondaplayer;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class DeviceInfoBridgeTest {
  @Test public void actualJavaBridgePostsAnExplicitNativeSnapshotLaunchFromWorkerThread()throws Exception {
    org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity activity=controller.get();
    Class<?> bridgeClass=null;for(Class<?> candidate:MainActivity.class.getDeclaredClasses())if(candidate.getSimpleName().equals("Bridge"))bridgeClass=candidate;
    assertNotNull(bridgeClass);
    Constructor<?> ctor=bridgeClass.getDeclaredConstructor(MainActivity.class);ctor.setAccessible(true);Object bridge=ctor.newInstance(activity);
    Method method=bridgeClass.getDeclaredMethod("openDeviceInfo",String.class,int.class);method.setAccessible(true);
    assertNotNull(method.getAnnotation(JavascriptInterface.class));
    ExecutorService worker=Executors.newSingleThreadExecutor();
    try{assertEquals(Boolean.TRUE,worker.submit(()->method.invoke(bridge,"classic",55)).get(5,TimeUnit.SECONDS));}finally{worker.shutdownNow();}
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(intent);
    assertEquals(OndaDeviceInfoActivity.class.getName(),intent.getComponent().getClassName());
    assertEquals("classic",intent.getStringExtra("theme"));assertEquals(55,intent.getIntExtra("track_count",-1));
    assertTrue(new JSONObject(intent.getStringExtra("device_info")).has("sdk"));
    assertFalse(activity.isFinishing());controller.pause().stop().destroy();
  }
  @Test public void rejectedDestroyedHostDoesNotLaunchAndInvalidInputsNormalize() {
    org.robolectric.android.controller.ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
    Activity activity=controller.get();assertTrue(DeviceInfoNavigator.open(activity,"unknown",-5,null));
    Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();assertEquals("dark",intent.getStringExtra("theme"));assertEquals(0,intent.getIntExtra("track_count",-1));
    controller.pause().stop().destroy();assertFalse(DeviceInfoNavigator.open(activity,"dark",1,"{}"));
  }
}
