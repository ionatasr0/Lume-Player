package com.interbus.ondaplayer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** FileProvider specialized for generated PNGs only. No general filesystem mapping,
 * AndroidX dependency, write mode, public provider or audio access. */
public final class OndaShareFileProvider extends ContentProvider {
  static final String AUTHORITY="com.interbus.ondaplayer.share";
  static File directory(Context context){return new File(context.getCacheDir(),"lyric-shares");}
  static Uri uriFor(File file){return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(file.getName()).build();}
  private File resolve(Uri uri)throws FileNotFoundException{
    try{
      if(!"content".equals(uri.getScheme())||!AUTHORITY.equals(uri.getAuthority())||uri.getPathSegments().size()!=1||uri.getQuery()!=null||uri.getFragment()!=null)throw new Exception();
      File file=ShareImagePolicy.resolve(directory(getContext()),uri.getLastPathSegment());
      if(!file.isFile())throw new Exception();return file;
    }catch(Exception error){throw new FileNotFoundException("Imagem indisponível");}
  }
  @Override public boolean onCreate(){return true;}
  @Override public String getType(Uri uri){try{return ShareImagePolicy.mime(resolve(uri).getName());}catch(FileNotFoundException e){return null;}}
  @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
    if(!"r".equals(mode))throw new FileNotFoundException("Read only");
    return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){
    try{
      File file=resolve(uri);String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
      MatrixCursor cursor=new MatrixCursor(columns,1);Object[] values=new Object[columns.length];
      for(int i=0;i<columns.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(columns[i]))values[i]=file.getName().endsWith(".jpg")?"Onda-tocando.jpg":"Onda-trecho.png";else if(OpenableColumns.SIZE.equals(columns[i]))values[i]=file.length();}
      cursor.addRow(values);return cursor;
    }catch(FileNotFoundException error){return null;}
  }
  @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException("Read only");}
  @Override public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException("Read only");}
  @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException("Read only");}
}
