package com.interbus.ondaplayer

import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.CancellationSignal
import android.provider.DocumentsContract
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IntegratedExperienceTest {
    private val context get()=RuntimeEnvironment.getApplication() as Context
    @Test fun modeRequiresExplicitChoiceAndPersistsWithoutTouchingPersonalData() {
        val mode=LibraryModeStore(context);assertFalse(mode.snapshot().getBoolean("configured"))
        context.getSharedPreferences("personal",0).edit().putString("playlists","keep").commit()
        mode.choose("manual");assertEquals("manual",LibraryModeStore(context).mode());assertFalse(mode.deviceAllowed())
        mode.choose("automatic");assertTrue(mode.deviceAllowed());assertTrue(NativeMusicFiles.wholeDevice(context))
        assertEquals("keep",context.getSharedPreferences("personal",0).getString("playlists",null))
        try{mode.choose("unexpected");fail()}catch(_: IllegalArgumentException){}
    }
    @Test fun bothHorizontalDirectionsAndVerticalActionsAreExclusiveAndRespectTapSlop() {
        assertEquals("previous",MiniGesturePolicy.decide(100.0,5.0,200.0,390.0));assertEquals("next",MiniGesturePolicy.decide(-100.0,5.0,200.0,390.0))
        assertEquals("hide",MiniGesturePolicy.decide(4.0,100.0,200.0,390.0));assertEquals("expand",MiniGesturePolicy.decide(4.0,-100.0,200.0,390.0))
        for((x,y) in listOf(3.0 to 4.0,60.0 to 60.0,23.0 to 0.0,Double.NaN to 10.0))assertEquals("",MiniGesturePolicy.decide(x,y,500.0,390.0))
        assertEquals("previous",MiniGesturePolicy.decide(30.0,0.0,30.0,390.0));assertEquals("",MiniGesturePolicy.decide(30.0,0.0,1000.0,390.0))
    }
    @Test fun folderAliasesPersistWithoutImplicitlyFavoritingOrRenamingStorage() {
        val item=JSONObject("""{"name":"Music","location":{"kind":"media","volume":"external_primary","path":"Music/"}}""")
        FolderPresentation.rename(context,item,"Minhas músicas")
        assertEquals("Minhas músicas",FolderPresentation.name(context,item));assertEquals("Music/",item.getJSONObject("location").getString("path"))
        withExplorerRepository(context) { assertEquals(0,it.saved().length()) }
    }
    @Test fun shareUsesOpaqueReadOnlyUrisAndDoesNotCopyOriginals() {
        val provider=NativeExplorerTest.Provider();provider.attachInfo(context,android.content.pm.ProviderInfo().apply {authority="media"});ShadowContentResolver.registerProviderInternal("media",provider)
        val file=ShareAudio(Uri.parse("content://media/external/audio/media/1"),"song.mp3",16,"audio/mpeg")
        val proxy=OndaAudioShareProvider();proxy.attachInfo(context,android.content.pm.ProviderInfo().apply {authority="com.interbus.ondaplayer.audio-share"})
        val uri=OndaAudioShareProvider.publish(context,file);assertFalse(uri.toString().contains("song.mp3"));assertFalse(uri.toString().contains("audio/media/1"))
        proxy.query(uri,null,null,null,null).use { assertTrue(it.moveToFirst());assertEquals("song.mp3",it.getString(0)) }
        val caller=android.os.Binder.getCallingUid()
        proxy.openFile(uri,"r").use { assertTrue(it.fileDescriptor.valid()) };assertEquals(caller,android.os.Binder.getCallingUid())
        try{proxy.openFile(uri,"rw");fail()}catch(_: java.io.FileNotFoundException){}
        val chooser=AudioShareIntents.build(context,listOf(file,file.copy(name="other.mp3")))
        val send=chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!;assertEquals(Intent.ACTION_SEND_MULTIPLE,send.action);assertEquals(2,send.clipData!!.itemCount)
        assertEquals(0,send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION);assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION!=0)
        try{AudioShareIntents.build(context,List(81){file});fail()}catch(_: IllegalArgumentException){}
    }
    @Test fun authorizedFolderSharingEnumeratesOnlyAudioChildrenAndSupportsCancellation()=runBlocking {
        val authority="com.android.externalstorage.documents";val tree=DocumentsContract.buildTreeDocumentUri(authority,"primary:Music")
        NativeExplorerTest.TreeProvider().apply {attachInfo(context,android.content.pm.ProviderInfo().apply {this.authority=authority});ShadowContentResolver.registerProviderInternal(authority,this)}
        context.contentResolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);NativeMusicFiles.rememberTree(context,tree)
        val item=JSONObject().put("name","Music").put("location",NativeExplorer.treeLocation(tree,"primary:Music"))
        val rows=FolderAudioReader(context).read(item,CancellationSignal()){}
        assertEquals(1,rows.size);assertEquals("a.flac",rows[0].name);assertFalse(rows[0].uri.toString().contains("Music2"))
        val signal=CancellationSignal().apply {cancel()};try{FolderAudioReader(context).read(item,signal){};fail()}catch(_: android.os.OperationCanceledException){}
    }
    @Test fun backdropPreservesRedBlueGreenAndColorDistributionForAllIntensities() {
        for(color in listOf(Color.RED,Color.GREEN,Color.BLUE))for(level in BackdropIntensity.entries){
            val input=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888).apply {eraseColor(color)}
            val output=BackdropProcessor.render(input,level);input.recycle()
            val image=BitmapFactory.decodeByteArray(output.bytes,0,output.bytes.size);val pixel=image.getPixel(64,64)
            val dominant=if(color==Color.RED)Color.red(pixel) else if(color==Color.GREEN)Color.green(pixel) else Color.blue(pixel)
            assertTrue(dominant>180);assertEquals(128,image.width);image.recycle()
        }
        val input=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);Canvas(input).apply {drawColor(Color.RED);drawRect(64f,0f,128f,128f,Paint().apply {color=Color.BLUE})}
        val raster=BackdropProcessor.render(input,BackdropIntensity.INTENSE);val out=BitmapFactory.decodeByteArray(raster.bytes,0,raster.bytes.size)
        assertTrue(Color.red(out.getPixel(15,64))>Color.blue(out.getPixel(15,64)));assertTrue(Color.blue(out.getPixel(110,64))>Color.red(out.getPixel(110,64)))
        input.recycle();out.recycle()
    }
    @Test fun darkArtworkIsFiniteAndIntensitiesProduceDifferentRasters() {
        val input=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.rgb(45,8,16))}
        val a=BackdropProcessor.render(input,BackdropIntensity.SOFT);val b=BackdropProcessor.render(input,BackdropIntensity.INTENSE)
        assertFalse(a.bytes.contentEquals(b.bytes));assertTrue(b.accent.all {it in 0..255});input.recycle()
    }
}
