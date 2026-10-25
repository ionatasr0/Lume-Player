package com.interbus.ondaplayer;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import android.content.UriPermission;
import org.json.*;
import java.util.*;
import java.io.File;

/** Read-only references. Removing an entry never deletes the original media. */
final class NativeMusicFiles {
  private static SharedPreferences prefs(Context c){return c.getSharedPreferences("onda_music_references",Context.MODE_PRIVATE);}
  static String permission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
  static boolean permitted(Context c){return c.checkSelfPermission(permission())==PackageManager.PERMISSION_GRANTED;}
  private static SharedPreferences folders(Context c){return c.getSharedPreferences("onda_music_folders",Context.MODE_PRIVATE);}
  /** Escopo da busca automática: "folders" (Music + Download e pastas escolhidas) ou "device" (todo o aparelho). */
  static boolean wholeDevice(Context c){return "device".equals(folders(c).getString("scope","folders"));}
  static boolean setScope(Context c,String scope){return folders(c).edit().putString("scope","device".equals(scope)?"device":"folders").commit();}
  static boolean validTree(Uri tree){
    try{
      if(!"content".equals(tree.getScheme())||tree.getAuthority()==null||!DocumentsContract.isTreeUri(tree))return false;
      String id=DocumentsContract.getTreeDocumentId(tree);
      if(id.isEmpty()||id.indexOf('\0')>=0)return false;
      if("com.android.externalstorage.documents".equals(tree.getAuthority())){
        String path=id.substring(id.indexOf(':')+1).toLowerCase(Locale.ROOT);
        if(path.equals("android/data")||path.startsWith("android/data/")||path.equals("android/obb")||path.startsWith("android/obb/"))return false;
        if(Build.VERSION.SDK_INT>=30&&(path.isEmpty()||path.equals("download")))return false;
      }
      return true;
    }catch(RuntimeException e){return false;}
  }
  static List<Uri> knownTrees(Context c){
    List<Uri> trees=new ArrayList<>();for(String tree:folders(c).getStringSet("trees",Collections.emptySet()))try{Uri uri=Uri.parse(tree);if(validTree(uri))trees.add(uri);}catch(Exception ignored){}return trees;
  }
  static boolean hasTreePermission(Context c,Uri tree){
    for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(grant.isReadPermission()&&grant.getUri().equals(tree))return true;
    return false;
  }
  static String documentIdentity(JSONObject source){
    if(source==null)return null;
    try{Uri uri=Uri.parse(source.optString("uri"));return LibraryScanPolicy.identity(uri.getAuthority(),DocumentsContract.getDocumentId(uri));}catch(Exception e){return null;}
  }
  static boolean belongsToTree(Context c,Uri tree,Uri uri){
    try{
      if(!Objects.equals(tree.getAuthority(),uri.getAuthority()))return false;
      String root=DocumentsContract.getTreeDocumentId(tree),id=DocumentsContract.getDocumentId(uri);
      if(!DocumentsContract.buildDocumentUriUsingTree(tree,id).equals(uri))return false;
      if(root.equals(id))return true;
      if("com.android.externalstorage.documents".equals(tree.getAuthority()))return id.startsWith(root.endsWith("/")||root.endsWith(":")?root:root+"/");
      Uri rootUri=DocumentsContract.buildDocumentUriUsingTree(tree,root);
      if(Build.VERSION.SDK_INT>=29)return DocumentsContract.isChildDocument(c.getContentResolver(),rootUri,uri);
      // Android 8–9: isChildDocument não é pública; findDocumentPath (API 26) dá o caminho desde a raiz da árvore.
      DocumentsContract.Path path=DocumentsContract.findDocumentPath(c.getContentResolver(),uri);
      List<String> ids=path!=null?path.getPath():null;
      return ids!=null&&!ids.isEmpty()&&ids.contains(root)&&id.equals(ids.get(ids.size()-1));
    }catch(Exception e){return false;}
  }
  static boolean rememberTree(Context c,Uri tree){
    if(!validTree(tree))return false;
    Set<String> trees=new LinkedHashSet<>(folders(c).getStringSet("trees",Collections.emptySet()));trees.add(tree.toString());
    return folders(c).edit().putStringSet("trees",trees).commit();
  }
  static List<Uri> readableTrees(Context c){
    Set<String> known=folders(c).getStringSet("trees",Collections.emptySet());List<Uri> result=new ArrayList<>();
    for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(grant.isReadPermission()&&known.contains(grant.getUri().toString())&&validTree(grant.getUri()))result.add(grant.getUri());
    return result;
  }
  static boolean rememberDocument(Context c,Uri uri){
    if(!"content".equals(uri.getScheme()))return false;
    Set<String> documents=new LinkedHashSet<>(folders(c).getStringSet("documents",Collections.emptySet()));documents.add(uri.toString());
    return folders(c).edit().putStringSet("documents",documents).commit();
  }
  private static Uri checkedIndividual(Context c,JSONObject record,JSONObject source){
    try{
      Uri uri=Uri.parse(source.optString("uri"));
      if(!"content".equals(uri.getScheme())||!folders(c).getStringSet("documents",Collections.emptySet()).contains(uri.toString()))return null;
      boolean read=false;for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(grant.isReadPermission()&&grant.getUri().equals(uri)){read=true;break;}
      if(!read)return null;
      try(Cursor cursor=c.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){
        if(cursor==null||!cursor.moveToFirst())return null;
        if(!cursor.isNull(0)&&record.optLong("fileSize")>0&&cursor.getLong(0)!=record.optLong("fileSize"))return null;
      }
      return uri;
    }catch(RuntimeException e){return null;}
  }
  private static Uri checkedDocument(Context c,JSONObject record,JSONObject source){
    try{
      Uri tree=Uri.parse(source.optString("treeUri")),uri=Uri.parse(source.optString("uri"));
      if(!readableTrees(c).contains(tree))return null;
      String treeId=DocumentsContract.getTreeDocumentId(tree),documentId=DocumentsContract.getDocumentId(uri);
      if(!belongsToTree(c,tree,uri))return null;
      try(Cursor cursor=c.getContentResolver().query(uri,new String[]{DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED},null,null,null)){
        if(cursor==null||!cursor.moveToFirst())return null;
        if(!cursor.isNull(0)&&cursor.getLong(0)!=record.optLong("fileSize"))return null;
        long last=cursor.isNull(1)?0:cursor.getLong(1);if(last>0&&record.optLong("lastModified")>0&&last!=record.optLong("lastModified"))return null;
        return uri;
      }
    }catch(RuntimeException e){return null;}
  }
  static String storeVersion(Context c,String volume){
    if(Build.VERSION.SDK_INT<29)return "";
    try{return Build.VERSION.SDK_INT>=30?MediaStore.getVersion(c,volume):MediaStore.getVersion(c);}catch(RuntimeException e){return "";}
  }
  static boolean referenced(Context c,String id){return MainActivity.validId(id)&&prefs(c).contains(id);}
  static boolean register(Context c,JSONObject record){String id=record.optString("id"),json=record.toString();return MainActivity.validId(id)&&(json.equals(prefs(c).getString(id,null))||prefs(c).edit().putString(id,json).commit());}
  /** 1.0.3: várias referências numa gravação só (register grava uma por vez, com commit cada). */
  static boolean registerAll(Context c,List<JSONObject> records){
    if(records.isEmpty())return true;
    SharedPreferences.Editor editor=prefs(c).edit();
    for(JSONObject record:records){String id=record.optString("id");if(!MainActivity.validId(id))return false;editor.putString(id,record.toString());}
    return editor.commit();
  }
  static void forget(Context c,String id){if(MainActivity.validId(id))prefs(c).edit().remove(id).apply();}
  static JSONObject record(Context c,String id){
    if(!MainActivity.validId(id))return null;
    try{return new JSONObject(prefs(c).getString(id,"{}"));}catch(JSONException e){return null;}
  }
  static boolean legacyFallback(Context c,String id){JSONObject record=record(c,id);return record!=null&&record.optBoolean("legacyVerified")&&MainActivity.musicFile(c,id).isFile();}
  static boolean commitLink(Context c,String id){
    JSONObject record=record(c,id);if(record==null||!record.optBoolean("legacyVerified")||checkedUri(c,record)==null)return false;
    try{record.put("linkCommitted",true);return register(c,record);}catch(JSONException e){return false;}
  }
  static void cleanupCommitted(Context c,String id){
    JSONObject record=record(c,id);if(record==null||!record.optBoolean("linkCommitted")||checkedUri(c,record)==null)return;
    File cached=MainActivity.musicFile(c,id);
    boolean inUse=PlaybackService.instance!=null&&PlaybackService.instance.usesLegacySource(id);
    if(cached.isFile()&&LegacyCopyPolicy.retire(record.optBoolean("legacyVerified"),record.optBoolean("linkCommitted"),true,inUse,cached.length(),cached.lastModified(),record.optLong("legacyFileSize",-1),record.optLong("legacyFileModified",-1)))cached.delete();
  }
  static List<JSONObject> knownRecords(Context c){
    List<JSONObject> result=new ArrayList<>();
    for(Object value:prefs(c).getAll().values())try{JSONObject r=new JSONObject(String.valueOf(value));if(MainActivity.validId(r.optString("id")))result.add(r);}catch(JSONException ignored){}
    return result;
  }
  static Map<String,List<JSONObject>> knownByHash(Context c){
    Map<String,List<JSONObject>> result=new HashMap<>();
    for(Object value:prefs(c).getAll().values())try{
      JSONObject record=new JSONObject(String.valueOf(value));String hash=record.optString("contentHash");
      if(!hash.isEmpty()){List<JSONObject> records=result.get(hash);if(records==null){records=new ArrayList<>();result.put(hash,records);}records.add(record);}
    }catch(JSONException ignored){}
    return result;
  }
  /** Repair only an already registered reference to the exact same bytes. No song is added. */
  static void refreshKnown(Context c,JSONObject candidate,Map<String,List<JSONObject>> known){
    List<JSONObject> records=known.get(candidate.optString("contentHash"));if(records==null)return;
    for(JSONObject old:records)try{
      if(checkedUri(c,old)!=null)continue;
      old.put("nativeSource",candidate.getJSONObject("nativeSource")).put("fileSize",candidate.optLong("fileSize")).put("lastModified",candidate.optLong("lastModified")).put("path",candidate.optString("path"));
      register(c,old);
    }catch(JSONException ignored){}
  }
  static Uri uri(Context c,String id){
    if(!MainActivity.validId(id))return null;
    try{return checkedUri(c,new JSONObject(prefs(c).getString(id,"{}")));}catch(JSONException e){return null;}
  }
  static Uri checkedUri(Context c,JSONObject record){
    JSONObject source=record.optJSONObject("nativeSource");if(source==null)return null;
    if("document".equals(source.optString("provider")))return checkedIndividual(c,record,source);
    if("document-tree".equals(source.optString("provider")))return checkedDocument(c,record,source);
    if(!"mediastore".equals(source.optString("provider"))||!permitted(c))return null;
    Uri uri=Uri.parse(source.optString("uri"));
    if(!"content".equals(uri.getScheme())||!"media".equals(uri.getAuthority())||uri.getPath()==null||!uri.getPath().matches("/[^/]+/audio/media/\\d+"))return null;
    String storedVersion=source.optString("mediaStoreVersion"),volume=source.optString("volume","external");
    if(!storedVersion.isEmpty()&&!storedVersion.equals(storeVersion(c,volume)))return null;
    String pathColumn=Build.VERSION.SDK_INT>=29?MediaStore.MediaColumns.RELATIVE_PATH:MediaStore.MediaColumns.DATA;
    try(Cursor cursor=c.getContentResolver().query(uri,new String[]{pathColumn,MediaStore.MediaColumns.SIZE,MediaStore.MediaColumns.DATE_MODIFIED},null,null,null)){
      if(cursor==null||!cursor.moveToFirst())return null;
      String path=cursor.getString(0);
      if(Build.VERSION.SDK_INT<29){path=MusicScanPolicy.relativePath(path,MusicStorage.roots(c),true);if(path==null)return null;}
      // Referências já cadastradas continuam válidas se o usuário voltar a usar só pastas escolhidas.
      if(!record.optBoolean("indexedAudio")&&!MusicScanPolicy.allowedPath(path)&&!MusicScanPolicy.devicePath(path))return null;
      if(cursor.getLong(1)!=record.optLong("fileSize"))return null;
      if(cursor.getLong(2)*1000!=record.optLong("lastModified"))return null;
      return uri;
    }catch(RuntimeException e){return null;}
  }
}
