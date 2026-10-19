package android.database.sqlite;
import java.sql.*;import java.util.*;import android.database.Cursor;import android.content.ContentValues;
/** Real SQLite via JDBC; only Android's thin database adapter is replaced. */
public final class SQLiteDatabase{
 public static final int CONFLICT_IGNORE=4,CONFLICT_REPLACE=5;private final Connection connection;private boolean successful;
 public SQLiteDatabase(String file){try{connection=DriverManager.getConnection("jdbc:sqlite:"+file);}catch(Exception e){throw new RuntimeException(e);}}
 private PreparedStatement statement(String sql,Object[] args)throws Exception{PreparedStatement s=connection.prepareStatement(sql);if(args!=null)for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);return s;}
 public void execSQL(String sql){execSQL(sql,null);}
 public void execSQL(String sql,Object[] args){try(PreparedStatement s=statement(sql,args)){s.execute();}catch(Exception e){throw new RuntimeException(sql,e);}}
 public Cursor rawQuery(String sql,String[] args){try(PreparedStatement s=statement(sql,args);ResultSet r=s.executeQuery()){
  ResultSetMetaData m=r.getMetaData();List<String> columns=new ArrayList<>();for(int i=1;i<=m.getColumnCount();i++)columns.add(m.getColumnLabel(i));List<Object[]> rows=new ArrayList<>();while(r.next()){Object[] row=new Object[columns.size()];for(int i=0;i<row.length;i++)row[i]=r.getObject(i+1);rows.add(row);}return new Cursor(columns,rows);
 }catch(Exception e){throw new RuntimeException(sql,e);}}
 public long insertWithOnConflict(String table,String ignored,ContentValues values,int conflict){
  String marks=String.join(",",Collections.nCopies(values.size(),"?"));String sql="INSERT OR "+(conflict==CONFLICT_IGNORE?"IGNORE":"REPLACE")+" INTO "+table+" ("+String.join(",",values.keySet())+") VALUES ("+marks+")";execSQL(sql,values.values().toArray());return 1;
 }
 public int update(String table,ContentValues values,String where,String[] args){List<Object> all=new ArrayList<>(values.values());all.addAll(Arrays.asList(args));List<String> fields=new ArrayList<>();for(String k:values.keySet())fields.add(k+"=?");execSQL("UPDATE "+table+" SET "+String.join(",",fields)+" WHERE "+where,all.toArray());return 1;}
 public int delete(String table,String where,String[] args){execSQL("DELETE FROM "+table+" WHERE "+where,args);return 1;}
 public void beginTransaction(){try{successful=false;connection.setAutoCommit(false);}catch(Exception e){throw new RuntimeException(e);}}
 public void setTransactionSuccessful(){successful=true;}
 public void endTransaction(){try{if(successful)connection.commit();else connection.rollback();connection.setAutoCommit(true);}catch(Exception e){throw new RuntimeException(e);}}
 public void close(){try{connection.close();}catch(Exception e){throw new RuntimeException(e);}}
}
