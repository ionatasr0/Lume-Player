package com.interbus.ondaplayer;

import android.content.Context;
import android.net.Uri;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import java.io.*;
import java.util.*;
import org.json.*;

/** One owner, one Player, one looper. The service owns policy; this class owns the
 * timeline and audio resources. Future Labs engines must use a separate owner. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class OndaAudioController implements AutoCloseable {
  interface Resolver {MediaItem resolve(JSONObject track)throws Exception;}
  private final Player player;
  private final Resolver resolver;
  private boolean closed;

  private NativeSources nativeSources;
  /** Normalização de volume (0.14.2.3): um processador no caminho PCM deste único player. */
  final OndaLoudness loudness;
  final AudioLabBackend audioLab;
  OndaAudioController(Context context){this(context.getApplicationContext(),new NativeSources(context.getApplicationContext()),new OndaLoudness());}
  private OndaAudioController(Context context,NativeSources sources,OndaLoudness loudness){
    this(context,sources,loudness,new AudioLabBackend(DspConfigStore.read(context),()->PlaybackService.audioLabChanged()));
  }
  private OndaAudioController(Context context,NativeSources sources,OndaLoudness loudness,AudioLabBackend audioLab){
    this(context,sources,loudness,audioLab,new LoudnessRenderers(context,loudness,audioLab));
  }
  private OndaAudioController(Context context,NativeSources sources,OndaLoudness loudness,AudioLabBackend audioLab,LoudnessRenderers renderers){
    this(new ExoPlayer.Builder(context,renderers)
      .setMediaSourceFactory(sources.factory())
      .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
      .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build(),sources,loudness,audioLab);
    // Native session effects need PCM through AudioTrack rather than offload.
    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
      .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,true)
      .setAudioOffloadPreferences(new TrackSelectionParameters.AudioOffloadPreferences.Builder()
        .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build()).build());
    this.renderers=renderers;
  }
  OndaAudioController(Player player,Resolver resolver){this(player,resolver,new OndaLoudness());}
  OndaAudioController(Player player,Resolver resolver,OndaLoudness loudness){this(player,resolver,loudness,new AudioLabBackend(DspConfig.preset("flat",false),()->{}));}
  OndaAudioController(Player player,Resolver resolver,OndaLoudness loudness,AudioLabBackend audioLab){this.audioLab=audioLab;this.player=player;this.resolver=resolver;this.loudness=loudness;if(resolver instanceof NativeSources)nativeSources=(NativeSources)resolver;}
  /** Renderizadores padrão (sem vídeo) com o processador de normalização no AudioSink. */
  static final class LoudnessRenderers extends androidx.media3.exoplayer.DefaultRenderersFactory {
    private final OndaLoudness loudness;
    private final AudioLabBackend audioLab;
    LoudnessRenderers(Context context,OndaLoudness loudness,AudioLabBackend audioLab){super(context);this.loudness=loudness;this.audioLab=audioLab;}
    @Override protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(Context context,boolean enableFloatOutput,boolean enableAudioTrackPlaybackParams){
      // Caminho processado (o de sempre): PCM 16 bits com o processador do Onda e o Sonic (velocidade).
      androidx.media3.exoplayer.audio.AudioSink processed=new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context).setEnableFloatOutput(false) // Custom chain is on Media3 PCM16; internal DSP uses double.
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{new OndaDspAudioProcessor(loudness,audioLab)}).build();
      // Operação FLAC nativo: caminho fiel. Saída float, sem processador próprio: 24 bits chegam ao Android inteiros.
      androidx.media3.exoplayer.audio.AudioSink faithful=new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context).setEnableFloatOutput(true)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams).build();
      sink=new OndaAudioSink(processed,faithful,()->fidelity.faithful(loudness,audioLab));
      return sink;
    }
    final Fidelity fidelity=new Fidelity();
    volatile OndaAudioSink sink;
  }
  /** Ajustes que decidem o caminho do áudio, lidos na thread de reprodução (por isso voláteis). */
  static final class Fidelity {
    volatile boolean hiRes;
    volatile float speed=1f;
    String blocker(OndaLoudness loudness,AudioLabBackend lab){return HiResPolicy.blocker(hiRes,loudness.enabled(),lab.config().enabled,loudness.boost(),speed);}
    boolean faithful(OndaLoudness loudness,AudioLabBackend lab){return blocker(loudness,lab).isEmpty();}
  }
  private LoudnessRenderers renderers;
  Fidelity fidelity(){return renderers!=null?renderers.fidelity:null;}
  OndaAudioSink sink(){return renderers!=null?renderers.sink:null;}
  /**
   * Os ajustes mudaram e o caminho em uso não é mais o pedido: prepara a faixa atual de novo, na
   * mesma posição. Assim o decodificador volta a negociar float ou 16 bits. Uma pausa curta é esperada.
   */
  boolean reapplyAudioPath(){
    OndaAudioSink current=sink();
    if(closed||current==null||!current.needsReconfigure()||!(player instanceof ExoPlayer))return false;
    ExoPlayer exo=(ExoPlayer)player;
    if(exo.getPlaybackState()==Player.STATE_IDLE||exo.getMediaItemCount()==0)return false;
    int index=exo.getCurrentMediaItemIndex();long position=exo.getCurrentPosition();boolean play=exo.getPlayWhenReady();
    exo.stop();exo.prepare();exo.seekTo(index,Math.max(0,position));exo.setPlayWhenReady(play);
    return true;
  }
  Player player(){return player;}
  private void requireOpen(){if(closed)throw new IllegalStateException("Audio controller released");}
  int indexOf(String id){for(int i=0;i<player.getMediaItemCount();i++)if(id.equals(player.getMediaItemAt(i).mediaId))return i;return C.INDEX_UNSET;}

  /** Diff the timeline in place: moving/adding queue entries must not restart audio. */
  void synchronize(JSONArray queue,JSONObject current)throws Exception{
    requireOpen();List<JSONObject> desired=new ArrayList<>();Set<String> seen=new HashSet<>();
    for(int i=0;i<queue.length();i++){
      JSONObject track=queue.optJSONObject(i);if(track==null||track.optBoolean("video"))continue;
      String id=track.optString("id");if(MainActivity.validId(id)&&seen.add(id))desired.add(current!=null&&id.equals(current.optString("id"))?current:track);
    }
    if(current!=null&&!current.optBoolean("video")&&seen.add(current.optString("id")))desired.add(0,current);
    List<MediaItem> items=new ArrayList<>();
    for(JSONObject track:desired){
      try{items.add(resolver.resolve(track));}
      catch(Exception error){
        if(current!=null&&track.optString("id").equals(current.optString("id")))throw error;
        // Keep unavailable queue entries visible; report an error when reached.
        items.add(new MediaItem.Builder().setMediaId(track.optString("id")).setUri("onda-unavailable://"+track.optString("id"))
          .setMediaMetadata(metadata(track)).build());
      }
    }
    for(int i=0;i<items.size();i++){
      MediaItem wanted=items.get(i);int at=C.INDEX_UNSET;
      for(int j=i;j<player.getMediaItemCount();j++)if(wanted.mediaId.equals(player.getMediaItemAt(j).mediaId)){at=j;break;}
      if(at==C.INDEX_UNSET)player.addMediaItem(i,wanted);
      else{
        if(at!=i){
          MediaItem active=player.getCurrentMediaItem();
          // Move neighbours around the playing source rather than removing/reinserting it.
          if(active!=null&&wanted.mediaId.equals(active.mediaId))player.moveMediaItems(i,at,i+1);
          else player.moveMediaItem(at,i);
        }
        if(!wanted.equals(player.getMediaItemAt(i)))player.replaceMediaItem(i,wanted);
      }
    }
    if(player.getMediaItemCount()>items.size())player.removeMediaItems(items.size(),player.getMediaItemCount());
    if(resolver instanceof NativeSources){Set<String> ids=new HashSet<>();for(MediaItem item:items)ids.add(item.mediaId);((NativeSources)resolver).retain(ids);}
  }
  void select(String id,long position,boolean autoplay){
    requireOpen();int index=indexOf(id);if(index==C.INDEX_UNSET)throw new IllegalArgumentException("Track absent from native queue");
    player.seekTo(index,Math.max(0,position));if(player.getPlaybackState()==Player.STATE_IDLE)player.prepare();player.setPlayWhenReady(autoplay);
  }
  void repeat(String repeat){requireOpen();player.setRepeatMode("one".equals(repeat)?Player.REPEAT_MODE_ONE:"all".equals(repeat)?Player.REPEAT_MODE_ALL:Player.REPEAT_MODE_OFF);}
  void shuffle(boolean enabled){
    requireOpen();
    // The existing queue policy already shuffled its IDs. Do not shuffle twice.
    if(player instanceof ExoPlayer)((ExoPlayer)player).setShuffleOrder(new androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder(player.getMediaItemCount()));
    player.setShuffleModeEnabled(enabled);
  }
  void pauseAtEnd(boolean value){if(player instanceof ExoPlayer)((ExoPlayer)player).setPauseAtEndOfMediaItems(value);}
  void clear(){requireOpen();player.setPlayWhenReady(false);player.stop();player.clearMediaItems();if(nativeSources!=null)nativeSources.clear();}
  boolean referencesLegacy(Context context,String id){
    if(closed)return false;Uri legacy=Uri.fromFile(MainActivity.musicFile(context,id));
    if(nativeSources!=null){Uri opened=nativeSources.opened.get(id);return indexOf(id)!=C.INDEX_UNSET&&(opened==null||legacy.equals(opened));}
    for(int i=0;i<player.getMediaItemCount();i++){MediaItem item=player.getMediaItemAt(i);if(item.mediaId.equals(id)&&item.localConfiguration!=null&&legacy.equals(item.localConfiguration.uri))return true;}
    return false;
  }
  @Override public void close(){if(closed)return;closed=true;player.release();if(nativeSources!=null)nativeSources.clear();}

  static MediaMetadata metadata(JSONObject track){
    // Objetivo 2: os dados da música vêm do TrackInfo (Kotlin); mesmos padrões de antes.
    TrackInfo info=TrackInfo.from(track);
    return new MediaMetadata.Builder().setTitle(info.titleOr("Onda Player")).setArtist(info.artistOr(""))
      .setAlbumTitle(info.albumOr("")).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build();
  }
  /** Resolve permission/identity on ExoPlayer's loader, never query every document on the UI thread. */
  static final class NativeSources implements Resolver {
    private final Context context;
    private final java.util.concurrent.ConcurrentMap<String,JSONObject> tracks=new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.concurrent.ConcurrentMap<String,Uri> opened=new java.util.concurrent.ConcurrentHashMap<>();
    NativeSources(Context context){this.context=context.getApplicationContext();}
    androidx.media3.exoplayer.source.MediaSource.Factory factory(){
      return new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(new androidx.media3.datasource.ResolvingDataSource.Factory(
        new androidx.media3.datasource.DefaultDataSource.Factory(context),spec->{
          if(!"onda-track".equals(spec.uri.getScheme()))throw new IOException("Invalid internal audio source");
          String id=spec.uri.getLastPathSegment();JSONObject track=id!=null?tracks.get(id):null;
          if(track==null)throw new FileNotFoundException("Track no longer queued");
          Uri source=sourceUri(context,track);opened.put(id,source);return spec.withUri(source);
        }));
    }
    @Override public MediaItem resolve(JSONObject track)throws Exception{
      String id=track.optString("id");if(!MainActivity.validId(id)||track.optBoolean("video"))throw new IOException("Invalid audio track");
      tracks.put(id,new JSONObject(track.toString()));
      MediaMetadata.Builder meta=metadata(track).buildUpon();File art=MainActivity.artFile(context,id);
      if(art.isFile())meta.setArtworkUri(Uri.fromFile(art));
      return new MediaItem.Builder().setMediaId(id).setUri("onda-track:///"+id).setMediaMetadata(meta.build()).build();
    }
    void retain(Set<String> ids){for(String id:new HashSet<>(tracks.keySet()))if(!ids.contains(id))ExternalOpen.release(id);tracks.keySet().retainAll(ids);opened.keySet().retainAll(ids);}
    void clear(){tracks.clear();opened.clear();}
  }
  static Uri sourceUri(Context context,JSONObject track)throws IOException{

    String id=track.optString("id");if(!MainActivity.validId(id)||track.optBoolean("video"))throw new IOException("Invalid audio track");
    Uri uri=ExternalOpen.uri(id); // 0.14.15.2: "Abrir com Onda"
    if(uri!=null)return uri;
    if(track.optBoolean("demo")){
      String asset=track.optString("asset");if(!asset.matches("audio/(orbita|horizonte|mare)\\.mp3"))throw new IOException("Invalid asset");
      uri=Uri.parse("asset:///www/"+asset);
    }else if(NativeMusicFiles.referenced(context,id)){
      uri=NativeMusicFiles.uri(context,id);
      if(uri==null){
        File fallback=NativeMusicFiles.legacyFallback(context,id)?MainActivity.musicFile(context,id):OndaVault.file(context,id);
        if(fallback==null||!fallback.isFile())throw new FileNotFoundException("Original unavailable");uri=Uri.fromFile(fallback);
      }
    }else{
      File file=MainActivity.musicFile(context,id);if(!file.isFile())file=OndaVault.file(context,id);
      if(file==null||!file.isFile())throw new FileNotFoundException("Original unavailable");uri=Uri.fromFile(file);
    }
    return uri;
  }
}

