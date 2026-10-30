from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parent.parent/'app/src/main'
a='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(root/'AndroidManifest.xml').getroot()
providers=[r for r in manifest.findall('application/receiver') if 'WidgetProvider' in r.get(a+'name','')]
assert len(providers)==5
ids={'widget_root','widget_information','widget_cover','widget_status','widget_title','widget_artist','widget_previous','widget_play','widget_next','widget_progress'}
allowed={'FrameLayout','LinearLayout','ImageView','ImageButton','TextView','ProgressBar'}
shelf={'widget_root','widget_bg','widget_shelf_1','widget_shelf_2','widget_shelf_3','widget_shelf_4'}
for receiver in providers:
 assert receiver.get(a+'exported')=='false'
 assert any(action.get(a+'name')=='android.appwidget.action.APPWIDGET_UPDATE' for action in receiver.findall('intent-filter/action'))
 metadata=receiver.find('meta-data');assert metadata.get(a+'name')=='android.appwidget.provider'
 info=ET.parse(root/'res'/ (metadata.get(a+'resource')[1:]+'.xml')).getroot()
 assert info.get(a+'updatePeriodMillis')=='0','Adding and resizing widgets cannot schedule autoplay or a polling service'
 assert info.get(a+'targetCellWidth')==('2' if 'Small' in receiver.get(a+'name') else '4')
 layout=ET.parse(root/'res'/ (info.get(a+'initialLayout')[1:]+'.xml')).getroot()
 found={node.get(a+'id','').split('/')[-1] for node in layout.iter()}
 assert (shelf if 'Shelf' in receiver.get(a+'name') else ids|{'widget_bg'})<=found
 for node in layout.iter():
  assert node.tag in allowed, f'{node.tag} cannot be inflated by the launcher'
  if node.tag=='ImageButton':assert node.get(a+'contentDescription') and node.get(a+'scaleType')=='fitCenter'
 if 'Shelf' in receiver.get(a+'name'):continue
 play=next(node for node in layout.iter() if node.get(a+'id','').endswith('/widget_play'))
 assert play.get(a+'layout_width')==play.get(a+'layout_height'),'Play must remain circular'
service=manifest.find('application/service')
assert service.get(a+'name')=='.PlaybackService' and service.get(a+'exported')=='true'
assert service.find("intent-filter/action[@"+a+"name='androidx.media3.session.MediaSessionService']") is not None
assert service.get(a+'foregroundServiceType')=='mediaPlayback'
assert manifest.find("uses-permission[@"+a+"name='android.permission.INTERNET']") is None
print('Five private providers, supported RemoteViews, shared controls, circular play and event-driven updates verified.')
