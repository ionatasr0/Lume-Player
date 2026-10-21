#!/usr/bin/env python3
"""External availability check; transient provider failures are reported separately."""
import json
from pathlib import Path
import time
import urllib.parse
import urllib.request

report=[]
for kind,key in [('recording','recordings'),('artist','artists'),('release-group','release-groups')]:
    query=urllib.parse.urlencode({'query':'"Belchior"','fmt':'json','limit':20,'offset':0})
    url='https://musicbrainz.org/ws/2/'+kind+'?'+query
    try:
        request=urllib.request.Request(url,headers={'User-Agent':'OndaAPI/0.1.0-alpha (https://github.com/ionatasr0/Onda-Player)','Accept':'application/json'})
        with urllib.request.urlopen(request,timeout=20) as response:
            data=json.loads(response.read(2*1024*1024))
        assert isinstance(data.get(key),list),'Unexpected provider schema'
        report.append({'entity':kind,'status':'ok','count':data.get('count'),'rows':len(data[key])})
    except Exception as error:
        report.append({'entity':kind,'status':'unavailable','error':str(error)[:300]})
    time.sleep(1.1)
output=Path('build/online-live-smoke.json');output.parent.mkdir(parents=True,exist_ok=True)
output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(output.read_text())
raise SystemExit(0 if all(row['status']=='ok' for row in report) else 1)
