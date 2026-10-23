import test from 'node:test';
import assert from 'node:assert/strict';
import {parseSubtitles,cueAt,gestureKind,seekTarget,nextFit,clampLevel,FIT_MODES} from '../app/src/main/assets/www/android-video.js';
import {resolutionLabel,cleanDeviceVideos,sortVideos,filterVideos,videoFolders,deviceVideoMeta,sizeLabel,videoFormat} from '../app/src/main/assets/www/videos-beta.js';

test('subtitles: SRT and VTT cues, tags removed, invalid blocks skipped',()=>{
  const srt=parseSubtitles('﻿1\r\n00:00:01,500 --> 00:00:03,000\r\nOlá <b>mundo</b>\r\n\r\n2\r\n00:00:04,000 --> 00:00:05,250\r\nSegunda\nlinha\r\n\r\nquebrado\r\n');
  assert.deepEqual(srt,[{start:1.5,end:3,text:'Olá mundo'},{start:4,end:5.25,text:'Segunda\nlinha'}]);
  const vtt=parseSubtitles('WEBVTT\n\n00:01.000 --> 00:02.500 align:start\n{\\an8}Topo\n');
  assert.deepEqual(vtt,[{start:1,end:2.5,text:'Topo'}]);
  assert.equal(cueAt(srt,2).text,'Olá mundo');assert.equal(cueAt(srt,3.5),null);assert.equal(cueAt(srt,4.1).text,'Segunda\nlinha');
  assert.deepEqual(parseSubtitles('00:00:05,000 --> 00:00:04,000\nvolta'),[]);
});
test('gestures: direction decides brightness, volume or seek',()=>{
  assert.equal(gestureKind(4,6,10,400),null);
  assert.equal(gestureKind(2,-40,100,400),'brightness');assert.equal(gestureKind(2,40,300,400),'volume');assert.equal(gestureKind(40,10,300,400),'seek');
  assert.equal(seekTarget(10,200,400,120),55);assert.equal(seekTarget(10,-400,400,120),0);assert.equal(seekTarget(100,400,400,120),120);
  assert.equal(clampLevel(1.4),1);assert.equal(clampLevel(-1),0);
  assert.equal(nextFit('contain').label,'Preencher');assert.equal(nextFit('cover').label,'Original');assert.equal(nextFit('none').label,'Ajustar');assert.equal(FIT_MODES.length,3);
});
test('device videos: only valid MediaStore ids, labels from real metadata',()=>{
  const data=cleanDeviceVideos(JSON.stringify({permission:true,items:[{mediaId:'7',title:'Praia',fileName:'praia.mp4',folder:'Câmera',duration:95,width:1920,height:1080,fileSize:38000000,addedAt:3},{mediaId:'../x',title:'mal'},{mediaId:'8',fileName:'clipe.webm',folder:'Download',duration:30,width:640,height:360,addedAt:9}]}));
  assert.equal(data.permission,true);assert.equal(data.items.length,2);
  assert.equal(data.items[0].poster,'native-video-thumb/7.jpg');assert.equal(data.items[1].title,'clipe.webm');
  assert.equal(deviceVideoMeta(data.items[0]),'Câmera · 1080p · MP4 · 36,2 MB');
  assert.deepEqual(sortVideos(data.items,'recent').map(v=>v.mediaId),['8','7']);assert.deepEqual(sortVideos(data.items,'duration').map(v=>v.mediaId),['7','8']);
  assert.deepEqual(filterVideos(data.items,{folder:'Download'}).map(v=>v.mediaId),['8']);assert.deepEqual(filterVideos(data.items,{query:'praia'}).map(v=>v.mediaId),['7']);
  assert.deepEqual(videoFolders(data.items),[{name:'Câmera',count:1},{name:'Download',count:1}]);
  assert.deepEqual(cleanDeviceVideos('{oops'),{permission:false,error:false,items:[]});
  assert.equal(resolutionLabel(3840,2160),'4K');assert.equal(resolutionLabel(1080,1920),'1080p');assert.equal(resolutionLabel(0,0),'');
  assert.equal(sizeLabel(3*1073741824),'3,0 GB');assert.equal(videoFormat({mime:'video/mp4'}),'MP4');
});
