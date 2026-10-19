package android.database;
import java.util.*;
public final class Cursor implements AutoCloseable{
 private final List<String> columns;private final List<Object[]> rows;private int at=-1;
 public Cursor(List<String> c,List<Object[]> r){columns=c;rows=r;}
 public boolean moveToFirst(){at=0;return !rows.isEmpty();}
 public boolean moveToNext(){return ++at<rows.size();}
 public int getColumnIndex(String k){return columns.indexOf(k);}
 public boolean isNull(int i){return rows.get(at)[i]==null;}
 public String getString(int i){Object v=rows.get(at)[i];return v==null?null:v.toString();}
 public long getLong(int i){return Long.parseLong(getString(i));}
 public int getInt(int i){return (int)getLong(i);}
 public void close(){}
}
