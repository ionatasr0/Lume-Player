package android.content;
import java.util.*;import java.nio.file.*;
public class SharedPreferences{
 private final Path file;private final Properties data=new Properties();
 public SharedPreferences(Path f){file=f;try(java.io.InputStream in=Files.newInputStream(f)){data.load(in);}catch(Exception ignored){}}
 public boolean getBoolean(String k,boolean d){return Boolean.parseBoolean(data.getProperty(k,String.valueOf(d)));}
 public long getLong(String k,long d){return Long.parseLong(data.getProperty(k,String.valueOf(d)));}
 public Editor edit(){return new Editor();}
 public class Editor{
  public Editor putBoolean(String k,boolean v){data.setProperty(k,String.valueOf(v));return this;}
  public Editor putLong(String k,long v){data.setProperty(k,String.valueOf(v));return this;}
  public boolean commit(){try(java.io.OutputStream out=Files.newOutputStream(file)){data.store(out,"");return true;}catch(Exception e){throw new RuntimeException(e);}}
 }
}
