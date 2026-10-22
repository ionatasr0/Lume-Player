package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Intent;
import android.net.Uri;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** 0.14.15.2: "Abrir com Onda" (áudio e vídeo de outros apps). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class Onda014152Test {
  @Test public void onlyViewIntentsWithContentOrFileAreAccepted(){
    Uri content=Uri.parse("content://com.whatsapp.provider.media/item/123");
    assertTrue(ExternalOpen.viewable(new Intent(Intent.ACTION_VIEW).setDataAndType(content,"audio/flac")));
    assertTrue(ExternalOpen.viewable(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///sdcard/Music/a.mp3"),"audio/mpeg")));
    assertFalse("só VIEW",ExternalOpen.viewable(new Intent(Intent.ACTION_SEND).setDataAndType(content,"audio/flac")));
    assertFalse("sem endereço",ExternalOpen.viewable(new Intent(Intent.ACTION_VIEW)));
    assertFalse("internet não",ExternalOpen.viewable(new Intent(Intent.ACTION_VIEW).setData(Uri.parse("https://example.com/a.mp3"))));
    assertFalse(ExternalOpen.viewable(null));
  }
  @Test public void kindComesFromTypeOrExtension(){
    assertTrue(ExternalOpen.isVideo("video/mp4","x"));assertFalse(ExternalOpen.isVideo("audio/mp4","x.mp4"));
    assertTrue("tipo genérico: pela extensão",ExternalOpen.isVideo("application/octet-stream","Show.MP4"));
    assertFalse(ExternalOpen.isVideo("application/octet-stream","Silverchair - Miss You Love.flac"));
    assertTrue(ExternalOpen.isMedia("application/octet-stream","Silverchair - Miss You Love.flac"));
    assertTrue(ExternalOpen.isMedia("application/ogg","x"));assertTrue(ExternalOpen.isMedia("audio/x-flac",""));
    assertFalse("PDF não abre no Onda",ExternalOpen.isMedia("application/pdf","nota.pdf"));
  }
  @Test public void idsAreStableAndValid(){
    Uri a=Uri.parse("content://docs/a.flac"),b=Uri.parse("content://docs/b.flac");
    assertEquals(ExternalOpen.idFor(a),ExternalOpen.idFor(a));assertNotEquals(ExternalOpen.idFor(a),ExternalOpen.idFor(b));
    assertTrue(ExternalOpen.idFor(a).startsWith(ExternalOpen.PREFIX));assertTrue("vale como id do app",MainActivity.validId(ExternalOpen.idFor(a)));
    assertNull("sem registro, sem endereço",ExternalOpen.uri(ExternalOpen.idFor(b)));assertFalse(ExternalOpen.has(null));
  }
}
