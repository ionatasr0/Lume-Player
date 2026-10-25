package com.interbus.ondaplayer;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

/** An upgrade into build 44 must leave retired catalog bytes and user references intact. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class Build44PreservationTest {
  @Test public void openingAndRecreatingAppPreservesRetiredDatabaseAndPreferences() throws Exception {
    Context context=RuntimeEnvironment.getApplication();
    File file=context.getDatabasePath("onda-library-index.db");
    file.getParentFile().mkdirs();
    try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(file,null)){
      db.execSQL("CREATE TABLE migration_evidence (id TEXT PRIMARY KEY, payload TEXT)");
      db.execSQL("INSERT INTO migration_evidence VALUES ('keep', 'playlist-and-folder-membership')");
      db.setVersion(3);
    }
    byte[] original=Files.readAllBytes(file.toPath());
    for(String name:new String[]{"onda_library_engine","onda_music_references","onda_music_folders"})
      context.getSharedPreferences(name,Context.MODE_PRIVATE).edit().putString("build44-preserve","unknown-and-unavailable-ids").commit();
    ActivityController<MainActivity> life=Robolectric.buildActivity(MainActivity.class).setup();
    life.pause().stop().destroy();
    life=Robolectric.buildActivity(MainActivity.class).setup();
    life.pause().stop().destroy();
    assertArrayEquals("Do not migrate, reset or clear the retired database",original,Files.readAllBytes(file.toPath()));
    for(String name:new String[]{"onda_library_engine","onda_music_references","onda_music_folders"})
      assertEquals("unknown-and-unavailable-ids",context.getSharedPreferences(name,Context.MODE_PRIVATE).getString("build44-preserve",null));
    try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY);
        Cursor cursor=db.rawQuery("SELECT payload FROM migration_evidence WHERE id='keep'",null)){
      assertTrue(cursor.moveToFirst());assertEquals("playlist-and-folder-membership",cursor.getString(0));
    }
  }
}
