package android.database.sqlite;
import android.content.Context;
public abstract class SQLiteOpenHelper{
 private final Context context;private final String name;private SQLiteDatabase db;
 public SQLiteOpenHelper(Context c,String n,Object factory,int version){context=c;name=n;}
 public synchronized SQLiteDatabase getWritableDatabase(){if(db==null){java.nio.file.Path path=context.root.resolve(name);boolean create=!java.nio.file.Files.exists(path);db=new SQLiteDatabase(path.toString());if(create)onCreate(db);}return db;}
 public abstract void onCreate(SQLiteDatabase db);public abstract void onUpgrade(SQLiteDatabase db,int old,int current);
 public synchronized void close(){if(db!=null){db.close();db=null;}}
}
