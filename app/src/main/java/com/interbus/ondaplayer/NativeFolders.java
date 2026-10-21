package com.interbus.ondaplayer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 0.200 — Pastas na Biblioteca. Músicas achadas pelo MediaStore antes desta versão não guardavam a pasta;
 * aqui o Onda pergunta ao Android (só leitura) em que pasta cada uma está.
 */
final class NativeFolders {
  private NativeFolders(){}
  /** "/storage/emulated/0/Music/Rock/x.mp3" → ["Music","Rock"]; cartão SD: "/storage/1234-ABCD/…". */
  static JSONObject fromAbsolute(String path){
    if(path==null)return null;
    java.util.regex.Matcher m=java.util.regex.Pattern.compile("^/storage/(emulated/\\d+|[^/]+)/(.*)$").matcher(path);
    if(!m.matches())return null;
    String[] all=m.group(2).split("/");JSONArray parts=new JSONArray();
    for(int i=0;i<all.length-1;i++)if(!all[i].trim().isEmpty())parts.put(all[i].trim());
    try{return new JSONObject().put("storage",m.group(1).startsWith("emulated")?"Armazenamento interno":"Cartão SD").put("parts",parts);}catch(Exception e){return null;}
  }
  static JSONObject fromRelative(String relative,String volume){
    if(relative==null)return null;JSONArray parts=new JSONArray();
    for(String part:relative.split("/"))if(!part.trim().isEmpty())parts.put(part.trim());
    try{return new JSONObject().put("storage",volume==null||MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume)?"Armazenamento interno":"Cartão SD").put("parts",parts);}catch(Exception e){return null;}
  }
  @SuppressWarnings("deprecation")
  static JSONObject resolve(Context context,JSONArray ids){
    JSONObject result=new JSONObject();
    for(int i=0;i<ids.length()&&i<5000;i++){
      String id=ids.optString(i);if(!MainActivity.validId(id))continue;
      Uri uri=NativeMusicFiles.uri(context,id);if(uri==null||!"media".equals(uri.getAuthority()))continue;
      boolean modern=Build.VERSION.SDK_INT>=29;
      String[] columns=modern?new String[]{MediaStore.MediaColumns.RELATIVE_PATH,MediaStore.MediaColumns.VOLUME_NAME}:new String[]{MediaStore.MediaColumns.DATA};
      try(Cursor c=context.getContentResolver().query(uri,columns,null,null,null)){
        if(c==null||!c.moveToFirst())continue;
        JSONObject folder=modern?fromRelative(c.getString(0),c.getString(1)):fromAbsolute(c.getString(0));
        if(folder!=null)result.put(id,folder);
      }catch(Exception ignored){}
    }
    return result;
  }
}
