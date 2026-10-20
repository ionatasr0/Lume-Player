package com.interbus.ondaplayer;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Owns playback and queue independently of the Activity/WebView lifecycle. */
public final class PlaybackService extends Service {
  static volatile PlaybackService instance;
  static volatile String snapshot="{}";
  static volatile String queueSnapshot="[]";
  private static final int NOTIFICATION=8;
  private final Handler handler=new Handler(Looper.getMainLooper());
  private MediaPlayer player;
  private NativeEqualizer equalizer;
  private MediaSession session;
  private AudioManager audioManager;
  private AudioFocusRequest focus;
  private JSONArray queue=new JSONArray();
  private JSONObject current;
  private String repeat="off";
  private boolean prepared,playWhenReady,foreground,resumeAfterFocus,hasFocus;
  private float volume=.75f;
  private boolean muted,duck,restoreSeekPending,countedListen;
  private long lastWidgetSync=-1,resumePosition,loadingPosition;
  private String resumeTrackId="";
  private String legacySourceId="";
  // Sua Onda: contagem do tempo realmente ouvido (ver ListenPolicy).
  private long listenPosition,listenHeard,listenPending;
  private boolean listenWasPlaying,listenCounted;
  private JSONObject listenTrack;
  boolean usesLegacySource(String id){return id.equals(legacySourceId)&&player!=null;}
  private String error="";
  private Bitmap cover;
  // 0.14.2.1: Aleatório e Favoritar pela notificação; Temporizador.
  static final String ACTION_SHUFFLE="onda.shuffle",ACTION_FAVORITE="onda.favorite";
  /** Temporizador pedido antes de o serviço existir (app aberto, nada tocando ainda). */
  static volatile long pendingSleepDeadline;
  static volatile boolean pendingSleepAfterTrack;
  private boolean shuffle;
  private final ArrayList<String> order=new ArrayList<>();
  private long sleepDeadline;
  private boolean sleepAfterTrack;
  private float sleepGain=1f;
  private final Runnable sleeper=new Runnable(){@Override public void run(){checkSleep();}};
  private final BroadcastReceiver noisy=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){pause();}};
  private final Runnable ticker=new Runnable(){@Override public void run(){sampleListening();emit(false);if(isPlaying())handler.postDelayed(this,500);}};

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
    audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
    AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes).setOnAudioFocusChangeListener(change->{
      if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){duck=true;applyVolume();}
      else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){boolean resume=isPlaying()||playWhenReady;pause(false);resumeAfterFocus=resume;}
      else if(change==AudioManager.AUDIOFOCUS_LOSS){pause();resumeAfterFocus=false;}
      else if(change==AudioManager.AUDIOFOCUS_GAIN){duck=false;hasFocus=true;applyVolume();if(resumeAfterFocus){resumeAfterFocus=false;play();}}
    },handler).build();
    session=new MediaSession(this,"Onda Player");
    session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
    session.setSessionActivity(openApp());
    session.setCallback(new MediaSession.Callback(){
      @Override public void onPlay(){play();}
      @Override public void onPause(){pause();}
      @Override public void onStop(){shutdown();}
      @Override public void onSkipToNext(){advance(1,false);}
      @Override public void onSkipToPrevious(){previous();}
      @Override public void onSeekTo(long position){seek(position);}
      @Override public void onFastForward(){seek(position()+10000);}
      @Override public void onRewind(){seek(position()-10000);}
      @Override public void onCustomAction(String action,Bundle extras){
        if(ACTION_SHUFFLE.equals(action))toggleShuffle();
        else if(ACTION_FAVORITE.equals(action))toggleFavorite();
      }
    },handler);
    session.setActive(true);
    if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    if(pendingSleepDeadline>0||pendingSleepAfterTrack){
      sleepDeadline=pendingSleepDeadline;sleepAfterTrack=pendingSleepAfterTrack;pendingSleepDeadline=0;pendingSleepAfterTrack=false;
      if(sleepDeadline>0)handler.postDelayed(sleeper,1000);
    }
  }

  @Override public int onStartCommand(Intent intent,int flags,int id){
    if(intent==null){stopSelf();return START_NOT_STICKY;}
    try {
      JSONObject command=intent.hasExtra("payload")?new JSONObject(intent.getStringExtra("payload")):new JSONObject().put("action",intent.getAction());
      // Android requires foreground status before background audio focus is requested.
      if("play".equals(command.optString("action")))ensureForeground();
      if(intent.getAction()!=null&&intent.getAction().startsWith(OndaWidgets.ACTION_PREFIX)){
        handleWidget(intent.getAction().substring(OndaWidgets.ACTION_PREFIX.length()));
      }else handle(command);
    }catch(Exception e){fail("Não foi possível iniciar a reprodução.");}
    return START_NOT_STICKY;
  }

  void handle(JSONObject data){
    String action=data.optString("action");
    switch(action){
      case "queue": setQueue(data);break;
      case "video":
        JSONObject video=data.optJSONObject("track");
        if(video!=null&&video.optBoolean("video")){pause();releasePlayer();current=video;setQueue(data);finishVideoSelection();}
        break;
      case "metadata": editMetadata(data.optJSONObject("track"));break;
      case "equalizer":equalizer.configure(data.optJSONObject("settings"));applyVolume();break;
      case "play":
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
    }
  }

  private void setQueue(JSONObject data){
    JSONArray incoming=data.optJSONArray("queue");if(incoming!=null){queue=incoming;queueSnapshot=incoming.toString();}
    if(data.has("repeat"))repeat=data.optString("repeat","off");
    if(data.has("shuffle"))shuffle=data.optBoolean("shuffle");
    JSONArray incomingOrder=data.optJSONArray("order");
    if(incomingOrder!=null){order.clear();for(int i=0;i<incomingOrder.length();i++)order.add(incomingOrder.optString(i));}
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
      queueSnapshot=queue.toString();updateMetadata();emit(true);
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
    boolean available=current!=null&&!current.optBoolean("video")&&(player!=null||NativeSessionStore.available(this,current));
    String action=WidgetPlaybackPolicy.action(request,isPlaying(),playWhenReady,available);
    if("play".equals(action))play();
    else if("pause".equals(action))pause();
    else if("next".equals(action)){resumeTrackId="";resumePosition=0;advance(1,false);}
    else if("previous".equals(action)){
      if(player==null&&position()>3000){resumePosition=0;play();}
      else {resumeTrackId="";resumePosition=0;previous();}
    }
    else {dropForeground();OndaWidgets.updateAll(this);if(current==null)stopSelf();}
    if(!isPlaying()&&!playWhenReady)dropForeground();
  }
  private void persistSession(){
    long at=position();
    if(player==null&&resumeTrackId.equals(current!=null?current.optString("id"):""))at=resumePosition;
    NativeSessionStore.save(this,current,queue,repeat,at,duration(),volume,muted);
  }
  private void syncWidgets(boolean force){
    long now=SystemClock.elapsedRealtime();if(!WidgetPlaybackPolicy.updateDue(force,now,lastWidgetSync))return;
    lastWidgetSync=now;persistSession();OndaWidgets.updateAll(this);
  }
  private void releasePlayer(){
    stopSampling();
    prepared=false;restoreSeekPending=false;countedListen=false;loadingPosition=0;handler.removeCallbacks(ticker);
    if(equalizer!=null)equalizer.detach();
    if(player!=null){player.setOnCompletionListener(null);player.release();player=null;}
    String retired=legacySourceId;legacySourceId="";
    if(!retired.isEmpty())NativeMusicFiles.cleanupCommitted(this,retired);
  }
  private void load(JSONObject track,boolean autoplay){
    releasePlayer();current=track;error="";playWhenReady=autoplay;startListening(track);
    String id=track.optString("id");
    final long bookmarked=id.equals(resumeTrackId)?resumePosition:0;resumeTrackId="";resumePosition=0;loadingPosition=bookmarked;
    if(!MainActivity.validId(id)){fail("Arquivo inválido.");return;}
    if(track.optBoolean("video")){finishVideoSelection();return;}
    try{
      player=new MediaPlayer();player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
      player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
      if(track.optBoolean("demo")){
        String asset=track.optString("asset");
        if(!asset.matches("audio/(orbita|horizonte|mare)\\.mp3"))throw new IOException("Invalid asset");
        try(android.content.res.AssetFileDescriptor fd=getAssets().openFd("www/"+asset)){player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());}
      }else if(NativeMusicFiles.referenced(this,id)){
        android.net.Uri source=NativeMusicFiles.uri(this,id);
        if(source!=null)player.setDataSource(this,source);
        else if(NativeMusicFiles.legacyFallback(this,id)){player.setDataSource(MainActivity.musicFile(this,id).getAbsolutePath());legacySourceId=id;}
        else if(OndaVault.file(this,id)!=null)player.setDataSource(OndaVault.file(this,id).getAbsolutePath()); // Original indisponível: toca a cópia do Onda Vault.
        else{fail("Esta música está sem acesso. Use Identificar músicas para conferir a permissão e localizar o arquivo novamente.");return;}
      }else if(!MainActivity.musicFile(this,id).isFile()&&OndaVault.file(this,id)!=null){player.setDataSource(OndaVault.file(this,id).getAbsolutePath());}
      else{player.setDataSource(MainActivity.musicFile(this,id).getAbsolutePath());legacySourceId=id;}
      cover=BitmapFactory.decodeFile(MainActivity.artFile(this,id).getAbsolutePath());
      if(cover==null)cover=BitmapFactory.decodeResource(getResources(),R.drawable.ic_launcher);
      player.setOnPreparedListener(p->{
        prepared=true;equalizer.attach(p.getAudioSessionId());applyVolume();updateMetadata();
        long target=WidgetPlaybackPolicy.resumePosition(bookmarked,duration());loadingPosition=target;
        if(target>0){restoreSeekPending=true;p.seekTo(target,MediaPlayer.SEEK_CLOSEST);emit(true);}
        else if(playWhenReady)play();else emit(true);
      });
      player.setOnCompletionListener(p->{if(listenWasPlaying){long end=duration();if(end>listenPosition&&end-listenPosition<=ListenPolicy.MAX_STEP_MS){listenHeard+=end-listenPosition;listenPending+=end-listenPosition;}listenPosition=end;}
        if(!listenCounted&&ListenPolicy.validPlay(listenHeard,duration())){listenCounted=true;flushListening(true);}else flushListening(false);
        listenWasPlaying=false;
        if(sleepAfterTrack){finishTrackForSleep();return;}
        advance(1,true);});
      player.setOnErrorListener((p,what,extra)->{fail("O Android não conseguiu reproduzir este arquivo. Tente outra faixa.");return true;});
      player.setOnSeekCompleteListener(p->{if(restoreSeekPending){restoreSeekPending=false;loadingPosition=0;if(playWhenReady)play();}emit(true);});
      player.prepareAsync();emit(true);
    }catch(Exception e){fail("Não foi possível abrir esta música. Importe o arquivo novamente.");}
  }

  private void finishVideoSelection(){
    playWhenReady=false;cover=null;equalizer.selectVideo();dropForeground();session.setActive(false);updateMetadata();
    getSystemService(NotificationManager.class).cancel(NOTIFICATION);emit(false);syncWidgets(true);
  }
  private void ensureForeground(){
    if(foreground)return;
    startForeground(NOTIFICATION,notification());foreground=true;
  }
  private void play(){
    if(current==null){shutdown();return;}
    if(current.optBoolean("video")){emit(true);return;}
    try{
      ensureForeground();
      if(player==null){load(current,true);return;}
      playWhenReady=true;
      if(!prepared||restoreSeekPending)return;
      if(!hasFocus){
        hasFocus=audioManager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if(!hasFocus){playWhenReady=false;dropForeground();emit(true);return;}
      }
      resumeAfterFocus=false;applyVolume();player.start();session.setActive(true);
      listenPosition=position();listenWasPlaying=true;
      final MediaPlayer heardPlayer=player;final String heardId=current.optString("id");
      if(!countedListen)handler.postDelayed(()->{if(player==heardPlayer&&isPlaying()&&!countedListen&&current!=null&&heardId.equals(current.optString("id"))){countedListen=true;NativeSessionStore.recordListening(PlaybackService.this,heardId);}},1000);
      handler.removeCallbacks(ticker);handler.post(ticker);emit(true);
    }catch(Exception e){fail("Não foi possível retomar esta música.");}
  }
  private void pause(){
    pause(true);
  }
  private void pause(boolean abandonFocus){
    playWhenReady=false;resumeAfterFocus=false;
    stopSampling();
    if(isPlaying())player.pause();
    handler.removeCallbacks(ticker);
    if(hasFocus&&abandonFocus){audioManager.abandonAudioFocusRequest(focus);hasFocus=false;}
    if(abandonFocus)dropForeground();emit(true);
  }
  private void dropForeground(){if(foreground){stopForeground(STOP_FOREGROUND_DETACH);foreground=false;}}
  private void seek(long target){
    if(!prepared||player==null)return;
    long bounded=Math.max(0,Math.min(duration(),target));if(restoreSeekPending)loadingPosition=bounded;
    sampleListening();
    if(bounded==0&&listenTrack!=null&&listenHeard>0)startListening(current); // voltou ao início: nova execução
    player.seekTo(bounded,MediaPlayer.SEEK_CLOSEST);listenPosition=bounded;emit(true);
  }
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
    NativeModeStore.shuffle(this,shuffle,order);persistSession();emit(true);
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
    applyVolume();emit(true);
  }
  private void clearSleep(){handler.removeCallbacks(sleeper);sleepDeadline=0;sleepAfterTrack=false;sleepGain=1f;applyVolume();}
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
  private boolean isPlaying(){try{return prepared&&player!=null&&player.isPlaying();}catch(IllegalStateException e){return false;}}
  private long position(){try{if(prepared&&player!=null&&!restoreSeekPending)return player.getCurrentPosition();if(loadingPosition>0)return loadingPosition;return player==null&&current!=null&&resumeTrackId.equals(current.optString("id"))?resumePosition:0;}catch(IllegalStateException e){return 0;}}
  private long duration(){try{return prepared&&player!=null?player.getDuration():current!=null?(long)(current.optDouble("duration",0)*1000):0;}catch(IllegalStateException e){return 0;}}
  private void applyVolume(){if(player!=null){float gain=muted?0:volume*(duck?.2f:1f)*sleepGain*equalizer.volumeScale();try{player.setVolume(gain,gain);}catch(IllegalStateException ignored){}}}
  private void updateMetadata(){
    if(current==null)return;
    MediaMetadata.Builder metadata=new MediaMetadata.Builder()
      .putString(MediaMetadata.METADATA_KEY_TITLE,current.optString("title","Onda Player"))
      .putString(MediaMetadata.METADATA_KEY_ARTIST,current.optString("artist"))
      .putString(MediaMetadata.METADATA_KEY_ALBUM,current.optString("album"))
      .putString(MediaMetadata.METADATA_KEY_MEDIA_ID,current.optString("id"))
      .putLong(MediaMetadata.METADATA_KEY_DURATION,duration());
    if(cover!=null){metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,cover);metadata.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON,cover);}
    session.setMetadata(metadata.build());
  }
  private PendingIntent openApp(){return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
  private PendingIntent action(String action,int code){return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).setAction(action),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
  private Notification notification(){
    boolean playing=isPlaying()||playWhenReady;
    Notification.Builder n=new Notification.Builder(this,"onda_playback")
      .setSmallIcon(R.drawable.ic_wave).setColor(0xffd0e89d).setContentTitle(current!=null?current.optString("title"):"Onda Player")
      .setContentText(current!=null?current.optString("artist"):"Preparando seu som…")
      .setContentIntent(openApp()).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true)
      .setCategory(Notification.CATEGORY_TRANSPORT).setShowWhen(false).setOngoing(playing)
      .setDeleteIntent(action("stop",4))
      // Android 8–12: Aleatório | Anterior | Play | Próxima | Favoritar (compacto: os três do meio).
      .addAction(new Notification.Action.Builder(shuffle?R.drawable.ic_notify_shuffle_on:R.drawable.ic_notify_shuffle,shuffle?"Desativar aleatório":"Ativar aleatório",action("shuffle_toggle",5)).build())
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Anterior",action("previous",1)).build())
      .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pausar":"Reproduzir",action(playing?"pause":"play",2)).build())
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Próxima",action("next",3)).build())
      .addAction(new Notification.Action.Builder(favorite()?R.drawable.ic_notify_favorite_on:R.drawable.ic_notify_favorite,favorite()?"Remover das favoritas":"Favoritar",action("favorite_toggle",6)).build());
    if(session!=null)n.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(1,2,3));
    if(cover!=null)n.setLargeIcon(cover);
    return n.build();
  }
  private void emit(boolean notify){
    if(session==null)return;
    boolean playing=isPlaying();
    int state=!error.isEmpty()?PlaybackState.STATE_ERROR:playing?PlaybackState.STATE_PLAYING:playWhenReady?PlaybackState.STATE_BUFFERING:PlaybackState.STATE_PAUSED;
    PlaybackState.Builder playback=new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP|PlaybackState.ACTION_FAST_FORWARD|PlaybackState.ACTION_REWIND).setState(state,position(),playing?1f:0f);
    if(!error.isEmpty())playback.setErrorMessage(error);
    // Android 13+: os dois botões extras do player de mídia do sistema vêm destas ações personalizadas.
    if(current!=null&&!current.optBoolean("video")){
      playback.addCustomAction(new PlaybackState.CustomAction.Builder(ACTION_SHUFFLE,shuffle?"Desativar aleatório":"Ativar aleatório",shuffle?R.drawable.ic_notify_shuffle_on:R.drawable.ic_notify_shuffle).build());
      playback.addCustomAction(new PlaybackState.CustomAction.Builder(ACTION_FAVORITE,favorite()?"Remover das favoritas":"Favoritar",favorite()?R.drawable.ic_notify_favorite_on:R.drawable.ic_notify_favorite).build());
    }
    session.setPlaybackState(playback.build());
    try{
      snapshot=new JSONObject().put("id",current!=null?current.optString("id"):"").put("playing",playing).put("buffering",playWhenReady&&(!prepared||restoreSeekPending))
        .put("position",position()/1000.0).put("duration",duration()/1000.0).put("volume",volume).put("muted",muted)
        .put("video",current!=null&&current.optBoolean("video")).put("error",error).put("repeat",repeat)
        .put("shuffle",shuffle).put("favorite",favorite()).put("modesChanged",NativeModeStore.pending(this)).put("sleep",sleepState()).toString();
      MainActivity.publishState(snapshot);
    }catch(JSONException ignored){}
    if(notify&&current!=null)getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
    syncWidgets(notify);
  }
  private boolean favorite(){return current!=null&&current.optBoolean("favorite");}
  private Object sleepState() throws JSONException{
    if(sleepDeadline>0)return new JSONObject().put("mode","time").put("remaining",PlayerModesPolicy.remainingSeconds(SystemClock.elapsedRealtime(),sleepDeadline));
    if(sleepAfterTrack)return new JSONObject().put("mode","track");
    return JSONObject.NULL;
  }
  private void fail(String message){error=message;playWhenReady=false;releasePlayer();if(hasFocus){audioManager.abandonAudioFocusRequest(focus);hasFocus=false;}dropForeground();emit(true);}
  private void shutdown(){pause();stopForeground(STOP_FOREGROUND_REMOVE);getSystemService(NotificationManager.class).cancel(NOTIFICATION);stopSelf();}
  @Override public IBinder onBind(Intent intent){return null;}
  @Override public void onDestroy(){
    persistSession();instance=null;handler.removeCallbacksAndMessages(null);releasePlayer();ListeningStats.get(this).drain();
    if(audioManager!=null&&focus!=null)audioManager.abandonAudioFocusRequest(focus);
    try{unregisterReceiver(noisy);}catch(IllegalArgumentException ignored){}
    if(session!=null){session.setActive(false);session.release();session=null;}
    snapshot="{}";queueSnapshot="[]";OndaWidgets.updateAll(this);super.onDestroy();
  }
}
