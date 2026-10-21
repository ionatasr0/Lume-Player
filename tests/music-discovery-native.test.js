import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,readFile,rm} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const root=fileURLToPath(new URL('../',import.meta.url));
test('native scope and exclusion rules reject sibling roots, traversal, recordings and messaging audio',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-scan-test-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,path.join(root,'app/src/main/java/com/interbus/ondaplayer/MusicScanPolicy.java'),path.join(root,'tests/java/MusicScanPolicyTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.MusicScanPolicyTest'],{encoding:'utf8'}),/passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('native integration requests read-only audio access and retains scoped references across sessions',async()=>{
  const [manifest,scan,registry,player]=await Promise.all(['app/src/main/AndroidManifest.xml','app/src/main/java/com/interbus/ondaplayer/AndroidMusicDiscovery.java','app/src/main/java/com/interbus/ondaplayer/NativeMusicFiles.java','app/src/main/java/com/interbus/ondaplayer/PlaybackService.java'].map(file=>readFile(path.join(root,file),'utf8')));
  assert.match(manifest,/READ_MEDIA_AUDIO/);assert.match(manifest,/READ_EXTERNAL_STORAGE" android:maxSdkVersion="32"/);assert.doesNotMatch(manifest,/MANAGE_EXTERNAL_STORAGE/);
  // 0.14.2.4: gravação só no Android 8–9 e só para criar arquivos do próprio Onda (Imagens/Onda, Música/Onda).
  assert.deepEqual(manifest.match(/WRITE_EXTERNAL_STORAGE[^>]*/g)||[],['WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="28" /']);
  assert.match(scan,/"Music\/%"/);assert.match(scan,/"Download\/%"/);assert.match(scan,/RELATIVE_PATH/);assert.match(scan,/MediaStore\.Audio\.Media\.getContentUri/);assert.match(scan,/newSingleThreadExecutor/);
  assert.doesNotMatch(scan+registry,/getContentResolver\(\)\.(delete|update|insert)\(/);
  assert.match(registry,/getSharedPreferences/);assert.match(registry,/mediaStoreVersion/);assert.match(registry,/MusicScanPolicy.allowedPath/);
  const source=await readFile(path.join(root,'app/src/main/java/com/interbus/ondaplayer/OndaAudioController.java'),'utf8');
  assert.match(source,/NativeMusicFiles.uri\(context,id\)/);assert.match(source,/spec\.withUri\(source\)/);assert.doesNotMatch(source,/copyFile|openOutputStream/);
});
test('mounted volume plan includes every SD card and never fabricates primary-only storage',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-sd-plan-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,path.join(root,'app/src/main/java/com/interbus/ondaplayer/MusicDiscoveryPlan.java'),path.join(root,'tests/java/MusicDiscoveryPlanTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.MusicDiscoveryPlanTest'],{encoding:'utf8'}),/passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('unindexed SD folders use a persistent read-only tree grant and retain access independently of broad audio permission',async()=>{
  const read=file=>readFile(path.join(root,'app/src/main/java/com/interbus/ondaplayer/',file),'utf8');
  const [storage,activity,scanner,registry]=await Promise.all(['MusicStorage.java','MainActivity.java','AndroidMusicDiscovery.java','NativeMusicFiles.java'].map(read));
  assert.match(storage,/getExternalVolumeNames/);assert.match(scanner,/for\(String volume:MusicStorage\.volumes/);
  assert.match(scanner,/getContentUri\(volume\)/);assert.match(activity,/ACTION_OPEN_DOCUMENT_TREE/);
  assert.match(activity,/takePersistableUriPermission\(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION\)/);assert.match(registry,/getPersistedUriPermissions/);
  assert.match(scanner,/buildChildDocumentsUriUsingTree/);assert.match(scanner,/MusicScanPolicy.withinTree/);
  assert.ok(registry.indexOf('return checkedDocument')<registry.indexOf('||!permitted(c)'), 'tree references cannot depend on READ_MEDIA_AUDIO');
  assert.doesNotMatch(activity.slice(activity.indexOf('public void scanMusicFolder'),activity.indexOf('public void cancelMusicScan')),/FLAG_GRANT_WRITE_URI_PERMISSION/);
  assert.doesNotMatch(scanner,/setDataSource\(MainActivity\.musicFile|new FileOutputStream\(.*music/);
});
