package com.interbus.ondaplayer;
import android.net.Uri;import org.json.*;
/** Metadata decoding is a separate device test; this spy counts real engine cache misses. */
final class AndroidMusicDiscovery{
 int calls;Runnable hook;
 boolean readLibraryMetadata(JSONObject r,Uri uri){calls++;if(hook!=null)hook.run();if(r.optString("fileName").startsWith("corrupt"))return false;r.put("title",r.optString("fileName")).put("artist","Teste").put("album","Álbum").put("duration",200).put("format",r.optString("fileName").endsWith(".flac")?"FLAC":"MP3");return true;}
}
