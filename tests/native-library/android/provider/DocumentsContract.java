package android.provider;
import android.net.Uri;
public final class DocumentsContract{
 public static final class Document{
  public static final String COLUMN_DOCUMENT_ID="document_id",COLUMN_DISPLAY_NAME="_display_name",COLUMN_MIME_TYPE="mime_type",COLUMN_SIZE="_size",COLUMN_LAST_MODIFIED="last_modified",COLUMN_FLAGS="flags",MIME_TYPE_DIR="vnd.android.document/directory";
  public static final int FLAG_VIRTUAL_DOCUMENT=512;
 }
 public static String getTreeDocumentId(Uri u){return Uri.decode(u.toString().split("/tree/",2)[1].split("/")[0]);}
 public static String getDocumentId(Uri u){return Uri.decode(u.toString().split("/document/",2)[1].split("/")[0]);}
 public static Uri buildDocumentUriUsingTree(Uri tree,String id){return Uri.parse("content://"+tree.getAuthority()+"/tree/"+Uri.encode(getTreeDocumentId(tree))+"/document/"+Uri.encode(id));}
 public static Uri buildChildDocumentsUriUsingTree(Uri tree,String id){return Uri.parse(buildDocumentUriUsingTree(tree,id)+"/children");}
}
