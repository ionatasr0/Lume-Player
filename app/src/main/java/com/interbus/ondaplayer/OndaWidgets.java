package com.interbus.ondaplayer;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.io.File;
import org.json.JSONObject;

/** RemoteViews for the launcher; transport goes directly to PlaybackService. */
final class OndaWidgets {
  static final String ACTION_PREFIX="com.interbus.ondaplayer.widget.";
  static final String EXTRA_OPEN_PLAYER="onda_open_player";
  private static String artworkKey="";
  private static Bitmap artwork;

  static PendingIntent openApp(Context context){
    Intent intent=new Intent(context,MainActivity.class).setAction(ACTION_PREFIX+"OPEN")
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_OPEN_PLAYER,true);
    return PendingIntent.getActivity(context,700,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  }
  private static PendingIntent transport(Context context,int id,String request,boolean available){
    if(!available)return openApp(context);
    Intent intent=PlaybackIntents.command(context,ACTION_PREFIX+request)
      .setData(Uri.parse("onda://widget/"+id+"/"+request));
    return PendingIntent.getForegroundService(context,id,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  }
  static void updateAll(Context context){
    AppWidgetManager manager=AppWidgetManager.getInstance(context);
    for(int id:manager.getAppWidgetIds(new ComponentName(context,OndaWidgetProvider.class)))update(context,manager,id,false);
    for(int id:manager.getAppWidgetIds(new ComponentName(context,OndaCompactWidgetProvider.class)))update(context,manager,id,true);
    // Configurações 2.0: pequeno, avançado (próximas faixas) e playlists/pastas.
    for(int id:manager.getAppWidgetIds(new ComponentName(context,OndaSmallWidgetProvider.class)))update(context,manager,id,"small");
    for(int id:manager.getAppWidgetIds(new ComponentName(context,OndaQueueWidgetProvider.class)))update(context,manager,id,"queue");
    for(int id:manager.getAppWidgetIds(new ComponentName(context,OndaShelfWidgetProvider.class)))OndaWidgetStyle.updateShelf(context,manager,id);
  }
  static void update(Context context,AppWidgetManager manager,int id,boolean compactProvider){update(context,manager,id,compactProvider?"compact":"large");}
  static void update(Context context,AppWidgetManager manager,int id,String kind){
    NativeSessionStore.State state=NativeSessionStore.read(context);
    boolean active=state.playing||state.buffering,available=NativeSessionStore.available(context,state.track)||active;
    Bundle options=manager.getAppWidgetOptions(id);
    boolean small="small".equals(kind),queue="queue".equals(kind);
    boolean compact=!small&&!queue&&WidgetPlaybackPolicy.compact("compact".equals(kind),options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0));
    int width=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300);
    RemoteViews views=new RemoteViews(context.getPackageName(),small?R.layout.widget_onda_small:queue?R.layout.widget_onda_queue:compact?R.layout.widget_onda_compact:R.layout.widget_onda_large);
    boolean light=OndaWidgetStyle.light(context,state.light);
    TrackInfo info=state.track!=null?TrackInfo.from(state.track):null;
    String title=info!=null?info.titleOr("Sua música"):"Seu próximo play";
    String artist=info!=null?info.artistOr(""):"Toque para escolher suas músicas";
    String status=state.buffering?"PREPARANDO":state.playing?"TOCANDO AGORA":"PAUSADO";
    if(!state.error.isEmpty()){status="ABRA O ONDA";artist=state.error;}
    if(!available){status="ONDA PLAYER";artist=state.track!=null&&state.track.optBoolean("video")?"Abra o ONDA para assistir":"Abra o ONDA e escolha uma música";}
    views.setTextViewText(R.id.widget_title,title);views.setTextViewText(R.id.widget_artist,artist);views.setTextViewText(R.id.widget_status,status);
    // 0.200.22: identidade neutra (cinza); o verde fica na marca.
    views.setTextColor(R.id.widget_title,light?0xff111111:0xfff2f2f2);views.setTextColor(R.id.widget_artist,light?0xff666666:0xffa3a3a3);
    views.setTextColor(R.id.widget_status,light?0xff436525:0xffd0e89d); // a marca continua verde
    views.setImageViewResource(R.id.widget_previous,light?R.drawable.widget_previous_light:R.drawable.widget_previous_dark);
    views.setImageViewResource(R.id.widget_next,light?R.drawable.widget_next_light:R.drawable.widget_next_dark);
    views.setImageViewResource(R.id.widget_play,active?R.drawable.widget_pause:R.drawable.widget_play);
    views.setContentDescription(R.id.widget_play,available?(active?"Pausar música":"Reproduzir música"):"Abrir o Onda Player");
    views.setContentDescription(R.id.widget_cover,"Abrir o player completo");
    views.setProgressBar(R.id.widget_progress,1000,WidgetPlaybackPolicy.progress(state.position,state.duration),false);
    views.setViewVisibility(R.id.widget_cover,compact&&width<285?View.GONE:View.VISIBLE);
    Bitmap cover=cover(context,state.track!=null?state.track.optString("id"):"");
    OndaWidgetStyle.background(context,views,light,state.amoled,cover);
    if(queue)OndaWidgetStyle.upNext(views,state.track,state.queue,light);
    if(cover!=null)views.setImageViewBitmap(R.id.widget_cover,cover);else views.setImageViewResource(R.id.widget_cover,R.drawable.ic_launcher);
    PendingIntent open=openApp(context);
    for(int target:new int[]{R.id.widget_root,R.id.widget_cover,R.id.widget_information})views.setOnClickPendingIntent(target,open);
    views.setOnClickPendingIntent(R.id.widget_previous,transport(context,id,"previous",available));
    views.setOnClickPendingIntent(R.id.widget_play,transport(context,id,"toggle",available));
    views.setOnClickPendingIntent(R.id.widget_next,transport(context,id,"next",available));
    try{manager.updateAppWidget(id,views);}catch(IllegalArgumentException ignored){}
  }
  private static Bitmap cover(Context context,String id){
    File file=MainActivity.validId(id)?MainActivity.artFile(context,id):null;
    String key=id+":"+(file!=null?file.lastModified():0);
    if(key.equals(artworkKey)&&artwork!=null)return artwork;
    artworkKey=key;artwork=null;
    // Songs linked to the device (MediaStore, folders) and Pastas › No aparelho have no copied art file: their
    // cover comes from the file itself, the same way the app reads it. Before this the widget showed no cover.
    if(file==null||!file.isFile()){artwork=linkedCover(context,id);return artwork;}
    BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),options);
    options.inSampleSize=1;while(options.outWidth/options.inSampleSize>160||options.outHeight/options.inSampleSize>160)options.inSampleSize*=2;
    options.inJustDecodeBounds=false;artwork=BitmapFactory.decodeFile(file.getAbsolutePath(),options);return artwork;
  }
  private static Bitmap linkedCover(Context context,String id){
    if(!MainActivity.validId(id))return null;
    try{
      JSONObject record=NativeMusicFiles.record(context,id);
      Uri source=ExternalOpen.uri(id);if(source==null&&record!=null)source=NativeMusicFiles.checkedUri(context,record);
      if(source==null)return null;
      String revision=record==null?"":record.optLong("fileSize")+"|"+record.optLong("lastModified");
      byte[] bytes=AudioArt.thumb(context,source,160,revision);
      return bytes==null?null:BitmapFactory.decodeByteArray(bytes,0,bytes.length);
    }catch(RuntimeException e){return null;}
  }
}
