package android.content;
import java.nio.file.*;import java.util.*;
public class Context{
 public static final int MODE_PRIVATE=0;public final Path root;public final ContentResolver resolver;private final Map<String,SharedPreferences> preferences=new HashMap<>();
 public Context(Path p,ContentResolver r){root=p;resolver=r;}
 public Context getApplicationContext(){return this;}
 public ContentResolver getContentResolver(){return resolver;}
 public SharedPreferences getSharedPreferences(String name,int mode){return preferences.computeIfAbsent(name,k->new SharedPreferences(root.resolve(k+".properties")));}
}
