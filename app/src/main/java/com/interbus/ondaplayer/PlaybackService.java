package com.interbus.ondaplayer;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.*;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.*;
import java.util.*;
import org.json.*;

/** One MediaSessionService and one ExoPlayer; existing JSON bridge and policies retained. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class PlaybackService extends MediaSessionService {
  static volatile PlaybackService instance;
  static volatile String snapshot="{}",queueSnapshot="[]";
  static final String ACTION_SHUFFLE="onda.shuffle",ACTION_FAVORITE="onda.favorite";
  static volatile long pendingSleepDeadline;
  static volatile boolean pendingSleepAfterTrack;
  private static final int NOTIFICATION=8;
  private final Handler handler=new Handler(Looper.getMainLooper());
  private OndaAudioController controller;
  private Player player;
  private NativeEqualizer equalizer;
  private PlaybackDiagnostics diagnostics;
  // Objetivo 3: normalização = ganho fixo por música no volume do player (não processa amostras).
  private VolumeNormalizer normalizer;
  private final Runnable labPublisher=()->{
    if(this.closing||controller==null||equalizer==null)return;
    AudioLabBackend lab=controller.audioLab;
    equalizer.suspend(lab.config().enabled||lab.processing);
    applyVolume();MainActivity.publishAudioLab(DspConfigStore.snapshot(this,lab));
  };
  static void audioLabChanged(){PlaybackService service=instance;if(service!=null&&!service.closing){service.handler.removeCallbacks(service.labPublisher);service.handler.post(service.labPublisher);}}
  static SpectrumTap audioLabSpectrumTap(){PlaybackService service=instance;return service!=null&&service.controller!=null?service.controller.audioLab.spectrum:null;}
  static String audioLabSnapshot(android.content.Context context){PlaybackService service=instance;return DspConfigStore.snapshot(context,service!=null&&service.controller!=null?service.controller.audioLab:null);}

  private MediaSession session;
  private JSONArray queue=new JSONArray();
  private JSONObject current;
  private String repeat="off",error="",resumeTrackId="";
  private boolean prepared,playWhenReady,countedListen,closing,loading;
  private float volume=.75f,sleepGain=1f,fadeGain=1f;
  // Onda Labs: fade de saída (0.200 b2: só na saída).
  private boolean fadeEnabled;private int fadeMs=FadePolicy.DEFAULT_MS;
  private final Runnable fader=new Runnable(){@Override public void run(){if(closing)return;updateFade();if(fadeEnabled&&isPlaying())handler.postDelayed(this,40);}};
  private boolean muted,shuffle,sleepAfterTrack;
  private boolean historyScheduled;
  private long lastWidgetSync=-1,resumePosition,loadingPosition,sleepDeadline,lastDuration;
  private final ArrayList<String> order=new ArrayList<>();
  private long listenPosition,listenHeard,listenPending;
  private boolean listenWasPlaying,listenCounted;
  private JSONObject listenTrack;
  private final Runnable sleeper=()->checkSleep();
  private final Runnable historyRecorder=()->{
    historyScheduled=false;
    if(!closing&&isPlaying()&&!countedListen&&current!=null){countedListen=true;NativeSessionStore.recordListening(this,current.optString("id"));}
  };
  private final Runnable ticker=new Runnable(){@Override public void run(){if(closing)return;sampleListening();emit(false);if(isPlaying())handler.postDelayed(this,500);}};
  boolean usesLegacySource(String id){return controller!=null&&controller.referencesLegacy(this,id);}

  /** Soma o avanço real da posição desde a amostra anterior, se estava tocando. */
  private void sampleListening(){
    if(listenTrack==null||player==null||!prepared)return;
    long now=position();
    long delta=ListenPolicy.heardDelta(listenWasPlaying,listenPosition,now);
    listenPosition=now;listenWasPlaying=isPlaying();
    if(delta<=0)return;
    listenHeard+=delta;listenPending+=delta;
    if(!listenCounted&&ListenPolicy.validPlay(listenHeard,duration())){listenCounted=true;flushListening(true);return;}
    if(ListenPolicy.shouldFlush(listenPending))flushListening(false);
  }
  private void flushListening(boolean countedPlay){
    if(listenTrack==null||(listenPending<=0&&!countedPlay))return;
    ListeningStats.get(this).add(listenTrack,listenPending,countedPlay);listenPending=0;
  }
  /** Nova execução da faixa: carregar, repetir ou voltar ao início. */
  private void startListening(JSONObject track){
    flushListening(false);
    listenTrack=track;listenHeard=0;listenPending=0;listenCounted=false;listenWasPlaying=false;listenPosition=0;
  }
  private void stopSampling(){sampleListening();listenWasPlaying=false;flushListening(false);}

  @Override public void onCreate(){
    super.onCreate();instance=this;equalizer=new NativeEqualizer(this);
    NotificationManager manager=getSystemService(NotificationManager.class);
    NotificationChannel channel=new NotificationChannel("onda_playback","Reprodução do Onda",NotificationManager.IMPORTANCE_LOW);
    channel.setDescription("Controles da música, Bluetooth e tela bloqueada");channel.setShowBadge(false);manager.createNotificationChannel(channel);
    controller=new OndaAudioController(this);player=controller.player();player.addListener(events);
    // O ExoPlayer já nasce com um audioSessionId e só avisa quando ele muda: o EQ liga no id inicial também.
    equalizer.suspend(controller.audioLab.config().enabled);
    if(player instanceof ExoPlayer)equalizer.attach(((ExoPlayer)player).getAudioSessionId());
    // O processador do Onda não normaliza mais: só Forçar volume e Audio Lab passam por ele.
    controller.loudness.setEnabled(false);
    normalizer=new VolumeNormalizer(this,handler,this::applyVolume);normalizer.setEnabled(normalizationEnabled(this));
    player.setPlaybackSpeed(speed(this));
    controller.loudness.setBoost(boost(this));fadeEnabled=fadeEnabled(this);fadeMs=fadeMs(this);
    // Operação FLAC nativo: caminho do áudio (processado ou fiel) e o diagnóstico do que está tocando.
    OndaAudioController.Fidelity fidelity=controller.fidelity();if(fidelity!=null)fidelity.speed=speed(this);
    diagnostics=new PlaybackDiagnostics(this,controller,()->normalizer!=null?normalizer.snapshot():null);if(player instanceof ExoPlayer)((ExoPlayer)player).addAnalyticsListener(diagnostics);
    if(player instanceof ExoPlayer)((ExoPlayer)player).addAnalyticsListener(new ExplorerPlaybackAnalytics());
    DefaultMediaNotificationProvider provider=new DefaultMediaNotificationProvider.Builder(this).setNotificationId(NOTIFICATION).setChannelId("onda_playback").build();
    provider.setSmallIcon(R.drawable.ic_wave);setMediaNotificationProvider(provider);
    SessionTransport transport=new SessionTransport(player,new SessionTransport.Commands(){
      public void play(){PlaybackService.this.play();}public void pause(){PlaybackService.this.pause();}public void stop(){shutdown();}
      public void next(){advance(1,false);}public void previous(){PlaybackService.this.previous();}public void seek(long position){PlaybackService.this.seek(position);}
      public void select(int index,long position){if(index>=0&&index<player.getMediaItemCount()){JSONObject track=trackById(player.getMediaItemAt(index).mediaId);if(track!=null){resumeTrackId=track.optString("id");resumePosition=position;load(track,player.getPlayWhenReady());}}}
      public void repeat(int mode){repeat=mode==Player.REPEAT_MODE_ONE?"one":mode==Player.REPEAT_MODE_ALL?"all":"off";controller.repeat(repeat);persistSession();emit(true);}
      public void shuffle(boolean enabled){if(enabled!=shuffle)toggleShuffle();}
      public void prepare(){if(player.getMediaItemCount()==0&&current!=null)load(current,false);else player.prepare();}
    });
    session=new MediaSession.Builder(this,transport).setSessionActivity(openApp()).setCallback(new MediaSession.Callback(){
      @Override public MediaSession.ConnectionResult onConnect(MediaSession session,MediaSession.ControllerInfo info){
        MediaSession.ConnectionResult base=MediaSession.Callback.super.onConnect(session,info);
        if(!base.isAccepted)return base;
        // Media3 1.11: o resultado padrão traz os comandos vazios (o "padrão" é resolvido depois). Montar a partir dele
        // deixava todo controlador — inclusive o da notificação — sem nenhum comando, e o player sumia do painel.
        // Usa os conjuntos padrão explícitos, sem trocar a biblioteca por URIs externas.
        Player.Commands playerCommands=MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
          .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS).remove(Player.COMMAND_SET_MEDIA_ITEM).build();
        // Aleatório/Favoritar: notificação (alimenta painel e tela bloqueada), carro e controladores confiáveis.
        boolean extras=session.isMediaNotificationController(info)||session.isAutomotiveController(info)||session.isAutoCompanionController(info)||info.isTrusted();
        SessionCommands.Builder commands=MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon();
        if(extras)commands.add(new SessionCommand(ACTION_SHUFFLE,Bundle.EMPTY)).add(new SessionCommand(ACTION_FAVORITE,Bundle.EMPTY));
        MediaSession.ConnectionResult.AcceptedResultBuilder result=new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
          .setAvailablePlayerCommands(playerCommands).setAvailableSessionCommands(commands.build());
        // A notificação (e por ela o painel/tela bloqueada) recebe os botões já na conexão, como pede o Media3.
        if(extras)result.setMediaButtonPreferences(buttons());
        return result.build();
      }
      @Override public ListenableFuture<SessionResult> onCustomCommand(MediaSession session,MediaSession.ControllerInfo info,SessionCommand command,Bundle args){
        if(ACTION_SHUFFLE.equals(command.customAction))toggleShuffle();else if(ACTION_FAVORITE.equals(command.customAction))toggleFavorite();
        else return Futures.immediateFuture(new SessionResult(SessionError.ERROR_NOT_SUPPORTED));
        return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
      }
      @Override public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(MediaSession session,MediaSession.ControllerInfo info){
        if(current==null)restoreBookmark();
        if(current==null)return Futures.immediateFailedFuture(new IllegalStateException("No saved audio"));
        try{controller.synchronize(queue,current);List<MediaItem> items=new ArrayList<>();for(int i=0;i<player.getMediaItemCount();i++)items.add(player.getMediaItemAt(i));
          return Futures.immediateFuture(new MediaSession.MediaItemsWithStartPosition(items,controller.indexOf(current.optString("id")),resumePosition));
        }catch(Exception error){return Futures.immediateFailedFuture(error);}
      }
    }).build();
    addSession(session);
    restoreBookmark();updateButtons();
    if(pendingSleepDeadline>0||pendingSleepAfterTrack){sleepDeadline=pendingSleepDeadline;sleepAfterTrack=pendingSleepAfterTrack;pendingSleepDeadline=0;pendingSleepAfterTrack=false;controller.pauseAtEnd(sleepAfterTrack);if(sleepDeadline>0)handler.postDelayed(sleeper,1000);}
  }
  @Override public MediaSession onGetSession(MediaSession.ControllerInfo info){return session;}

  private void restoreBookmark(){
    NativeSessionStore.State saved=NativeSessionStore.read(this);
    if(NativeSessionStore.available(this,saved.track)){
      current=saved.track;queue=saved.queue;queueSnapshot=queue.toString();repeat=saved.repeat;volume=saved.volume;muted=saved.muted;
      resumeTrackId=current.optString("id");resumePosition=saved.position;
    }
  }
  @Override public int onStartCommand(Intent intent,int flags,int id){
    int result=super.onStartCommand(intent,flags,id);
    if(!PlaybackIntents.trusted(this,intent))return result;
    try{
      JSONObject command=intent.hasExtra("payload")?new JSONObject(intent.getStringExtra("payload")):new JSONObject().put("action",intent.getAction());
      if("play".equals(command.optString("action")))ensureForeground();
      if(intent.getAction()!=null&&intent.getAction().startsWith(OndaWidgets.ACTION_PREFIX))handleWidget(intent.getAction().substring(OndaWidgets.ACTION_PREFIX.length()));else handle(command);
    }catch(Exception error){fail("Não foi possível iniciar a reprodução.");}
    return START_NOT_STICKY;
  }

  void handle(JSONObject data){
    String action=data.optString("action");
    switch(action){
      case "queue": {
        String previous=queueSnapshot+"|"+repeat+"|"+shuffle;
        setQueue(data);
        // Presentation observers also need a fresh projection while audio is paused.
        if(!previous.equals(queueSnapshot+"|"+repeat+"|"+shuffle))emit(true);
        break;
      }
      case "video":
        JSONObject video=data.optJSONObject("track");
        if(video!=null&&video.optBoolean("video")){pause();releasePlayer();current=video;setQueue(data);finishVideoSelection();}
        break;
      case "metadata": editMetadata(data.optJSONObject("track"));break;
      case "audioLab":{
        try{
          DspConfig value=DspConfigStore.command(this,data);
          equalizer.suspend(value.enabled||controller.audioLab.processing);
          if(!"copy".equals(data.optString("operation")))controller.audioLab.configure(value);
          labPublisher.run();
        }catch(IllegalArgumentException e){MainActivity.publishAudioLab(DspConfigStore.errorSnapshot(this,controller.audioLab,e.getMessage()));}
        break;
      }
      case "equalizer":equalizer.configure(data.optJSONObject("settings"));applyVolume();break;
      case "play":
        JSONObject traceTrack=data.optJSONObject("track");
        ExplorerPlaybackTrace.select(data.optString("explorerTrace"),traceTrack==null?"":traceTrack.optString("id"));
        setQueue(data);
        volume=(float)Math.max(0,Math.min(1,data.optDouble("volume",volume)));muted=data.optBoolean("muted",muted);
        JSONObject track=data.optJSONObject("track");
        if(track!=null && (current==null || !track.optString("id").equals(current.optString("id")))){
          resumeTrackId=track.optString("id");resumePosition=Math.max(0,data.optLong("position",0));load(track,true);
        }
        else play();
        break;
      case "pause":pause();break;
      case "stop":shutdown();break;
      case "seek":seek(data.optLong("position"));break;
      case "volume":volume=(float)Math.max(0,Math.min(1,data.optDouble("volume",volume)));muted=data.optBoolean("muted",muted);applyVolume();NativeSessionStore.saveVolume(this,volume,muted);emit(false);break;
      case "next":advance(1,false);break;
      case "previous":previous();break;
      // Notificação (Android 8–12 usa as ações da notificação; 13+ usa as ações personalizadas da sessão).
      case "shuffle_toggle":toggleShuffle();break;
      case "favorite_toggle":toggleFavorite();break;
      // O app avisa quando a favorita muda por lá, para o coração da notificação acompanhar.
      case "favorite":setFavoriteFlag(data.optString("id"),data.optBoolean("favorite"));emit(true);break;
      case "sleep":setSleep(data);break;
      // 0.14.2.3: Normalização de volume (Configurações > Seu som).
      // 0.14.2.4: velocidade da reprodução (0,5× a 2×, mantendo o tom).
      case "speed":setSpeed(this,(float)data.optDouble("value",1));player.setPlaybackSpeed(speed(this));emit(true);break;
      case "normalize":setNormalization(this,data.optBoolean("enabled",true));normalizer.setEnabled(data.optBoolean("enabled",true));emit(true);break;
      // 0.200: Forçar volume (100% a 300%) e fade in/out do Onda Labs.
      case "boost":setBoost(this,(float)data.optDouble("value",1));controller.loudness.setBoost(boost(this));emit(true);break;
      case "fade":setFade(this,data.optBoolean("enabled",false),data.optLong("ms",FadePolicy.DEFAULT_MS));fadeEnabled=fadeEnabled(this);fadeMs=fadeMs(this);if(!fadeEnabled){fadeGain=1f;applyVolume();}else startFade();emit(true);break;
      // Operação FLAC nativo: "Saída em alta resolução" (Configurações › Seu som).
      // Objetivo 3: alta resolução não tem mais chave; o comando antigo é aceito e ignorado.
      case "hires":break;
    }
    // Ajustes que decidem entre o caminho processado e o fiel: aplica na hora, na mesma posição.
    switch(action){case "speed":case "boost":case "audioLab":refreshFidelity();break;default:break;}
  }

  private boolean temporaryQueue;
  private String timelineKey="";
  private void setQueue(JSONObject data){
    JSONArray incoming=data.optJSONArray("queue");if(incoming!=null){temporaryQueue=data.optBoolean("temporary");queue=incoming;queueSnapshot=incoming.toString();}
    if(data.has("repeat"))repeat=data.optString("repeat","off");
    if(data.has("shuffle"))shuffle=data.optBoolean("shuffle");
    JSONArray incomingOrder=data.optJSONArray("order");
    if(incomingOrder!=null){order.clear();for(int i=0;i<incomingOrder.length();i++)order.add(incomingOrder.optString(i));}
    // O app reenvia a fila a cada redesenho; só refaz a timeline quando algo mudou de verdade.
    String key=queueSnapshot+"|"+repeat+"|"+shuffle+"|"+(current!=null?current.optString("id"):"");
    if(!key.equals(timelineKey)){timelineKey=key;syncTimeline();}
    persistSession();
  }
  private void editMetadata(JSONObject edited){
    if(edited==null||current==null||!edited.optString("id").equals(current.optString("id")))return;
    try{
      for(String field:new String[]{"title","artist","album"})if(edited.has(field))current.put(field,edited.optString(field));
      for(int i=0;i<queue.length();i++){
        JSONObject item=queue.optJSONObject(i);
        if(item!=null&&item.optString("id").equals(current.optString("id")))for(String field:new String[]{"title","artist","album"})item.put(field,current.optString(field));
      }
      queueSnapshot=queue.toString();timelineKey="";syncTimeline();emit(true);
    }catch(JSONException ignored){}
  }
  private void handleWidget(String request){
    if(!"toggle".equals(request)&&!"next".equals(request)&&!"previous".equals(request))return;
    // The foreground PendingIntent is sent only by a deliberate launcher button tap.
    ensureForeground();
    if(current==null){
      NativeSessionStore.State saved=NativeSessionStore.read(this);
      if(NativeSessionStore.available(this,saved.track)){
        current=saved.track;queue=saved.queue;queueSnapshot=queue.toString();repeat=saved.repeat;
        volume=saved.volume;muted=saved.muted;resumeTrackId=current.optString("id");resumePosition=saved.position;
      }
    }
    boolean available=current!=null&&!current.optBoolean("video")&&(player.getMediaItemCount()>0||NativeSessionStore.available(this,current));
    String action=WidgetPlaybackPolicy.action(request,isPlaying(),playWhenReady,available);
    if("play".equals(action))play();
    else if("pause".equals(action))pause();
    else if("next".equals(action)){resumeTrackId="";resumePosition=0;advance(1,false);}
    else if("previous".equals(action)){
      if(player.getMediaItemCount()==0&&position()>3000){resumePosition=0;play();}
      else {resumeTrackId="";resumePosition=0;previous();}
    }
    else {dropForeground();OndaWidgets.updateAll(this);if(current==null)stopSelf();}
    if(!isPlaying()&&!playWhenReady)dropForeground();
  }
  private void persistSession(){
    if(temporaryQueue)return;
    long at=position();
    if(player.getMediaItemCount()==0&&resumeTrackId.equals(current!=null?current.optString("id"):""))at=resumePosition;
    NativeSessionStore.save(this,current,queue,repeat,at,duration(),volume,muted);
  }
  private void syncWidgets(boolean force){
    long now=SystemClock.elapsedRealtime();if(!WidgetPlaybackPolicy.updateDue(force,now,lastWidgetSync))return;
    lastWidgetSync=now;persistSession();OndaWidgets.updateAll(this);
  }
  private void syncTimeline(){
    if(current==null||current.optBoolean("video")||player.getMediaItemCount()==0)return;
    try{controller.synchronize(queue,current);controller.repeat(repeat);controller.shuffle(shuffle);}catch(Exception error){fail("Esta música está sem acesso. Confira a permissão ou reconecte o armazenamento.");}
  }
  private void releasePlayer(){
    stopSampling();prepared=false;countedListen=false;loadingPosition=0;handler.removeCallbacks(ticker);
    if(equalizer!=null)equalizer.detach();
    if(controller!=null)controller.clear();
  }
  private void load(JSONObject track,boolean autoplay){
    handler.removeCallbacks(historyRecorder);historyScheduled=false;
    stopSampling();current=track;error="";playWhenReady=autoplay;startListening(track);countedListen=false;
    String id=track.optString("id");long bookmarked=id.equals(resumeTrackId)?resumePosition:0;resumeTrackId="";resumePosition=0;loadingPosition=bookmarked;
    if(!MainActivity.validId(id)){fail("Arquivo inválido.");return;}
    if(track.optBoolean("video")){releasePlayer();finishVideoSelection();return;}
    normalizer.track(track,queue);
    loading=true;
    try{
      controller.synchronize(queue,current);controller.repeat(repeat);controller.shuffle(shuffle);controller.pauseAtEnd(sleepAfterTrack);
      ExplorerPlaybackTrace.current(id,"timeline",SystemClock.elapsedRealtime());
      controller.select(id,WidgetPlaybackPolicy.resumePosition(bookmarked,TrackInfo.durationMs(track)),autoplay);applyVolume();
    }catch(Exception error){fail("Esta música está sem acesso. Confira a permissão, o cartão ou escolha outra faixa.");}
    finally{loading=false;}
    emit(true);
  }
  private void finishVideoSelection(){playWhenReady=false;equalizer.selectVideo();dropForeground();emit(false);syncWidgets(true);}
  private void ensureForeground(){
    // Bootstrap only: MediaSessionService owns all subsequent updates, with the same ID.
    if(isPlaying())return;
    Notification n=new Notification.Builder(this,"onda_playback").setSmallIcon(R.drawable.ic_wave).setContentTitle("Onda Player")
      .setContentText("Preparando seu som…").setContentIntent(openApp()).setCategory(Notification.CATEGORY_TRANSPORT).setOnlyAlertOnce(true).build();
    startForeground(NOTIFICATION,n);
  }
  private void play(){
    if(current==null)restoreBookmark();if(current==null){shutdown();return;}
    if(current.optBoolean("video")){emit(false);return;}
    // Primeiro plano: o Media3 cuida ao tocar; o aviso provisório fica só para partidas a frio (onStartCommand/widget).
    if(player.getMediaItemCount()==0){load(current,true);return;}
    playWhenReady=true;
    if(player.getPlaybackState()==Player.STATE_ENDED)seek(0);
    if(player.getPlaybackState()==Player.STATE_IDLE)player.prepare();
    applyVolume();player.play();
  }
  private void pause(){playWhenReady=false;stopSampling();player.pause();handler.removeCallbacks(ticker);handler.removeCallbacks(historyRecorder);historyScheduled=false;emit(true);}
  // Sem faixa carregada (falha ou widget sem música) não sobra o aviso "Preparando seu som…" na barra.
  private void dropForeground(){if(!isPlaying()&&player.getMediaItemCount()==0)stopForeground(STOP_FOREGROUND_REMOVE);}
  private void seek(long target){
    if(player.getMediaItemCount()==0){resumePosition=Math.max(0,target);return;}
    long bounded=Math.max(0,duration()>0?Math.min(duration(),target):target);sampleListening();
    if(bounded==0&&listenTrack!=null&&listenHeard>0)startListening(current);
    player.seekTo(bounded);listenPosition=bounded;emit(true);
  }
  private JSONObject trackById(String id){
    if(current!=null&&id.equals(current.optString("id")))return current;
    for(int i=0;i<queue.length();i++){JSONObject track=queue.optJSONObject(i);if(track!=null&&id.equals(track.optString("id")))return track;}return null;
  }
  private void completeListening(long end){
    if(listenWasPlaying&&end>listenPosition&&end-listenPosition<=ListenPolicy.MAX_STEP_MS){listenHeard+=end-listenPosition;listenPending+=end-listenPosition;}
    if(!listenCounted&&ListenPolicy.validPlay(listenHeard,lastDuration)){listenCounted=true;flushListening(true);}else flushListening(false);listenWasPlaying=false;
  }
  private final Player.Listener events=new Player.Listener(){
    @Override public void onAudioSessionIdChanged(int id){if(closing)return;equalizer.attach(id);applyVolume();}
    @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){
      if(closing)return;
      if(reason==Player.DISCONTINUITY_REASON_AUTO_TRANSITION)completeListening(oldPosition.positionMs);
      else if(reason==Player.DISCONTINUITY_REASON_SEEK){listenPosition=newPosition.positionMs;}
    }
    @Override public void onMediaItemTransition(MediaItem item,int reason){
      if(closing||loading||item==null)return;
      JSONObject track=trackById(item.mediaId);
      if(track!=null&&(current==null||!item.mediaId.equals(current.optString("id"))||reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)){
        if(reason!=Player.MEDIA_ITEM_TRANSITION_REASON_AUTO&&reason!=Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)stopSampling();
        handler.removeCallbacks(historyRecorder);historyScheduled=false;
        current=track;startListening(track);countedListen=false;loadingPosition=0;error="";
      }
      controller.loudness.reset();
      if(track!=null)normalizer.track(track,queue);
      // Música nova: volume normal de novo (o fade da anterior acabou).
      if(isPlaying()||player.getPlayWhenReady())startFade();
    }
    // Tocando: acompanha o fim da música. Pausou: para de calcular.
    @Override public void onIsPlayingChanged(boolean playing){
      if(closing)return;
      if(playing)startFade();else handler.removeCallbacks(fader);
    }
    // ReplayGain da faixa (se o arquivo tiver): ganho exato no lugar da medição.
    @Override public void onTracksChanged(Tracks tracks){
      if(closing)return;
      normalizer.replayGain(replayGain(tracks));
    }
    @Override public void onPlayWhenReadyChanged(boolean ready,int reason){
      if(!closing&&!ready&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM&&sleepAfterTrack){completeListening(duration());finishTrackForSleep();}
    }
    @Override public void onPlayerError(PlaybackException exception){
      if(closing)return;fail("O motor de áudio não conseguiu reproduzir este arquivo ("+exception.getErrorCodeName()+"). Confira o arquivo e a permissão.");
    }
    @Override public void onEvents(Player source,Player.Events changes){
      if(closing||loading)return;
      // Carregamento em partes, volume e timeline não mudam o estado do Onda: sem emitir, sem widget, sem notificação.
      if(!changes.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED,Player.EVENT_PLAY_WHEN_READY_CHANGED,Player.EVENT_IS_PLAYING_CHANGED,
        Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_POSITION_DISCONTINUITY,Player.EVENT_PLAYER_ERROR))return;prepared=source.getPlaybackState()==Player.STATE_READY;playWhenReady=source.getPlayWhenReady();
      if(prepared){loadingPosition=0;lastDuration=duration();}
      if(isPlaying()){
        if(!listenWasPlaying){listenPosition=position();listenWasPlaying=true;}
        handler.removeCallbacks(ticker);handler.post(ticker);
        if(!countedListen&&!historyScheduled){historyScheduled=true;handler.postDelayed(historyRecorder,1000);}
      }else{stopSampling();handler.removeCallbacks(ticker);handler.removeCallbacks(historyRecorder);historyScheduled=false;}
      if(source.getPlaybackState()==Player.STATE_ENDED){completeListening(duration());playWhenReady=false;}
      emit(true);
    }
  };

  private void previous(){if(position()>3000)seek(0);else advance(-1,false);}
  private void advance(int direction,boolean automatic){
    if(current==null||queue.length()==0){pause();return;}
    if(automatic && "one".equals(repeat)){seek(0);play();return;}
    JSONObject track=neighbor(direction,automatic);
    if(track==null){pause();return;}
    load(track,true);
  }
  /** Faixa vizinha na fila (null no fim da fila sem repetição). */
  private JSONObject neighbor(int direction,boolean automatic){
    if(current==null||queue.length()==0)return null;
    int index=-1;
    for(int i=0;i<queue.length();i++)if(current.optString("id").equals(queue.optJSONObject(i).optString("id"))){index=i;break;}
    int next=index<0?0:index+direction;
    if(next<0||next>=queue.length()){
      if(automatic&&!"all".equals(repeat))return null;
      next=(next+queue.length())%queue.length();
    }
    return queue.optJSONObject(next);
  }

  // ---- 0.14.2.1: Aleatório e Favoritar pela notificação ----
  private List<String> queueIds(){List<String> ids=new ArrayList<>();for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item!=null)ids.add(item.optString("id"));}return ids;}
  private void toggleShuffle(){
    if(queue.length()==0)return;
    List<String> ids=queueIds(),next;
    if(!shuffle){order.clear();order.addAll(ids);next=PlayerModesPolicy.shuffle(ids,current!=null?current.optString("id"):"",new Random());shuffle=true;}
    else{next=PlayerModesPolicy.restore(ids,order);shuffle=false;}
    Map<String,JSONObject> byId=new HashMap<>();
    for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item!=null&&!byId.containsKey(item.optString("id")))byId.put(item.optString("id"),item);}
    JSONArray reordered=new JSONArray();for(String id:next){JSONObject item=byId.remove(id);if(item!=null)reordered.put(item);}
    queue=reordered;queueSnapshot=queue.toString();
    NativeModeStore.shuffle(this,shuffle,order);syncTimeline();persistSession();emit(true);
  }
  private void toggleFavorite(){
    if(current==null||current.optBoolean("video"))return;
    String id=current.optString("id");boolean favorite=!current.optBoolean("favorite");
    setFavoriteFlag(id,favorite);NativeModeStore.favorite(this,id,favorite);emit(true);
  }
  private void setFavoriteFlag(String id,boolean favorite){
    if(id==null||id.isEmpty())return;
    try{
      if(current!=null&&id.equals(current.optString("id")))current.put("favorite",favorite);
      for(int i=0;i<queue.length();i++){JSONObject item=queue.optJSONObject(i);if(item!=null&&id.equals(item.optString("id")))item.put("favorite",favorite);}
      queueSnapshot=queue.toString();
    }catch(JSONException ignored){}
  }

  // ---- 0.14.2.1: Temporizador ----
  private void setSleep(JSONObject data){
    handler.removeCallbacks(sleeper);sleepGain=1f;
    String mode=data.optString("mode");
    sleepAfterTrack="track".equals(mode);
    sleepDeadline="time".equals(mode)?PlayerModesPolicy.deadline(SystemClock.elapsedRealtime(),data.optLong("minutes")):0;
    if(sleepDeadline>0)handler.postDelayed(sleeper,1000);
    controller.pauseAtEnd(sleepAfterTrack);applyVolume();emit(true);
  }
  private void clearSleep(){handler.removeCallbacks(sleeper);sleepDeadline=0;sleepAfterTrack=false;sleepGain=1f;controller.pauseAtEnd(false);applyVolume();}
  private void checkSleep(){
    if(sleepDeadline<=0)return;
    long now=SystemClock.elapsedRealtime();
    if(PlayerModesPolicy.expired(now,sleepDeadline)){
      // Pausado quando o prazo acaba: só desliga o temporizador. Tocando: pausa (o volume já desceu no fade).
      if(isPlaying())pause();
      clearSleep();emit(true);return;
    }
    float gain=isPlaying()?PlayerModesPolicy.sleepGain(now,sleepDeadline):1f;
    if(gain!=sleepGain){sleepGain=gain;applyVolume();}
    handler.postDelayed(sleeper,gain<1f?250:1000);
  }
  /** "Fim da música": para quando a faixa acaba e deixa a próxima pronta, sem tocar. */
  private void finishTrackForSleep(){
    JSONObject next="one".equals(repeat)?current:neighbor(1,true);
    clearSleep();pause();
    if(next!=null)load(next,false);else seek(0);
  }
  private boolean isPlaying(){return player!=null&&player.isPlaying();}
  private long position(){
    if(player!=null&&player.getMediaItemCount()>0)return Math.max(0,player.getCurrentPosition());
    return current!=null&&resumeTrackId.equals(current.optString("id"))?resumePosition:loadingPosition;
  }
  private long duration(){long value=player!=null?player.getDuration():C.TIME_UNSET;return value!=C.TIME_UNSET?Math.max(0,value):TrackInfo.durationMs(current);}
  // 0.14.2.3: o volume do app foi aposentado; quem manda é o volume do Android. Ficam só o fade do timer e a margem do EQ.
  private void applyVolume(){if(player!=null)player.setVolume(muted?0:sleepGain*fadeGain*equalizer.volumeScale()*(normalizer!=null?normalizer.gain():1f));}
  /** Acompanha a posição para descer o volume no fim. A música sempre começa no volume normal (sem fade de entrada). */
  private void startFade(){
    handler.removeCallbacks(fader);
    if(!fadeEnabled){if(fadeGain!=1f){fadeGain=1f;applyVolume();}return;}
    handler.post(fader);
  }
  private void updateFade(){
    float gain=fadeEnabled?FadePolicy.gain(position(),"one".equals(repeat)?0:duration(),fadeMs):1f;
    if(Math.abs(gain-fadeGain)>.002f||(gain==1f&&fadeGain!=1f)){fadeGain=gain;applyVolume();}
  }
  // Objetivo 2: preferências de áudio em AudioPreferences (Kotlin); estes atalhos mantêm as chamadas antigas.
  static float boost(Context context){return AudioPreferences.boost(context);}
  static void setBoost(Context context,float value){AudioPreferences.setBoost(context,value);}
  static boolean fadeEnabled(Context context){return AudioPreferences.fadeEnabled(context);}
  static int fadeMs(Context context){return AudioPreferences.fadeMs(context);}
  static void setFade(Context context,boolean enabled,long ms){AudioPreferences.setFade(context,enabled,ms);}
  static float clampSpeed(float value){return AudioPreferences.clampSpeed(value);}
  private void refreshFidelity(){
    if(controller==null)return;OndaAudioController.Fidelity fidelity=controller.fidelity();
    if(fidelity!=null)fidelity.speed=speed(this);
    controller.reapplyAudioPath();
  }
  /**
   * Objetivo 3 (gerenciador de arquivos, thread principal): antes de mexer no arquivo da música que
   * está tocando, pausa; devolve se estava tocando. Depois, reabre a fonte no mesmo ponto.
   */
  static boolean holdForFile(String id){
    PlaybackService s=instance;
    if(s==null||s.closing||s.current==null||id==null||!id.equals(s.current.optString("id"))||s.player.getMediaItemCount()==0)return false;
    boolean was=s.player.getPlayWhenReady();if(was)s.pause();return was;
  }
  static void reopenAfterFile(String id,boolean play){
    PlaybackService s=instance;
    if(s==null||s.closing||id==null)return;
    if(s.normalizer!=null)s.normalizer.forget(id);
    if(s.current==null||!id.equals(s.current.optString("id"))||s.player.getMediaItemCount()==0)return;
    long at=s.position();s.player.stop();s.player.prepare();s.player.seekTo(at);
    if(play)s.play();else s.emit(true);
  }
  /** Diagnóstico da reprodução para Configurações (JSON). Sem serviço ativo, só o ajuste salvo. */
  static String playbackDiagnostics(Context context){
    PlaybackService service=instance;
    try{JSONObject result=service!=null&&service.diagnostics!=null&&!service.closing?service.diagnostics.snapshot():new JSONObject().put("idle",true);
      result.put("explorerLatency",ExplorerPlaybackTrace.snapshot());return result.toString();}catch(org.json.JSONException e){return "{}";}
  }
  static float speed(Context context){return AudioPreferences.speed(context);}
  static void setSpeed(Context context,float value){AudioPreferences.setSpeed(context,value);}
  static boolean normalizationEnabled(Context context){return AudioPreferences.normalization(context);}
  static void setNormalization(Context context,boolean enabled){AudioPreferences.setNormalization(context,enabled);}
  /** REPLAYGAIN_TRACK_GAIN de tags ID3 (TXXX) ou Vorbis/FLAC, lido dos metadados que o Media3 já extrai. */
  static Double replayGain(Tracks tracks){
    java.util.regex.Pattern tag=java.util.regex.Pattern.compile("REPLAYGAIN_TRACK_GAIN[\\s:=]+(?:values=\\[)?\\s*([+-]?\\d+(?:[.,]\\d+)?)",java.util.regex.Pattern.CASE_INSENSITIVE);
    for(Tracks.Group group:tracks.getGroups()){
      if(group.getType()!=C.TRACK_TYPE_AUDIO)continue;
      for(int i=0;i<group.length;i++){
        Metadata metadata=group.getTrackFormat(i).metadata;if(metadata==null)continue;
        for(int e=0;e<metadata.length();e++){java.util.regex.Matcher m=tag.matcher(String.valueOf(metadata.get(e)));if(m.find())return OndaLoudness.parseReplayGain(m.group(1));}
      }
    }
    return null;
  }
  private PendingIntent openApp(){return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
  private String buttonsKey="";
  // Botões extras como ações personalizadas da sessão (SLOT_OVERFLOW): é delas que o painel do Android 13+
  // e a tela bloqueada tiram os dois botões além de Anterior/Play/Próxima. Os slots "secundários" não viravam ações.
  private void updateButtons(){
    if(session==null)return;
    String key=shuffle+"|"+favorite();if(key.equals(buttonsKey))return;buttonsKey=key;
    session.setMediaButtonPreferences(buttons());
  }
  private ImmutableList<CommandButton> buttons(){
    return ImmutableList.of(
      new CommandButton.Builder(shuffle?CommandButton.ICON_SHUFFLE_ON:CommandButton.ICON_SHUFFLE_OFF).setSessionCommand(new SessionCommand(ACTION_SHUFFLE,Bundle.EMPTY))
        .setDisplayName(shuffle?"Desativar aleatório":"Ativar aleatório").setIconResId(shuffle?R.drawable.ic_notify_shuffle_on:R.drawable.ic_notify_shuffle).setSlots(CommandButton.SLOT_OVERFLOW).build(),
      new CommandButton.Builder(favorite()?CommandButton.ICON_HEART_FILLED:CommandButton.ICON_HEART_UNFILLED).setSessionCommand(new SessionCommand(ACTION_FAVORITE,Bundle.EMPTY))
        .setDisplayName(favorite()?"Remover das favoritas":"Favoritar").setIconResId(favorite()?R.drawable.ic_notify_favorite_on:R.drawable.ic_notify_favorite).setSlots(CommandButton.SLOT_OVERFLOW).build());
  }
  private void emit(boolean notify){
    if(closing||session==null)return;
    try{
      snapshot=new JSONObject().put("id",current!=null?current.optString("id"):"").put("playing",isPlaying())
        .put("buffering",playWhenReady&&player.getPlaybackState()==Player.STATE_BUFFERING)
        .put("position",position()/1000.0).put("duration",duration()/1000.0).put("volume",volume).put("muted",muted)
        .put("sampledAtMs",SystemClock.elapsedRealtime())
        .put("video",current!=null&&current.optBoolean("video")).put("error",error).put("repeat",repeat)
        .put("shuffle",shuffle).put("temporary",temporaryQueue).put("favorite",favorite()).put("modesChanged",NativeModeStore.pending(this)).put("sleep",sleepState()).put("speed",speed(this)).put("boost",boost(this)).put("fade",fadeEnabled).put("fadeMs",fadeMs).toString();
      // Atualizações periódicas (posição) só vão ao WebView com o app na tela; ao voltar, onResume publica o estado.
      if(notify||MainActivity.visible)MainActivity.publishState(snapshot);
    }catch(JSONException ignored){}
    if(notify)updateButtons();syncWidgets(notify);
  }
  private boolean favorite(){return current!=null&&current.optBoolean("favorite");}
  private Object sleepState()throws JSONException{
    if(sleepDeadline>0)return new JSONObject().put("mode","time").put("remaining",PlayerModesPolicy.remainingSeconds(SystemClock.elapsedRealtime(),sleepDeadline));
    return sleepAfterTrack?new JSONObject().put("mode","track"):JSONObject.NULL;
  }
  private void fail(String message){error=message;playWhenReady=false;releasePlayer();dropForeground();emit(true);}
  private void shutdown(){pause();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
  @Override public void onDestroy(){
    persistSession();stopSampling();closing=true;instance=null;handler.removeCallbacksAndMessages(null);
    if(normalizer!=null)normalizer.close();
    if(player!=null)player.removeListener(events);if(equalizer!=null)equalizer.detach();
    if(session!=null){removeSession(session);session.release();session=null;}if(controller!=null){controller.close();controller=null;}
    ListeningStats.get(this).drain();snapshot="{}";queueSnapshot="[]";OndaWidgets.updateAll(this);super.onDestroy();
  }
}

