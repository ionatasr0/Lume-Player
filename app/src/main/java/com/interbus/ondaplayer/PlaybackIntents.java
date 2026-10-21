package com.interbus.ondaplayer;

import android.content.Context;
import android.content.Intent;
import java.util.UUID;

/** The exported MediaSession binder accepts transport commands, not arbitrary
 * JSON intents. App/widget intents carry an installation-local capability. */
final class PlaybackIntents {
  private static final String EXTRA="onda.internal.capability";
  private static synchronized String token(Context context){
    android.content.SharedPreferences prefs=context.getSharedPreferences("onda_playback_transport",0);
    String token=prefs.getString("capability",null);if(token==null){token=UUID.randomUUID().toString();prefs.edit().putString("capability",token).commit();}return token;
  }
  static Intent command(Context context,String action){return new Intent(context,PlaybackService.class).setAction(action).putExtra(EXTRA,token(context));}
  static boolean trusted(Context context,Intent intent){return intent!=null&&token(context).equals(intent.getStringExtra(EXTRA));}
  private PlaybackIntents(){}
}
