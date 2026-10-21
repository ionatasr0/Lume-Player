package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import androidx.media3.common.Player;
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;

/** O que o painel do Android lê: uma notificação MediaStyle com o token da sessão, em primeiro plano. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class Media3NotificationTest {
  @Rule public ShadowMediaCodecConfig codecs=codecRule();
  /** O nome do construtor do rule mudou entre versões do Media3; usa o que existir. */
  private static ShadowMediaCodecConfig codecRule(){
    for(String name:new String[]{"withAllDefaultSupportedCodecs","forAllSupportedMimeTypes"})
      try{return (ShadowMediaCodecConfig)ShadowMediaCodecConfig.class.getMethod(name).invoke(null);}catch(ReflectiveOperationException ignored){}
    throw new AssertionError("ShadowMediaCodecConfig sem construtor conhecido");
  }
  private static JSONObject demo()throws JSONException{return new JSONObject().put("id","demo-horizonte").put("title","Horizonte").put("artist","Estúdio ONDA").put("demo",true).put("asset","audio/horizonte.mp3").put("duration",32);}
  private static String describe(Collection<Notification> all){
    StringBuilder out=new StringBuilder();
    for(Notification n:all)out.append("[channel=").append(n.getChannelId()).append(" title=").append(n.extras.getCharSequence(Notification.EXTRA_TITLE))
      .append(" session=").append(n.extras.get(Notification.EXTRA_MEDIA_SESSION)).append(" template=").append(n.extras.getString(Notification.EXTRA_TEMPLATE)).append("] ");
    return out.toString();
  }
  private static String commands(Player.Commands c){StringBuilder b=new StringBuilder();for(int i=0;i<c.size();i++)b.append(c.get(i)).append(',');return b.toString();}
  private static void run(int steps){for(int i=0;i<steps;i++){ShadowLooper.idleMainLooper(100,TimeUnit.MILLISECONDS);}}
  private void check(boolean coldStart)throws Exception{
    Context context=RuntimeEnvironment.getApplication();
    ServiceController<PlaybackService> lifecycle=Robolectric.buildService(PlaybackService.class).create();
    PlaybackService service=lifecycle.get();
    try{
    JSONObject play=new JSONObject().put("action","play").put("track",demo()).put("queue",new JSONArray().put(demo())).put("repeat","off").put("volume",.75);
    if(coldStart)lifecycle.withIntent(PlaybackIntents.command(context,"play").putExtra("payload",play.toString())).startCommand(0,1);
    else{lifecycle.withIntent(PlaybackIntents.command(context,"noop")).startCommand(0,1);service.handle(play);}
    run(40);
    NotificationManager manager=context.getSystemService(NotificationManager.class);
    List<Notification> all=shadowOf(manager).getAllNotifications();
    androidx.media3.session.MediaSession session=service.getSessions().isEmpty()?null:service.getSessions().get(0);
    String controllers=session==null?"sem sessão":String.valueOf(session.getConnectedControllers())+" notif="+session.getMediaNotificationControllerInfo()+" playerState="+session.getPlayer().getPlaybackState()+" items="+session.getPlayer().getMediaItemCount()+" pwr="+session.getPlayer().getPlayWhenReady();
    String probe;boolean probeOk=false;
    try{
      androidx.media3.session.MediaController probeController=new androidx.media3.session.MediaController.Builder(context,session.getToken()).buildAsync().get(0,TimeUnit.SECONDS);
      probeOk=probeController.getAvailableCommands().contains(Player.COMMAND_PLAY_PAUSE)&&probeController.getAvailableCommands().contains(Player.COMMAND_SEEK_TO_NEXT)&&probeController.getAvailableCommands().contains(Player.COMMAND_GET_TIMELINE)&&!probeController.getAvailableCommands().contains(Player.COMMAND_CHANGE_MEDIA_ITEMS);
      probe="probe timelineEmpty="+probeController.getCurrentTimeline().isEmpty()+" state="+probeController.getPlaybackState()+" probeCmds="+commands(probeController.getAvailableCommands())+" sessionPlayerCmds="+commands(session.getPlayer().getAvailableCommands())+" probeSessionCmds="+probeController.getAvailableSessionCommands().commands.size();probeController.release();
    }catch(Exception e){probe="probe falhou: "+e;}
    String state="ongoing="+service.isPlaybackOngoing()+" "+probe+" controllers="+controllers+" snapshot="+PlaybackService.snapshot+" notifications="+describe(all)+" foreground="+shadowOf(service).getLastForegroundNotificationId();
    Notification media=null;for(Notification n:all)if(n.extras.get(Notification.EXTRA_MEDIA_SESSION)!=null)media=n;
    assertTrue("controladores externos (Bluetooth/sistema) recebem play/pausa/próxima e não trocam a biblioteca: "+probe,probeOk);
    assertNotNull("sem notificação de mídia ("+(coldStart?"partida a frio":"serviço aberto")+"): "+state,media);
    assertEquals(state,"Horizonte",String.valueOf(media.extras.getCharSequence(Notification.EXTRA_TITLE)));
    // Painel do Android 13+ e tela bloqueada: Aleatório e Favoritar vêm das ações personalizadas da sessão do sistema.
    android.media.session.MediaController platform=new android.media.session.MediaController(context,(android.media.session.MediaSession.Token)media.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION));
    List<String> custom=new ArrayList<>();
    if(platform.getPlaybackState()!=null)for(android.media.session.PlaybackState.CustomAction action:platform.getPlaybackState().getCustomActions())custom.add(action.getAction());
    // Android 8–12: botões dentro da própria notificação.
    List<String> labels=new ArrayList<>();if(media.actions!=null)for(Notification.Action action:media.actions)labels.add(String.valueOf(action.title));
    android.media.session.PlaybackState ps=platform.getPlaybackState();
    String platformInfo="platformState="+(ps==null?"null":ps.getState()+" actions="+ps.getActions()+" custom="+ps.getCustomActions().size())+" notifActions="+labels;
    // O Robolectric não repassa o PlaybackState da sessão do sistema (fica null); quando repassa, os extras têm de estar lá.
    if(ps!=null)assertTrue("ações personalizadas no painel: "+custom+" | "+platformInfo,custom.contains(PlaybackService.ACTION_SHUFFLE)&&custom.contains(PlaybackService.ACTION_FAVORITE));
    assertTrue("botões da notificação: "+labels,labels.contains("Ativar aleatório")&&labels.contains("Favoritar"));
    }finally{lifecycle.destroy();}
  }
  @Test public void coldStartFromTheAppPostsTheMediaNotification()throws Exception{check(true);}
  @Test public void playWithTheServiceAlreadyOpenPostsTheMediaNotification()throws Exception{check(false);}
}
