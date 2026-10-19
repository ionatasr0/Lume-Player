package android.content;
import android.net.Uri;import android.database.Cursor;import java.io.*;
public abstract class ContentResolver{
 public abstract Cursor query(Uri u,String[] columns,String selection,String[] args,String order);
 public Cursor query(Uri u,String[] columns,String selection,String[] args,String order,android.os.CancellationSignal signal){signal.throwIfCanceled();return query(u,columns,selection,args,order);}
 public abstract InputStream openInputStream(Uri uri)throws IOException;
}
