package com.interbus.ondaplayer;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import java.io.*;

/**
 * 0.14.2.4 — grava o que o próprio Onda criou (cartão story e trechos cortados) nas pastas públicas:
 * Imagens/Onda e Música/Onda. Nunca altera nem apaga arquivos do usuário.
 */
final class MediaSaver {
  private MediaSaver(){}
  static final String FOLDER="Onda";

  /** Android 8–9 precisam da permissão de gravação para criar arquivos nas pastas públicas. */
  static boolean needsLegacyPermission(Context context){
    return Build.VERSION.SDK_INT<29&&context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED;
  }
  /** Nome de arquivo seguro: sem barras nem caracteres de controle, até 80 caracteres. */
  static String safeName(String value,String fallback){
    String name=value==null?"":value.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+"," ").replaceAll("\\s+"," ").trim();
    if(name.length()>80)name=name.substring(0,80).trim();
    return name.isEmpty()?fallback:name;
  }

  static Uri saveImage(Context context,byte[] jpeg,String displayName)throws IOException{
    ContentValues values=new ContentValues();
    values.put(MediaStore.MediaColumns.DISPLAY_NAME,displayName);values.put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg");
    return insert(context,Build.VERSION.SDK_INT>=29?MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY):MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
      values,Environment.DIRECTORY_PICTURES,displayName,new ByteArrayInputStream(jpeg));
  }

  static Uri saveAudio(Context context,File source,String displayName,String mime,boolean ringtone)throws IOException{
    ContentValues values=new ContentValues();
    values.put(MediaStore.MediaColumns.DISPLAY_NAME,displayName);values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
    values.put(MediaStore.Audio.AudioColumns.IS_MUSIC,1);values.put(MediaStore.Audio.AudioColumns.IS_RINGTONE,ringtone?1:0);
    values.put(MediaStore.Audio.AudioColumns.IS_ALARM,0);values.put(MediaStore.Audio.AudioColumns.IS_NOTIFICATION,0);
    try(InputStream input=new FileInputStream(source)){
      return insert(context,Build.VERSION.SDK_INT>=29?MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY):MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        values,Environment.DIRECTORY_MUSIC,displayName,input);
    }
  }

  /** Toque do celular: precisa de "Alterar configurações do sistema"; sem ela devolve false. */
  static boolean setRingtone(Context context,Uri uri){
    if(!Settings.System.canWrite(context))return false;
    RingtoneManager.setActualDefaultRingtoneUri(context,RingtoneManager.TYPE_RINGTONE,uri);return true;
  }

  @SuppressWarnings("deprecation")
  private static Uri insert(Context context,Uri collection,ContentValues values,String directory,String displayName,InputStream input)throws IOException{
    ContentResolver resolver=context.getContentResolver();
    if(Build.VERSION.SDK_INT>=29){
      values.put(MediaStore.MediaColumns.RELATIVE_PATH,directory+"/"+FOLDER);values.put(MediaStore.MediaColumns.IS_PENDING,1);
    }else{
      File folder=new File(Environment.getExternalStoragePublicDirectory(directory),FOLDER);
      if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Pasta indisponível");
      File target=unique(folder,displayName);values.put(MediaStore.MediaColumns.DATA,target.getAbsolutePath());
    }
    Uri uri=resolver.insert(collection,values);if(uri==null)throw new IOException("Não foi possível criar o arquivo");
    boolean ok=false;
    try(OutputStream out=resolver.openOutputStream(uri,"w")){
      if(out==null)throw new IOException("Arquivo indisponível");
      byte[] buffer=new byte[64*1024];int read;while((read=input.read(buffer))!=-1)out.write(buffer,0,read);
      ok=true;
    }finally{
      if(!ok)resolver.delete(uri,null,null);
      else if(Build.VERSION.SDK_INT>=29){ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);resolver.update(uri,done,null,null);}
    }
    return uri;
  }
  private static File unique(File folder,String name){
    File file=new File(folder,name);int dot=name.lastIndexOf('.');String base=dot>0?name.substring(0,dot):name,ext=dot>0?name.substring(dot):"";
    for(int i=2;file.exists()&&i<1000;i++)file=new File(folder,base+" ("+i+")"+ext);
    return file;
  }
}
