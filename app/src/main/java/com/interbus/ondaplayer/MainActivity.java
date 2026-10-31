package com.interbus.ondaplayer;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import org.json.JSONObject;

public final class MainActivity extends androidx.activity.ComponentActivity {
  static boolean hasPlayableTrack(Context context,String id){
    return validId(id)&&(ExternalOpen.has(id)||NativeMusicFiles.uri(context,id)!=null||(!NativeMusicFiles.referenced(context,id)||NativeMusicFiles.legacyFallback(context,id))&&musicFile(context,id).isFile()||OndaVault.has(context,id));
  }

  static final String ORIGIN = "https://appassets.androidplatform.net/";
  private static WeakReference<MainActivity> active = new WeakReference<>(null);
  /** App na tela (entre onResume e onPause): só então o serviço envia a posição a cada 0,5 s. */
  static volatile boolean visible;
  private final Handler main = new Handler(Looper.getMainLooper());
  private WebView web;
  private ComposeHomeHost composeHome;
  private OndaLaunchHost ondaLaunch;
  private ComposeLibraryHost composeLibrary;
  private ComposePastasHost composePastas;
  private ComposePlaylistHost composePlaylist;
  private ComposeLabsHost composeLabs;
  private ComposeSettingsHost composeSettings;
  private ComposeHotbarHost composeHotbar;
  private ComposeSuaOndaHost composeSuaOnda;
  private volatile String pendingShelf;
  private NativeMiniHost nativeMini;
  private volatile String nativePlayerOptions="{}",nativePlayerOrigin="Onda Player";
  private volatile boolean nativePlayerOpen;
  private ValueCallback<Uri[]> fileCallback;
  private WebFullscreenController fullscreenController;
  private FrameLayout root;
  private volatile boolean openPlayerRequested;
  // 0.14.15.2: "Abrir com Onda" — o registro do arquivo recebido fica aqui até o app buscar.
  private volatile String pendingExternal;
  private final java.util.concurrent.ExecutorService externalReader=java.util.concurrent.Executors.newSingleThreadExecutor();
  private AndroidMusicDiscovery musicDiscovery;
  private LibraryEngine libraryEngine;
  private NativeExplorer explorer;
  private String pendingExplorerTree,pendingExplorerPermission;
  private OndaVault vault;
  private FolderShortcuts folderShortcuts;
  private String pendingLibraryFolder;
  private String pendingMusicRequest;
  private boolean pendingMusicFlac;
  private String pendingFolderRequest;
  private boolean pendingFolderFlac;
  private String pendingDocumentsRequest;
  private boolean pendingDocumentsFlac,pendingDocumentsVideos;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    musicDiscovery=new AndroidMusicDiscovery(this,message->main.post(()->{
      if(web!=null)web.evaluateJavascript("window.__ondaMusicDiscovery && window.__ondaMusicDiscovery("+message.toString()+")",null);
    }));
    libraryEngine=new LibraryEngine(this,musicDiscovery,message->main.post(()->{
      if(composePastas!=null)composePastas.engineEvent(message);
      if(web!=null)web.evaluateJavascript("window.__ondaLibraryEvent && window.__ondaLibraryEvent("+message.toString()+")",null);
    }));
    explorer=new NativeExplorer(this,musicDiscovery,message->main.post(()->{
      if(composePlaylist!=null&&composePlaylist.event(message))return;
      if(composePastas!=null&&composePastas.event(message))return;
      if(web!=null)web.evaluateJavascript("window.__ondaExplorerEvent && window.__ondaExplorerEvent("+message.toString()+")",null);
    }));
    vault=new OndaVault(this,message->main.post(()->{
      if(web!=null)web.evaluateJavascript("window.__ondaVaultEvent && window.__ondaVaultEvent("+message.toString()+")",null);
    }));
    OndaVault.cleanTemporary(this);
    folderShortcuts=new FolderShortcuts(this,new FolderShortcuts.Listener(){
      public void event(JSONObject value){main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaExplorerEvent && window.__ondaExplorerEvent("+value.toString()+")",null);});}
      public void navigationReady(){main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaFolderShortcut && window.__ondaFolderShortcut()",null);});}
    });
    folderShortcuts.open(getIntent());
    active = new WeakReference<>(this);
    openPlayerRequested=getIntent().getBooleanExtra(OndaWidgets.EXTRA_OPEN_PLAYER,false);
    pendingShelf=getIntent().getStringExtra(OndaWidgetStyle.EXTRA_SHELF);
    ExternalOpen.cleanOldArt(this);handleExternal(getIntent());
    setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
    root = new FrameLayout(this);
    String launchTheme=NativeSessionStore.theme(this);
    // Escuro = preto profundo; claro cinza-claro neutro.
    int launchColor=OndaTheme.background(launchTheme);
    root.setBackgroundColor(launchColor);
    WebViewPresentation.installInsets(root);
    web = new WebView(this);
    WebViewPresentation.configure(web,launchColor);
    fullscreenController=new WebFullscreenController(root,web);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setAllowFileAccess(false);
    web.getSettings().setAllowContentAccess(true);
    web.getSettings().setMediaPlaybackRequiresUserGesture(false);
    web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    web.addJavascriptInterface(new Bridge(), "OndaAndroid");
    web.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri uri=request.getUrl();
        if (!"https".equals(uri.getScheme()) || !"appassets.androidplatform.net".equals(uri.getHost())) return blocked();
        String path=uri.getPath();
        if (path==null || !path.startsWith("/assets/") || path.contains("..") || path.indexOf('\0')>=0) return blocked();
        try {
          String name=path.substring(8);
          if(name.startsWith("www/native-media/")){
            String id=name.substring("www/native-media/".length());if(!validId(id))return blocked();
            return NativeMediaStream.open(MainActivity.this,id,request.getRequestHeaders());
          }
          if(name.startsWith("www/native-video-thumb/")){
            String id=name.substring("www/native-video-thumb/".length()).replaceFirst("\\.jpg$","");if(!DeviceVideos.validId(id))return blocked();
            return DeviceVideos.thumb(MainActivity.this,id);
          }
          if(name.startsWith("www/native-thumb/")){
            String id=name.substring("www/native-thumb/".length()).replaceFirst("\\.jpg$","");if(!validId(id))return blocked();
            return NativeThumbs.open(MainActivity.this,id);
          }
          if(name.startsWith("www/native-audio-thumb/")){
            // 1.0.3: capa de uma música do aparelho em Pastas, sem adicioná-la (miniatura do Android).
            String[] parts=name.substring("www/native-audio-thumb/".length()).replaceFirst("\\.jpg$","").split("/");
            if(parts.length!=2)return blocked();
            return AudioArt.listThumb(MainActivity.this,parts[0],parts[1],uri.getQueryParameter("v"));
          }
          if(name.startsWith("www/native-art/")){
            String id=name.substring("www/native-art/".length()).replaceFirst("\\.jpg$","");
            if(!validId(id))return blocked();
            return AudioArt.open(MainActivity.this,id,uri.getQueryParameter("size"),uri.getQueryParameter("v"));
          }
          String mime=mime(name);
          Map<String,String> headers=new HashMap<>();
          headers.put("Cache-Control","no-store");
          headers.put("X-Content-Type-Options","nosniff");
          headers.put("Content-Security-Policy","default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'");
          return new WebResourceResponse(mime,"UTF-8",200,"OK",headers,getAssets().open(name));
        } catch (IOException|RuntimeException error) {return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
      }
      @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        // The native bridge is only ever exposed to the bundled, trusted document.
        return !request.getUrl().toString().startsWith(ORIGIN+"assets/www/");
      }
      @Override public void onPageFinished(WebView view, String url) { publishState(PlaybackService.snapshot); }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params) {
        String[] accepts=params.getAcceptTypes();
        // Letras (.lrc/.txt): o Android não tem tipo padrão para .lrc, então o seletor mostra todos os arquivos.
        // Antes este input caía no seletor de músicas (audio/*) e o .lrc ficava cinza, impossível de escolher.
        boolean text=false;for(String a:accepts)if(a!=null){String v=a.trim().toLowerCase(java.util.Locale.ROOT);if(v.equals(".lrc")||v.equals(".txt")||v.startsWith("text/"))text=true;}
        if(!text&&(accepts.length==0||accepts[0]==null||!accepts[0].startsWith("image/"))){
          callback.onReceiveValue(null);main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaChooseNativeFiles && window.__ondaChooseNativeFiles()",null);});return true;
        }
        if (fileCallback!=null) fileCallback.onReceiveValue(null);
        fileCallback=callback;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*");
        String[] types=params.getAcceptTypes();
        // Letra: sem filtro de tipo (o conteúdo é conferido depois de escolhido).
        if (text) picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,false);
        else if (types.length>0 && types[0]!=null && types[0].startsWith("image/")) picker.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*"});
        else picker.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"audio/*","application/ogg","application/octet-stream"});
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,params.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {startActivityForResult(picker,41);} catch (ActivityNotFoundException e) {callback.onReceiveValue(null);fileCallback=null;}
        return true;
      }
      @Override public void onShowCustomView(View view,CustomViewCallback callback) {
        fullscreenController.show(view,callback);
      }
      @Override public void onHideCustomView() {hideFullscreen();}
    });
    root.addView(web,new FrameLayout.LayoutParams(-1,-1));
    setContentView(root);
    getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){
      @Override public void handleOnBackPressed(){handleBack();}
    });
    // Hotbar em Compose, logo acima da WebView e abaixo das outras telas nativas: Início, Pastas e Biblioteca já
    // deixam o recorte da barra livre (desenho e toque), e os painéis delas cobrem a barra como antes.
    composeHotbar=new ComposeHotbarHost(this,root,web,()->{if(composeSuaOnda!=null)composeSuaOnda.open("{}");});
    composeHome=new ComposeHomeHost(this,root,web);
    composeHome.setOnFirstDraw(()->{if(ondaLaunch!=null)ondaLaunch.homeDrawn();});
    composeLibrary=new ComposeLibraryHost(this,root,web);
    composePastas=new ComposePastasHost(this,root,web,explorer,libraryEngine,id->new Bridge().explorerPermission(id),id->new Bridge().explorerChooseTree(id));
    nativeMini=new NativeMiniHost(this,root,web);
    composePlaylist=new ComposePlaylistHost(this,root,web,explorer);
    // Onda Labs e Audio Lab Pro em Kotlin: os comandos seguem o mesmo caminho da WebView.
    // Configurações 2.0 em Kotlin, no lugar da tela de configurações da WebView (que segue guardando as preferências antigas).
    composeSettings=new ComposeSettingsHost(this,root,web,json->new Bridge().command(json));
    composeLabs=new ComposeLabsHost(this,root,web,json->new Bridge().command(json));
    composeSuaOnda=new ComposeSuaOndaHost(this,root,web);
    boolean skipLaunch=state!=null || !Intent.ACTION_MAIN.equals(getIntent().getAction());
    ondaLaunch=new OndaLaunchHost(this,root,launchTheme,skipLaunch,
      ()->{if(web!=null)web.evaluateJavascript("window.__ondaNativeLaunchFinished?.()",null);},
      ()->recreate());
    web.loadUrl(ORIGIN+"assets/www/index.html");
  }

  void openNativeMusicSurface(boolean queue){
    try{JSONObject options=new JSONObject(nativePlayerOptions).put("queue",queue);new Bridge().launchNativePlayer(NativeSessionStore.theme(this),nativePlayerOrigin,options.toString());}catch(Exception ignored){}
  }

  private static String mime(String path) {
    if(path.endsWith(".js"))return "application/javascript";
    if(path.endsWith(".css"))return "text/css";
    if(path.endsWith(".html"))return "text/html";
    if(path.endsWith(".svg"))return "image/svg+xml";
    if(path.endsWith(".webmanifest"))return "application/manifest+json";
    String extension=MimeTypeMap.getFileExtensionFromUrl(path);
    String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
    return type!=null?type:"application/octet-stream";
  }

  private static WebResourceResponse blocked() {return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
  static boolean validId(String id) {return id!=null && id.matches("[A-Za-z0-9_-]{1,100}");}
  static File musicFile(Context context,String id) {return new File(new File(context.getFilesDir(),"music"),id+".media");}
  static File artFile(Context context,String id) {return new File(new File(context.getFilesDir(),"art"),id+".jpg");}

  public static void publishState(String json) {
    MainActivity a=active.get();
    if(a==null || json==null)return;
    a.main.post(()->{if(a.web!=null)a.web.evaluateJavascript("window.__ondaNativeState && window.__ondaNativeState("+json+")",null);});
  }

  public static void publishAudioLab(String json){
    MainActivity a=active.get();if(a==null||json==null)return;
    a.main.post(()->{if(a.composeLabs!=null)a.composeLabs.audioLab(json);if(a.web!=null)a.web.evaluateJavascript("window.__ondaAudioLabState && window.__ondaAudioLabState("+json+")",null);});
  }
  public static void publishEqualizer(String json) {
    MainActivity a=active.get();if(a==null||json==null)return;
    a.main.post(()->{if(a.web!=null)a.web.evaluateJavascript("window.__ondaEqualizerState && window.__ondaEqualizerState("+json+")",null);});
  }

  @Override public void onConfigurationChanged(Configuration config){
    super.onConfigurationChanged(config);
    // Resize the same document, preserving its open page, scroll, dialogs and playback.
    if(root!=null)root.requestApplyInsets();
    if(web!=null){web.requestLayout();web.invalidate();
      // 0.200: o celular trocou entre claro e escuro: o app em Automático acompanha na hora.
      web.evaluateJavascript("window.__ondaSystemTheme && window.__ondaSystemTheme('"+systemTheme(config)+"')",null);}
  }
  static String systemTheme(Configuration config){return WebViewPresentation.systemTheme(config);}

  private void hideFullscreen() {
    if(fullscreenController!=null)fullscreenController.hide();
  }

  @Override protected void onActivityResult(int request,int result,Intent data) {
    super.onActivityResult(request,result,data);
    if(request==81){
      nativePlayerOpen=false;
      web.evaluateJavascript("window.__ondaNativePlayerResume?.();window.__ondaNativeLibraryChanged?.()",null);
      if(result==RESULT_OK&&data!=null){
        String navigation=data.getStringExtra("player_navigation"),fileResult=data.getStringExtra("file_result");
        if(navigation!=null&&navigation.length()<20000)try{web.evaluateJavascript("window.__ondaPlayerNavigation?.("+new JSONObject(navigation).toString()+")",null);}catch(org.json.JSONException ignored){}
        if(fileResult!=null&&fileResult.length()<200000)try{web.evaluateJavascript("window.__ondaFileManager?.("+new JSONObject(fileResult).toString()+")",null);}catch(org.json.JSONException ignored){}
      }
      return;
    }
    if(request==OndaMusicFileActivity.REQUEST){
      String json=data!=null?data.getStringExtra(OndaMusicFileActivity.EXTRA_RESULT):null;
      if(result==RESULT_OK&&json!=null&&json.length()<200000){
        try{String safe=new JSONObject(json).toString();main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaFileManager && window.__ondaFileManager("+safe+")",null);});}catch(org.json.JSONException ignored){}
      }
      return;
    }
    if(request==62){String id=pendingSubtitleRequest;pendingSubtitleRequest=null;if(id!=null)readSubtitle(id,result==RESULT_OK&&data!=null?data.getData():null);return;}
    if(request==49){
      String id=pendingExplorerTree;pendingExplorerTree=null;if(id==null)return;
      if(result!=RESULT_OK||data==null||data.getData()==null){explorer.error(id,"Seleção cancelada. Suas pastas foram mantidas.");return;}
      Uri tree=data.getData();try{
        if(!NativeMusicFiles.validTree(tree)||(data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0)throw new SecurityException();
        getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!NativeMusicFiles.hasTreePermission(this,tree)||!NativeMusicFiles.rememberTree(this,tree))throw new IOException();
        explorer.selectedTree(id,tree);
      }catch(Exception e){explorer.error(id,"O Android não autorizou esta pasta. Selecione uma pasta local permitida.");}return;
    }
    if(request==46){
      String id=pendingLibraryFolder;pendingLibraryFolder=null;if(id==null)return;
      if(result!=RESULT_OK||data==null||data.getData()==null){libraryEngine.error(id,"Seleção cancelada. As pastas existentes foram mantidas.");return;}
      Uri tree=data.getData();
      try{
        if(!NativeMusicFiles.validTree(tree))throw new SecurityException();
        int read=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if(read==0)throw new SecurityException();
        getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!NativeMusicFiles.hasTreePermission(this,tree)||!NativeMusicFiles.rememberTree(this,tree))throw new IOException();
        libraryEngine.addFolder(id,tree);
      }catch(Exception e){libraryEngine.error(id,"Não foi possível manter a leitura desta pasta. Selecione uma pasta permitida pelo Android e autorize o acesso.");}
      return;
    }
    if(request==45){
      String id=pendingDocumentsRequest;boolean flac=pendingDocumentsFlac,videos=pendingDocumentsVideos;pendingDocumentsRequest=null;if(id==null)return;
      if(result!=RESULT_OK||data==null){musicDiscovery.error(id,"cancelled","Seleção cancelada. Sua biblioteca foi preservada.");return;}
      Set<Uri> selected=new LinkedHashSet<>();if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)selected.add(data.getClipData().getItemAt(i).getUri());else if(data.getData()!=null)selected.add(data.getData());
      List<Uri> readable=new ArrayList<>();int unavailable=0;
      for(Uri uri:selected)try{
        int read=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;if(read==0||!"content".equals(uri.getScheme()))throw new SecurityException();
        getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!NativeMusicFiles.rememberDocument(this,uri))throw new IOException();readable.add(uri);
      }catch(Exception e){unavailable++;}
      if(readable.isEmpty()){musicDiscovery.error(id,"document_permission","Não foi possível manter acesso aos originais. Escolha arquivos locais no seletor do Android e permita a leitura.");return;}
      musicDiscovery.selectedFiles(id,flac,videos,readable,unavailable);return;
    }
    if(request==44){
      String id=pendingFolderRequest;boolean flac=pendingFolderFlac;pendingFolderRequest=null;if(id==null)return;
      if(result!=RESULT_OK||data==null||data.getData()==null){musicDiscovery.error(id,"cancelled","Seleção de pasta cancelada. Sua biblioteca foi preservada.");return;}
      Uri tree=data.getData();
      if(!NativeMusicFiles.validTree(tree)){musicDiscovery.error(id,"scope","Escolha Music, Download ou uma subpasta delas no cartão SD. A raiz do cartão e outras pastas ficam fora da identificação.");return;}
      try{
        int read=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if(read==0)throw new SecurityException();
        getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!NativeMusicFiles.rememberTree(this,tree))throw new IOException();
        musicDiscovery.scanFolder(id,flac,tree);
      }catch(Exception e){musicDiscovery.error(id,"folder_permission","Não foi possível manter o acesso à pasta. Escolha a pasta novamente e toque em Usar esta pasta.");}
      return;
    }
    if(request!=41 || fileCallback==null)return;
    List<Uri> uris=new ArrayList<>();
    if(result==RESULT_OK && data!=null){
      if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());
      else if(data.getData()!=null)uris.add(data.getData());
    }
    // Only small user-selected images use the WebView file input. Audio/video use URI grants.
    fileCallback.onReceiveValue(uris.isEmpty()?null:uris.toArray(new Uri[0]));fileCallback=null;
  }
  @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
    super.onRequestPermissionsResult(request,permissions,grants);
    if(request==51){notifyVideoPermission(DeviceVideos.permitted(this));return;}
    if(request==50){if(NativeMusicFiles.permitted(this))libraryEngine.storageChanged();String id=pendingExplorerPermission;pendingExplorerPermission=null;if(id!=null)explorer.roots(id);return;}
    if(request!=43||pendingMusicRequest==null)return;
    String id=pendingMusicRequest;boolean flac=pendingMusicFlac;pendingMusicRequest=null;
    if(NativeMusicFiles.permitted(this)||!NativeMusicFiles.readableTrees(this).isEmpty())musicDiscovery.scan(id,flac);
    else musicDiscovery.error(id,"permission","Permita o acesso a músicas e áudios para buscar em Music e Download, ou escolha os arquivos manualmente.");
  }
  // Existing per-activity manifest opt-out keeps the WebView back bridge in use.
  private void handleBack() {
    if(composeSuaOnda!=null&&composeSuaOnda.back())return;
    if(ondaLaunch!=null && ondaLaunch.back())return;
    if(fullscreenController!=null&&fullscreenController.isShowing()){hideFullscreen();return;}
    if(composeLabs!=null&&composeLabs.back())return;
    if(composePlaylist!=null&&composePlaylist.back())return;
    if(composePastas!=null&&composePastas.back())return;
    if(composeSettings!=null&&composeSettings.back())return;
    web.evaluateJavascript("(()=>{if(window.__ondaMenuBack?.())return true;const d=document.querySelector('dialog[open]');if(d){d.close();return true;}if(window.__ondaQueueBack?.())return true;if(document.querySelector('#expanded-player.is-expanded')){document.querySelector('#back-to-library').click();return true;}return window.__ondaNavigateBack?.()||false;})()",value->{if(!"true".equals(value))moveTaskToBack(true);});
  }
  /** Arquivo de áudio/vídeo aberto por outro app: lê as etiquetas fora da tela principal e avisa o app. */
  private void handleExternal(Intent intent){
    if(!ExternalOpen.viewable(intent)||intent.getBooleanExtra("onda_external_handled",false))return;
    intent.putExtra("onda_external_handled",true);
    final Uri uri=intent.getData();final String type=intent.getType();
    externalReader.execute(()->{
      String json;
      try{json=ExternalOpen.open(getApplicationContext(),uri,type).toString();}
      catch(Exception e){json="{\"error\":\"Não foi possível abrir este arquivo. Ele pode não ser de áudio ou vídeo, ou o outro app não deu acesso.\"}";}
      pendingExternal=json;
      main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaExternalOpen && window.__ondaExternalOpen()",null);});
    });
  }
  @Override protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);setIntent(intent);handleExternal(intent);if(folderShortcuts!=null)folderShortcuts.open(intent);
    if(intent.getBooleanExtra(OndaWidgets.EXTRA_OPEN_PLAYER,false)){
      openPlayerRequested=true;
      if(web!=null)web.evaluateJavascript("window.__ondaOpenPlayer && window.__ondaOpenPlayer()",null);
    }
    String shelf=intent.getStringExtra(OndaWidgetStyle.EXTRA_SHELF);
    if(shelf!=null){pendingShelf=shelf;if(web!=null)web.evaluateJavascript("window.__ondaWidgetShelfOpen && window.__ondaWidgetShelfOpen()",null);}
  }
  /** Configurações 2.0 › Comportamento: "Tocar em segundo plano" e "Continuar com a tela bloqueada". */
  @Override protected void onStop(){
    super.onStop();
    if(isChangingConfigurations()||PlaybackService.instance==null)return;
    android.os.PowerManager power=(android.os.PowerManager)getSystemService(POWER_SERVICE);
    boolean locked=power!=null&&!power.isInteractive();
    boolean keep=locked?OndaSettings.INSTANCE.flag(this,OndaSettings.INSTANCE.getKEEP_LOCKED()):OndaSettings.INSTANCE.flag(this,OndaSettings.INSTANCE.getBACKGROUND());
    if(!keep&&!isInPictureInPictureMode())new Bridge().command("{\"action\":\"pause\"}");
  }
  private void applyVideoMode(boolean on){
    Window window=getWindow();
    if(on)window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if(!on){WindowManager.LayoutParams params=window.getAttributes();params.screenBrightness=WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;window.setAttributes(params);videoPipAuto=false;}
    if(Build.VERSION.SDK_INT>=30){
      WindowInsetsController controller=window.getInsetsController();
      if(controller!=null){
        if(on){controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);controller.hide(WindowInsets.Type.systemBars());}
        else controller.show(WindowInsets.Type.systemBars());
      }
    }else{
      @SuppressWarnings("deprecation") int flags=on?View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION:0;
      window.getDecorView().setSystemUiVisibility(flags);
    }
    if(!on)setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER);
  }
  // 1.0 beta — player de vídeo: permissão de vídeos, PiP, legendas.
  private String pendingSubtitleRequest=null;
  private volatile boolean videoPipAuto=false;
  private volatile int pipWidth=16,pipHeight=9;
  private void notifyVideoPermission(boolean granted){main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaVideoPermission && window.__ondaVideoPermission("+granted+")",null);});}
  private boolean enterVideoPip(){
    if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))return false;
    int w=Math.max(1,pipWidth),h=Math.max(1,pipHeight);double ratio=(double)w/h;
    if(ratio>2.39){w=239;h=100;}else if(ratio<1/2.39){w=100;h=239;}
    try{return enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(w,h)).build());}catch(RuntimeException e){return false;}
  }
  @Override protected void onUserLeaveHint(){super.onUserLeaveHint();if(videoPipAuto)enterVideoPip();}
  @Override public void onPictureInPictureModeChanged(boolean inPip,Configuration config){
    super.onPictureInPictureModeChanged(inPip,config);
    if(web!=null)web.evaluateJavascript("window.__ondaPip && window.__ondaPip("+inPip+")",null);
  }
  private void readSubtitle(String request,Uri uri){
    new Thread(()->{
      JSONObject message=new JSONObject();
      try{
        message.put("requestId",request);
        if(uri==null){message.put("cancelled",true);}
        else{
          String name=uri.getLastPathSegment();
          try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst()&&!cursor.isNull(0))name=cursor.getString(0);}catch(RuntimeException ignored){}
          ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[16*1024];
          try(InputStream input=getContentResolver().openInputStream(uri)){
            if(input==null)throw new FileNotFoundException();int n;
            while((n=input.read(buffer))!=-1){out.write(buffer,0,n);if(out.size()>1048576)throw new IOException("too large");}
          }
          message.put("name",name==null?"":name).put("text",out.toString("UTF-8"));
        }
      }catch(Exception e){try{message.put("error",true);}catch(org.json.JSONException ignored){}}
      main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaSubtitle && window.__ondaSubtitle("+message.toString()+")",null);});
    }).start();
  }
  @Override protected void onPause(){if(composeSuaOnda!=null)composeSuaOnda.pause();if(ondaLaunch!=null)ondaLaunch.pause();visible=false;if(libraryEngine!=null)libraryEngine.setActive(false);SpectrumTap tap=PlaybackService.audioLabSpectrumTap();if(tap!=null)tap.lease(false);super.onPause();}
  @Override protected void onResume(){super.onResume();if(composeSuaOnda!=null)composeSuaOnda.resume();if(ondaLaunch!=null)ondaLaunch.resume();visible=true;if(libraryEngine!=null)libraryEngine.setActive(true);if(web!=null)web.onResume();if(composePastas!=null)composePastas.resume();if(composeLabs!=null)composeLabs.resume();if(composeSettings!=null)composeSettings.resume();publishState(PlaybackService.snapshot);if(web!=null)web.evaluateJavascript("window.__ondaLibraryResume && window.__ondaLibraryResume()",null);}
  @Override protected void onDestroy(){
    if(ondaLaunch!=null)ondaLaunch.destroy();
    if(composeHome!=null)composeHome.destroy();
    if(composeLibrary!=null)composeLibrary.destroy();
    if(nativeMini!=null)nativeMini.destroy();
    externalReader.shutdownNow();
    if(folderShortcuts!=null)folderShortcuts.close();
    if(libraryEngine!=null)libraryEngine.close();
    if(composePastas!=null)composePastas.destroy();
    if(composePlaylist!=null)composePlaylist.destroy();
    if(composeLabs!=null)composeLabs.destroy();
    if(composeSettings!=null)composeSettings.destroy();
    if(composeHotbar!=null)composeHotbar.destroy();
    if(composeSuaOnda!=null)composeSuaOnda.destroy();
    if(explorer!=null)explorer.close();
    if(vault!=null)vault.close();
    if(musicDiscovery!=null)musicDiscovery.close();
    if(active.get()==this)active.clear();
    if(fileCallback!=null)fileCallback.onReceiveValue(null);
    hideFullscreen();
    if(web!=null){web.removeJavascriptInterface("OndaAndroid");web.destroy();web=null;}
    super.onDestroy();
  }

  private final class Bridge {
    @JavascriptInterface public boolean nativePlayerChromeAvailable(){return nativeMini!=null;}
    @JavascriptInterface public void nativePlayerChrome(String raw){if(nativeMini!=null)nativeMini.update(raw);try{JSONObject value=new JSONObject(raw);nativePlayerOrigin=value.optString("origin","Onda Player");nativePlayerOptions=value.optJSONObject("options")==null?"{}":value.optJSONObject("options").toString();}catch(Exception ignored){}}
    @JavascriptInterface public void nativePlayerSelection(String raw){if(raw!=null&&raw.length()<200000)try{NativePlayerSession.get(MainActivity.this).select(new JSONObject(raw));}catch(Exception ignored){}}
    @JavascriptInterface public String playerLibrary(String operation,String payload){return PlayerLibraryStore.get(MainActivity.this).command(operation,payload==null?"{}":payload);}
    @JavascriptInterface public boolean nativeLaunchAvailable(){return ondaLaunch!=null;}
    @JavascriptInterface public void nativeLaunchConfigure(boolean animations,boolean launch,boolean reduced){main.post(()->{if(ondaLaunch!=null)ondaLaunch.configure(animations,launch,reduced);});}
    @JavascriptInterface public void nativeLaunchSkip(){main.post(()->{if(ondaLaunch!=null)ondaLaunch.skipAnimation();});}
    @JavascriptInterface public void nativeLaunchReady(boolean needsHome){main.post(()->{
      if(web==null||ondaLaunch==null)return;
      web.postVisualStateCallback(0,new WebView.VisualStateCallback(){
        @Override public void onComplete(long requestId){if(ondaLaunch!=null)ondaLaunch.contentReady(needsHome);}
      });
    });}
    @JavascriptInterface public boolean composeHomeAvailable(){return composeHome!=null;}
    @JavascriptInterface public void composePastasMembership(String json){if(composePastas!=null&&json!=null)composePastas.membership(json);}
    @JavascriptInterface public void composePastasAuthorize(){if(composePastas!=null)composePastas.authorize();}
    @JavascriptInterface public void composePastasPermission(){if(composePastas!=null)composePastas.permission();}
    @JavascriptInterface public boolean composePastasAvailable(){return composePastas!=null;}
    @JavascriptInterface public boolean composePlaylistAvailable(){return composePlaylist!=null;}
    @JavascriptInterface public boolean nativeSuaOndaAvailable(){return composeSuaOnda!=null;}
    @JavascriptInterface public void nativeSuaOndaOpen(String json){if(composeSuaOnda!=null&&json!=null)composeSuaOnda.open(json);}
    @JavascriptInterface public void nativeSuaOndaSummary(){if(composeSuaOnda!=null)composeSuaOnda.summary();}
    @JavascriptInterface public void nativeSuaOndaClose(){main.post(()->{if(composeSuaOnda!=null)composeSuaOnda.back();});}
    @JavascriptInterface public boolean composeHotbarAvailable(){return composeHotbar!=null;}
    @JavascriptInterface public void composeHotbarUpdate(String json){if(composeHotbar!=null&&json!=null)composeHotbar.update(json);}
    @JavascriptInterface public boolean composeSettingsAvailable(){return composeSettings!=null;}
    @JavascriptInterface public void composeSettingsUpdate(String json){if(composeSettings!=null&&json!=null)composeSettings.update(json);}
    @JavascriptInterface public String settingsV2(){return OndaSettings.INSTANCE.snapshot(MainActivity.this).toString();}
    @JavascriptInterface public void widgetShelf(String json){if(json!=null&&json.length()<65536)OndaWidgetStyle.INSTANCE.saveShelf(MainActivity.this,json);}
    @JavascriptInterface public synchronized String consumeWidgetShelf(){String value=pendingShelf;pendingShelf=null;return value==null?"":value;}
    @JavascriptInterface public void restoreLibraryFolder(String request,String uri){
      if(!validId(request)||uri==null||uri.length()>=8192)return;
      if(!ExcludedFolders.INSTANCE.readable(MainActivity.this,uri)){libraryEngine.error(request,"O Android não guarda mais o acesso a esta pasta. Use Adicionar pasta.");return;}
      libraryEngine.addFolder(request,Uri.parse(uri));
    }
    @JavascriptInterface public boolean composeLabsAvailable(){return composeLabs!=null;}
    @JavascriptInterface public void composeLabsOpen(String json){if(composeLabs!=null&&json!=null)composeLabs.open(json);}
    @JavascriptInterface public void composePlaylistOpen(String json){if(composePlaylist!=null&&json!=null)composePlaylist.open(json);}
    @JavascriptInterface public void composePlaylistResult(String json){if(composePlaylist!=null&&json!=null)composePlaylist.result(json);}
    @JavascriptInterface public void composePastasUpdate(String json){if(composePastas!=null&&json!=null)composePastas.update(json);}
    @JavascriptInterface public void composePastasOpen(String json){if(composePastas!=null&&json!=null)composePastas.open(json);}
    @JavascriptInterface public void composePastasResult(String json){if(composePastas!=null&&json!=null)composePastas.result(json);}
    @JavascriptInterface public boolean composeLibraryAvailable(){return composeLibrary!=null;}
    @JavascriptInterface public void composeLibraryUpdate(String json){if(composeLibrary!=null)composeLibrary.update(json);}
    @JavascriptInterface public void composeLibraryPage(String json){if(composeLibrary!=null)composeLibrary.page(json);}
    @JavascriptInterface public void composeLibraryImage(String json){if(composeLibrary!=null)composeLibrary.image(json);}
    @JavascriptInterface public void composeHomeUpdate(String json){if(composeHome!=null)composeHome.update(json);}
    /** 0.200: tema do celular agora ("dark" ou "light"), para o modo Automático. */
    @JavascriptInterface public String systemTheme(){return MainActivity.systemTheme(getResources().getConfiguration());}
    @JavascriptInterface public void setAppearance(String theme){
      main.post(()->{
        if(NativeSessionStore.setTheme(MainActivity.this,theme))OndaWidgets.updateAll(MainActivity.this);
        WebViewPresentation.applyTheme(getWindow(),root,web,theme);
      });
    }
    @JavascriptInterface public synchronized String consumeExternalOpen(){String value=pendingExternal;pendingExternal=null;return value==null?"":value;}
    // 0.14.15.2: player de vídeo — tela cheia (sem barras), tela acesa e girar.
    @JavascriptInterface public void videoMode(boolean on){main.post(()->applyVideoMode(on));}
    @JavascriptInterface public void videoOrientation(String mode){main.post(()->setRequestedOrientation("landscape".equals(mode)?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:"portrait".equals(mode)?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER));}
    @JavascriptInterface public synchronized boolean consumeOpenPlayer(){boolean requested=openPlayerRequested;openPlayerRequested=false;return requested;}
    @JavascriptInterface public boolean requestWidget(String kind){
      if(!"compact".equals(kind)&&!"large".equals(kind))return false;
      android.appwidget.AppWidgetManager manager=android.appwidget.AppWidgetManager.getInstance(MainActivity.this);
      if(!manager.isRequestPinAppWidgetSupported())return false;
      try{return manager.requestPinAppWidget(new ComponentName(MainActivity.this,"compact".equals(kind)?OndaCompactWidgetProvider.class:OndaWidgetProvider.class),null,null);}catch(RuntimeException e){return false;}
    }
    @JavascriptInterface public String version(){return "1.0.3";}
    // 1.0 beta, Configurações: dados do aparelho só para mostrar e copiar; nada é enviado.
    /** Operação FLAC nativo: formato do arquivo, decodificador, PCM entregue ao Android, caminho e saída. */
    @JavascriptInterface public String playbackDiagnostics(){return PlaybackService.playbackDiagnostics(MainActivity.this);}
    /** Objetivo 2: o mesmo diagnóstico em tela nativa (Compose). */
    @JavascriptInterface public boolean openPlaybackDiagnostics(String theme){return OndaPlaybackDiagnosticsActivity.open(MainActivity.this,theme);}
    /** Objetivo 3: editar informações dentro do arquivo, renomear e excluir (tela Compose). */
    @JavascriptInterface public boolean openMusicFile(String track,String theme){return OndaMusicFileActivity.open(MainActivity.this,track,theme);}
    /** V2: called only after the WebView deletion confirmation. Android retains permission control. */
    @JavascriptInterface public boolean deleteMusicFile(String track,String theme){return OndaMusicFileActivity.deleteFromMenu(MainActivity.this,track,theme);}
    @JavascriptInterface public String deviceInfo(){
      return DeviceInfoSnapshot.read(MainActivity.this);
    }
    @JavascriptInterface public boolean openDeviceInfo(String theme,int trackCount){
      return DeviceInfoNavigator.open(MainActivity.this,theme,trackCount,deviceInfo());
    }
    // 1.0 beta — Biblioteca › Vídeos e player de vídeo.
    @JavascriptInterface public String deviceVideos(){return DeviceVideos.list(MainActivity.this).toString();}
    @JavascriptInterface public String openDeviceVideo(String mediaId){String id=DeviceVideos.register(MainActivity.this,mediaId);return id==null?"":id;}
    @JavascriptInterface public void requestVideoPermission(){main.post(()->{if(DeviceVideos.permitted(MainActivity.this))notifyVideoPermission(true);else requestPermissions(new String[]{DeviceVideos.permission()},51);});}
    @JavascriptInterface public void videoPip(boolean auto,int width,int height){videoPipAuto=auto;if(width>0&&height>0){pipWidth=width;pipHeight=height;}}
    @JavascriptInterface public void enterPip(){main.post(()->enterVideoPip());}
    @JavascriptInterface public float screenBrightness(){
      float value=getWindow().getAttributes().screenBrightness;
      if(value>=0)return value;
      try{return android.provider.Settings.System.getInt(getContentResolver(),android.provider.Settings.System.SCREEN_BRIGHTNESS)/255f;}catch(android.provider.Settings.SettingNotFoundException e){return .5f;}
    }
    @JavascriptInterface public void setScreenBrightness(float level){
      main.post(()->{WindowManager.LayoutParams params=getWindow().getAttributes();params.screenBrightness=level<0?WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE:Math.max(.02f,Math.min(1f,level));getWindow().setAttributes(params);});
    }
    @JavascriptInterface public float mediaVolume(){
      android.media.AudioManager audio=(android.media.AudioManager)getSystemService(Context.AUDIO_SERVICE);if(audio==null)return 0f;
      int max=audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);return max>0?audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)/(float)max:0f;
    }
    @JavascriptInterface public void setMediaVolume(float level){
      android.media.AudioManager audio=(android.media.AudioManager)getSystemService(Context.AUDIO_SERVICE);if(audio==null)return;
      int max=audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
      audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,Math.round(Math.max(0f,Math.min(1f,level))*max),0);
    }
    @JavascriptInterface public void chooseSubtitle(String request){
      if(!validId(request))return;
      main.post(()->{
        pendingSubtitleRequest=request;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(picker,62);}catch(ActivityNotFoundException e){pendingSubtitleRequest=null;readSubtitle(request,null);}
      });
    }
    // Só os dois endereços do projeto; qualquer outro valor é recusado.
    @JavascriptInterface public boolean openLink(String which){
      final String url="repo".equals(which)?"https://github.com/ionatasr0/onda-player":"issues".equals(which)?"https://github.com/ionatasr0/onda-player/issues":null;
      if(url==null)return false;
      main.post(()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(ActivityNotFoundException ignored){}});
      return true;
    }
    @JavascriptInterface public boolean copyText(String text){
      if(text==null||text.isEmpty()||text.length()>4000)return false;
      final String value=text;
      main.post(()->{ClipboardManager clip=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);if(clip!=null)clip.setPrimaryClip(ClipData.newPlainText("Onda",value));});
      return true;
    }
    @JavascriptInterface public boolean composePlayerAvailable(){return true;}
    @JavascriptInterface public boolean openNativePlayer(String theme,String origin){return launchNativePlayer(theme,origin,"{}");}
    @JavascriptInterface public boolean openComposePlayer(String theme,String origin,String options){
      if(!composePlayerAvailable())return false;
      return launchNativePlayer(theme,origin,options);
    }
    private synchronized boolean launchNativePlayer(String theme,String origin,String options){
      if(nativePlayerOpen)return true;
      final JSONObject prefs;
      try{prefs=new JSONObject(options!=null&&options.length()<200000?options:"{}");}catch(org.json.JSONException e){return false;}
      nativePlayerOpen=true;
      main.post(()->{
        try{if(nativeMini!=null)nativeMini.prepareHandoff();startActivityForResult(new Intent(MainActivity.this,OndaPlayerActivity.class)
          .putExtra("theme",OndaTheme.clean(theme)).putExtra("motion",prefs.optBoolean("motion",true))
          .putExtra("coverStyle",prefs.optString("coverStyle","cover")).putExtra("queue",prefs.optBoolean("queue")).putExtra("background",prefs.optString("background","dynamic")).putExtra("track",prefs.optJSONObject("track")==null?"{}":prefs.optJSONObject("track").toString())
          .putExtra("origin",origin==null?"Onda Player":origin.substring(0,Math.min(origin.length(),120))),81);}
        catch(ActivityNotFoundException|SecurityException e){nativePlayerOpen=false;web.evaluateJavascript("window.__ondaComposePlayerFailed?.()",null);}
      });return true;
    }
    @JavascriptInterface public String listeningHistory(){return NativeSessionStore.listeningHistory(MainActivity.this).toString();}
    @JavascriptInterface public void inspectMusicFormats(String requestId,String ids){if(validId(requestId)&&ids!=null&&ids.length()<1000000)musicDiscovery.inspectFormats(requestId,ids);}
    @JavascriptInterface public String audioLabSettings(){return PlaybackService.audioLabSnapshot(MainActivity.this);}
    @JavascriptInterface public String audioLabPresets(String operation,String payload){return DspPresetStore.command(MainActivity.this,operation,payload);}
    @JavascriptInterface public String audioLabSpectrum(boolean enabled){
      SpectrumTap tap=PlaybackService.audioLabSpectrumTap();if(tap==null)return "null";tap.lease(enabled&&visible);
      if(!enabled||!visible)return "null";
      SpectrumTap.Window window=tap.latest();if(window==null)return "null";
      try{
        org.json.JSONArray samples=new org.json.JSONArray();for(short sample:window.samples)samples.put((int)sample);
        return new JSONObject().put("rate",window.rate).put("frame",window.frame).put("samples",samples).toString();
      }catch(org.json.JSONException ignored){return "null";}
    }
    @JavascriptInterface public String equalizerSettings(){return NativeEqualizer.snapshot(MainActivity.this);}
    /** 0.14.2.1: Aleatório/Favoritar tocados na notificação desde a última leitura (uma vez só). */
    @JavascriptInterface public String consumeNativeModes(){
      String queue=PlaybackService.instance!=null?PlaybackService.queueSnapshot:NativeSessionStore.read(MainActivity.this).queue.toString();
      return NativeModeStore.consume(MainActivity.this,queue);
    }
    /** Temporizador pedido antes do primeiro play (o serviço ainda não existe). */
    @JavascriptInterface public String pendingSleep(){
      if(PlaybackService.instance!=null)return "null";
      long deadline=PlaybackService.pendingSleepDeadline;
      try{
        if(deadline>0)return new JSONObject().put("mode","time").put("remaining",PlayerModesPolicy.remainingSeconds(android.os.SystemClock.elapsedRealtime(),deadline)).toString();
        if(PlaybackService.pendingSleepAfterTrack)return new JSONObject().put("mode","track").toString();
      }catch(org.json.JSONException ignored){}
      return "null";
    }
    /** 0.14.2.4: velocidade guardada (vale também antes de o serviço nascer). */
    /** 0.200: pasta de cada música (só leitura), em segundo plano; responde em window.__ondaFolders. */
    @JavascriptInterface public void resolveFolders(String request,String idsJson){
      if(!validId(request)||idsJson==null||idsJson.length()>400_000)return;
      new Thread(()->{
        JSONObject folders;try{folders=NativeFolders.resolve(MainActivity.this,new org.json.JSONArray(idsJson));}catch(Exception e){folders=new JSONObject();}
        String message;try{message=new JSONObject().put("requestId",request).put("folders",folders).toString();}catch(Exception e){return;}
        main.post(()->{if(web!=null)web.evaluateJavascript("window.__ondaFolders && window.__ondaFolders("+message+")",null);});
      },"onda-folders").start();
    }
    @JavascriptInterface public double playbackSpeed(){return PlaybackService.speed(MainActivity.this);}
    // Operação Labs 29/10: modo do tom (Slowed/Speed Up) e qual build está rodando (só a Labs reorganiza o Labs).
    @JavascriptInterface public String speedMode(){return AudioPreferences.pitchMode(MainActivity.this);}
    @JavascriptInterface public String buildFlavor(){return OndaFlavor.NAME;}
    /** 0.200: Forçar volume e fade (valem antes de o serviço nascer). */
    @JavascriptInterface public String audioExtras(){try{return new JSONObject().put("boost",PlaybackService.boost(MainActivity.this)).put("fade",PlaybackService.fadeEnabled(MainActivity.this)).put("fadeMs",PlaybackService.fadeMs(MainActivity.this)).toString();}catch(Exception e){return "{}";}}
    @JavascriptInterface public String snapshot(){
      // Configurações 2.0 › "Retomar a última música" desligado: o app abre sem a faixa e a posição anteriores.
      if(PlaybackService.instance==null&&!OndaSettings.INSTANCE.flag(MainActivity.this,OndaSettings.INSTANCE.getRESUME_LAST()))return "{}";
      if(PlaybackService.instance==null)return NativeSessionStore.snapshot(MainActivity.this);
      try{return new JSONObject(PlaybackService.snapshot).put("queue",new org.json.JSONArray(PlaybackService.queueSnapshot)).toString();}catch(Exception e){return "{}";}
    }
    @JavascriptInterface public String consumeExplorerFolder(){return folderShortcuts==null?"":folderShortcuts.consume();}
    @JavascriptInterface public void explorerPinShortcut(String request,String item){if(validId(request)&&item!=null&&item.length()<65536)folderShortcuts.pin(request,item);}
    @JavascriptInterface public void explorerReconnectShortcut(String request,String id,String item){if(validId(request)&&id!=null&&id.length()<80&&item!=null&&item.length()<65536)folderShortcuts.reconnect(request,id,item);}
    @JavascriptInterface public void explorerRoots(String request){if(validId(request))explorer.roots(request);}
    @JavascriptInterface public void explorerReleasePreview(String json){
      if(json==null||json.length()>100000)return;
      try{Set<String> queued=new HashSet<>();org.json.JSONArray live=new org.json.JSONArray(PlaybackService.queueSnapshot);for(int i=0;i<live.length();i++){org.json.JSONObject item=live.optJSONObject(i);if(item!=null)queued.add(item.optString("id"));}org.json.JSONArray ids=new org.json.JSONArray(json);for(int i=0;i<ids.length();i++){String id=ids.optString(i);if(!queued.contains(id))ExternalOpen.release(id);}}catch(Exception ignored){}
    }
    @JavascriptInterface public void explorerAck(String request){explorer.acknowledgeList(request);}
    @JavascriptInterface public void explorerCancelList(String request){explorer.cancelList(request);}
    @JavascriptInterface public void explorerSavedFolders(String request,String action,String item){if(validId(request)&&item!=null&&item.length()<65536)explorer.savedFolders(request,action,item);}
    @JavascriptInterface public void explorerList(String request,String location){if(validId(request)&&location!=null&&location.length()<16384)explorer.list(request,location);}
    @JavascriptInterface public void explorerImport(String request,String nodes,boolean recursive,boolean flac){if(!validId(request))return;if(nodes==null||nodes.length()>=2000000){explorer.error(request,"Seleção muito grande. Importe a pasta ou divida os arquivos em lotes menores.");return;}explorer.importNodes(request,nodes,recursive,flac);}
    /** 1.0.3: estrela na pasta = adição rápida (sem SHA-256 do arquivo inteiro). */
    @JavascriptInterface public void explorerAddQuick(String request,String nodes,boolean recursive,boolean flac){if(!validId(request))return;if(nodes==null||nodes.length()>=2000000){explorer.error(request,"Seleção muito grande. Adicione a pasta ou divida os arquivos em lotes menores.");return;}explorer.addQuick(request,nodes,recursive,flac);}
    @JavascriptInterface public void explorerValidate(String request,String ids){if(validId(request)&&ids!=null&&ids.length()<1000000)explorer.validate(request,ids);}
    @JavascriptInterface public boolean explorerLink(String target,String candidate,String hash){
      if(!validId(target)||!validId(candidate)||hash==null)return false;
      JSONObject r=NativeMusicFiles.record(MainActivity.this,candidate);
      if(r==null||!hash.equals(r.optString("contentHash"))||NativeMusicFiles.checkedUri(MainActivity.this,r)==null)return false;
      JSONObject old=NativeMusicFiles.record(MainActivity.this,target);
      if(!target.equals(candidate)&&(old==null||!hash.equals(old.optString("contentHash"))))return false;
      try{r.put("id",target);return NativeMusicFiles.register(MainActivity.this,r);}catch(Exception e){return false;}
    }
    @JavascriptInterface public void explorerPlaybackStart(String token){if(token!=null&&token.length()<=68)ExplorerPlaybackTrace.begin(token);}
    @JavascriptInterface public void explorerPreviewTimed(String request,String nodes,String token){if(validId(request)&&nodes!=null&&nodes.length()<4000000)explorer.preview(request,nodes,token==null?"":token);}
    @JavascriptInterface public void explorerPreview(String request,String nodes){if(validId(request)&&nodes!=null&&nodes.length()<4000000)explorer.preview(request,nodes);}
    @JavascriptInterface public void explorerCancel(){explorer.cancel();}
    @JavascriptInterface public void explorerPermission(String request){if(!validId(request))return;main.post(()->{
      if(NativeMusicFiles.permitted(MainActivity.this)){explorer.roots(request);return;}
      if(pendingExplorerPermission!=null){explorer.error(request,"Conclua o pedido de permissão anterior.");return;}
      pendingExplorerPermission=request;requestPermissions(new String[]{NativeMusicFiles.permission()},50);
    });}
    @JavascriptInterface public void explorerChooseTree(String request){if(!validId(request))return;main.post(()->{
      if(pendingExplorerTree!=null){explorer.error(request,"Conclua a seleção anterior.");return;}
      pendingExplorerTree=request;Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
      picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
      picker.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
      try{startActivityForResult(picker,49);}catch(ActivityNotFoundException e){pendingExplorerTree=null;explorer.error(request,"Seletor de pastas indisponível neste Android.");}
    });}
    @JavascriptInterface public void configureCatalogDiscovery(boolean enabled){libraryEngine.configureDiscovery(enabled);}
    @JavascriptInterface public void acknowledgeLibraryChanges(String sequence){try{String[] range=sequence.split(":",2);if(range.length==2)libraryEngine.ack(Long.parseLong(range[0]),Long.parseLong(range[1]));}catch(NumberFormatException ignored){}}
    @JavascriptInterface public void libraryStatus(String request){if(validId(request))libraryEngine.status(request);}
    @JavascriptInterface public void syncLibrary(String request,boolean force,boolean launch){if(validId(request))libraryEngine.sync(request,force,launch);}
    @JavascriptInterface public void configureLibrary(String request,boolean automatic,boolean recursive){if(validId(request))libraryEngine.configure(request,automatic,recursive);}
    @JavascriptInterface public void removeLibraryFolder(String request,String uri){if(validId(request)&&uri!=null&&uri.length()<8192)libraryEngine.removeFolder(request,uri);}
    @JavascriptInterface public void cancelLibrarySync(){libraryEngine.cancel();}
    @JavascriptInterface public void addLibraryFolder(String request){
      if(!validId(request))return;
      main.post(()->{
        if(pendingLibraryFolder!=null){libraryEngine.error(request,"Conclua a seleção de pasta anterior.");return;}
        pendingLibraryFolder=request;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        picker.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{startActivityForResult(picker,46);}catch(ActivityNotFoundException e){pendingLibraryFolder=null;libraryEngine.error(request,"O seletor nativo de pastas não está disponível neste Android.");}
      });
    }
    @JavascriptInterface public boolean musicPermitted(){return NativeMusicFiles.permitted(MainActivity.this);}
    @JavascriptInterface public String libraryScope(){return NativeMusicFiles.wholeDevice(MainActivity.this)?"device":"folders";}
    @JavascriptInterface public boolean setLibraryScope(String scope){boolean changed=!libraryScope().equals(scope);boolean saved=NativeMusicFiles.setScope(MainActivity.this,scope);if(saved&&changed)libraryEngine.storageChanged();return saved;}
    @JavascriptInterface public void scanMusic(String requestId,boolean flacOnly){
      if(!validId(requestId))return;
      main.post(()->{
        if(NativeMusicFiles.permitted(MainActivity.this)||!NativeMusicFiles.readableTrees(MainActivity.this).isEmpty()){musicDiscovery.scan(requestId,flacOnly);return;}
        if(pendingMusicRequest!=null){musicDiscovery.error(requestId,"busy","Conclua o pedido de permissão anterior.");return;}
        pendingMusicRequest=requestId;pendingMusicFlac=flacOnly;
        requestPermissions(new String[]{NativeMusicFiles.permission()},43);
      });
    }
    @JavascriptInterface public void scanMusicFolder(String requestId,boolean flacOnly){
      if(!validId(requestId))return;
      main.post(()->{
        if(pendingFolderRequest!=null){musicDiscovery.error(requestId,"busy","Conclua a seleção de pasta anterior.");return;}
        pendingFolderRequest=requestId;pendingFolderFlac=flacOnly;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        Uri initial=MusicStorage.initialSdMusic(MainActivity.this);
        if(initial!=null)picker.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,initial);
        try{startActivityForResult(picker,44);}catch(ActivityNotFoundException e){pendingFolderRequest=null;musicDiscovery.error(requestId,"picker_unavailable","O seletor de pastas não está disponível. Use Escolher arquivos.");}
      });
    }
    @JavascriptInterface public void pickMusicFiles(String requestId,boolean flacOnly,boolean videos){
      if(!validId(requestId))return;
      main.post(()->{
        if(pendingDocumentsRequest!=null){musicDiscovery.error(requestId,"busy","Conclua a seleção anterior.");return;}
        // 0.14.15.2: "Escolher vídeos" (Biblioteca → Vídeos) pede só vídeo; o resto do app continua só com áudio.
        boolean onlyVideos=videos&&!flacOnly;
        pendingDocumentsRequest=requestId;pendingDocumentsFlac=flacOnly;pendingDocumentsVideos=onlyVideos;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);picker.addCategory(Intent.CATEGORY_OPENABLE);picker.setType("*/*");
        // File providers can report FLAC as audio/mpeg. The signature probe applies
        // the user's FLAC filter after selection, before the review or any addition.
        picker.putExtra(Intent.EXTRA_MIME_TYPES,onlyVideos?new String[]{"video/*"}:new String[]{"audio/*","application/ogg","application/octet-stream"});
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);picker.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(picker,45);}catch(ActivityNotFoundException e){pendingDocumentsRequest=null;musicDiscovery.error(requestId,"picker_unavailable","O seletor de arquivos do Android não está disponível.");}
      });
    }
    @JavascriptInterface public void cancelMusicScan(String requestId){
      if(!validId(requestId))return;musicDiscovery.cancel(requestId);
      main.post(()->{musicDiscovery.cancel(requestId);if(requestId.equals(pendingMusicRequest))pendingMusicRequest=null;if(requestId.equals(pendingFolderRequest))pendingFolderRequest=null;if(requestId.equals(pendingDocumentsRequest))pendingDocumentsRequest=null;});
    }
    @JavascriptInterface public void resolveMusic(String requestId,String tokens){
      if(validId(requestId)&&tokens!=null&&tokens.length()<2000000)musicDiscovery.resolve(requestId,tokens);
    }
    @JavascriptInterface public boolean hasTrack(String id){return hasPlayableTrack(MainActivity.this,id);}
    @JavascriptInterface public boolean commitLinkedTrack(String id){
      if(!validId(id)||!NativeMusicFiles.commitLink(MainActivity.this,id))return false;
      main.post(()->{PlaybackService service=PlaybackService.instance;if(service==null||!service.usesLegacySource(id))NativeMusicFiles.cleanupCommitted(MainActivity.this,id);});return true;
    }
    @JavascriptInterface public String storageReport(){
      try{long bytes=0;int count=0;org.json.JSONArray ids=new org.json.JSONArray();File folder=new File(getFilesDir(),"music");File[] files=folder.listFiles();if(files!=null)for(File file:files)if(file.isFile()){bytes+=file.length();count++;String name=file.getName();if(name.endsWith(".media"))ids.put(name.substring(0,name.length()-6));}
        return new JSONObject().put("legacyFiles",count).put("legacyBytes",bytes).put("legacyIds",ids).toString();
      }catch(Exception e){return "{}";}
    }
    @JavascriptInterface public void removeTrack(String id) {
      if(!validId(id))return;NativeMusicFiles.forget(MainActivity.this,id);musicFile(MainActivity.this,id).delete();artFile(MainActivity.this,id).delete();
      OndaVault.forget(MainActivity.this,id); // A música saiu da biblioteca: a cópia do Vault não fica órfã.
      try{PlayerLibraryStore.get(MainActivity.this).command("track-patch",new JSONObject().put("id",id).put("deleted",true).toString());}catch(org.json.JSONException ignored){}
    }
    // Sua Onda: estatísticas locais. Nada sai do aparelho.
    @JavascriptInterface public String listeningStats(String period){return ListeningStats.get(MainActivity.this).report(period==null?"month":period).toString();}
    @JavascriptInterface public boolean clearListeningStats(){ListeningStats.get(MainActivity.this).clear(MainActivity.this);return true;}
    // Onda Vault. Cópias iniciadas somente pelo usuário; o original nunca é alterado.
    @JavascriptInterface public String vaultReport(){return OndaVault.report(MainActivity.this).toString();}
    @JavascriptInterface public void vaultSave(String request,String tracks){
      if(!validId(request)||tracks==null||tracks.length()>4000000)return;
      try{vault.save(request,new org.json.JSONArray(tracks));}catch(org.json.JSONException e){}
    }
    @JavascriptInterface public void vaultCancel(){vault.cancel();}
    @JavascriptInterface public String vaultRemove(String ids){
      try{return OndaVault.remove(MainActivity.this,new org.json.JSONArray(ids==null?"[]":ids)).toString();}catch(org.json.JSONException e){return OndaVault.report(MainActivity.this).toString();}
    }
    @JavascriptInterface public void saveArtwork(String id,String encoded) {
      if(!validId(id)||encoded==null||encoded.length()>1000000)return;
      try {File file=artFile(MainActivity.this,id);file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){out.write(Base64.decode(encoded,Base64.DEFAULT));}}catch(Exception ignored){}
    }
    @JavascriptInterface public void command(String json) {
      if(json==null)return;
      try{if(json.contains("\"explorerTrace\"")){JSONObject trace=new JSONObject(json);if("play".equals(trace.optString("action")))ExplorerPlaybackTrace.command(trace.optString("explorerTrace"),trace.optDouble("webTapToCommandMs",Double.NaN));}}catch(org.json.JSONException ignored){}
      main.post(()->{
        try {
          JSONObject data=new JSONObject(json);String action=data.optString("action");
          if("audioLab".equals(action)&&json.length()>16384)return;
          if(action.equals("audioLab")){
            if(PlaybackService.instance!=null)PlaybackService.instance.handle(data);
            else try{DspConfigStore.command(MainActivity.this,data);publishAudioLab(PlaybackService.audioLabSnapshot(MainActivity.this));}
            catch(IllegalArgumentException e){publishAudioLab(DspConfigStore.errorSnapshot(MainActivity.this,null,e.getMessage()));}
          }else if(action.equals("equalizer")){
            NativeEqualizer.save(MainActivity.this,data.optJSONObject("settings"));
            if(PlaybackService.instance!=null)PlaybackService.instance.handle(data);
            else publishEqualizer(NativeEqualizer.snapshot(MainActivity.this));
          }else if(action.equals("play")) {
            if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},42);
            // Serviço já existe: comando direto (o app está na tela; o Media3 entra em primeiro plano ao tocar).
            if(PlaybackService.instance!=null)PlaybackService.instance.handle(data);
            else startForegroundService(PlaybackIntents.command(MainActivity.this,"play").putExtra("payload",json));
          }else if(PlaybackService.instance!=null)PlaybackService.instance.handle(data);
          else if(action.equals("video")){NativeSessionStore.selectVideo(MainActivity.this,data);OndaWidgets.updateAll(MainActivity.this);}
          else if(action.equals("normalize"))PlaybackService.setNormalization(MainActivity.this,data.optBoolean("enabled",true));
          else if(action.equals("speed"))PlaybackService.setSpeed(MainActivity.this,(float)data.optDouble("value",1));
          else if(action.equals("boost"))PlaybackService.setBoost(MainActivity.this,(float)data.optDouble("value",1));
          else if(action.equals("fade"))PlaybackService.setFade(MainActivity.this,data.optBoolean("enabled",false),data.optLong("ms",FadePolicy.DEFAULT_MS));
          // Operação FLAC nativo: o ajuste vale mesmo antes de o serviço existir (antes ficava perdido).
          else if(action.equals("hires"))AudioPreferences.setHiRes(MainActivity.this,data.optBoolean("enabled",false));
          else if(action.equals("sleep")){
            // 0.14.2.1: temporizador escolhido antes do primeiro play; o serviço aplica quando nascer.
            String mode=data.optString("mode");
            PlaybackService.pendingSleepAfterTrack="track".equals(mode);
            PlaybackService.pendingSleepDeadline="time".equals(mode)?PlayerModesPolicy.deadline(android.os.SystemClock.elapsedRealtime(),data.optLong("minutes")):0;
          }
        }catch(Exception ignored){}
      });
    }
  }
}




