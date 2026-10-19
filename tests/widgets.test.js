import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
const root=fileURLToPath(new URL('../',import.meta.url));
test('native widget actions preserve the shared transport, bookmarks and limited refresh policy',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-widget-test-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-encoding','UTF-8','-d',target,path.join(root,'app/src/main/java/com/interbus/ondaplayer/WidgetPlaybackPolicy.java'),path.join(root,'tests/java/WidgetPlaybackPolicyTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.WidgetPlaybackPolicyTest'],{encoding:'utf8'}),/passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('both widget sizes use supported RemoteViews, private transport and no periodic job',()=>{
  assert.match(execFileSync('python3',[path.join(root,'tests/check_widgets.py')],{encoding:'utf8'}),/verified/);
});
