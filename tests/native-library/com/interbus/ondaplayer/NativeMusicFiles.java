package com.interbus.ondaplayer;
import android.content.Context;import android.net.Uri;import android.provider.DocumentsContract;import org.json.*;import java.util.*;
/** Test registry; OS URI grants are deliberately not represented as device validation. */
final class NativeMusicFiles{
 static final Set<Uri> grants=new HashSet<>(),known=new HashSet<>();static final Map<String,JSONObject> records=new HashMap<>();
 static List<Uri> knownTrees(Context c){return new ArrayList<>(known);}
 static boolean hasTreePermission(Context c,Uri u){return grants.contains(u);}
 static boolean belongsToTree(Context c,Uri tree,Uri uri){String root=DocumentsContract.getTreeDocumentId(tree),id=DocumentsContract.getDocumentId(uri);return root.equals(id)||id.startsWith(root+"/");}
 static String documentIdentity(JSONObject source){if(source==null)return null;try{Uri u=Uri.parse(source.optString("uri"));return LibraryScanPolicy.identity(u.getAuthority(),DocumentsContract.getDocumentId(u));}catch(Exception e){return null;}}
 static JSONObject record(Context c,String id){return records.get(id);}
 static boolean register(Context c,JSONObject r){records.put(r.optString("id"),new JSONObject(r.toString()));return true;}
 static Map<String,List<JSONObject>> knownByHash(Context c){Map<String,List<JSONObject>> map=new HashMap<>();for(JSONObject r:records.values())map.computeIfAbsent(r.optString("contentHash"),k->new ArrayList<>()).add(r);return map;}
}
