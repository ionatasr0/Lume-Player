package com.interbus.ondaplayer;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.json.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28) @LooperMode(LooperMode.Mode.PAUSED)
public class PlayerProjectionTest {
  @Test public void pausedQueueChangesPublishWithoutCreatingAnotherSession() throws Exception {
    org.robolectric.android.controller.ServiceController<PlaybackService> lifecycle=Robolectric.buildService(PlaybackService.class).create();
    try {
      PlaybackService service=lifecycle.get();androidx.media3.session.MediaSession session=service.getSessions().get(0);
      service.handle(new JSONObject().put("action","queue").put("repeat","all"));
      assertEquals("all",new JSONObject(PlaybackService.snapshot).getString("repeat"));
      assertFalse(new JSONObject(PlaybackService.snapshot).getBoolean("playing"));
      assertSame(session,service.getSessions().get(0));assertEquals(1,service.getSessions().size());
      service.handle(new JSONObject().put("action","queue").put("repeat","one"));
      assertEquals("one",new JSONObject(PlaybackService.snapshot).getString("repeat"));
    } finally {lifecycle.destroy();}
  }
}
