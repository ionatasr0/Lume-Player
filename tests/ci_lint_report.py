#!/usr/bin/env python3
"""Resume os avisos do Android lint por tipo e publica como anotações do GitHub Actions (legíveis pela API)."""
import collections, glob, sys, xml.etree.ElementTree as ET
files=glob.glob('app/build/reports/lint-results-debug.xml')+glob.glob('app/build/intermediates/lint_intermediate_text_report/**/*.xml',recursive=True)
if not files:print('Sem relatório de lint.');sys.exit(0)
issues=collections.OrderedDict()
for issue in ET.parse(files[0]).getroot().iter('issue'):
    key=(issue.get('severity'),issue.get('id'))
    loc=issue.find('location');where=f"{loc.get('file','?').split('/app/')[-1]}:{loc.get('line','')}" if loc is not None else '?'
    issues.setdefault(key,{'message':issue.get('message'),'where':[]})['where'].append(where)
total=sum(len(v['where']) for v in issues.values())
print(f'Lint: {total} avisos em {len(issues)} tipos')
for i,((severity,iid),data) in enumerate(sorted(issues.items(),key=lambda kv:-len(kv[1]['where']))):
    text=f"{len(data['where'])}x {data['message']} | " + ', '.join(data['where'][:6]) + (' …' if len(data['where'])>6 else '')
    print(f'- [{severity}] {iid}: {text}')
    kind='warning' if i<10 else 'notice'
    if i<20:print(f'::{kind} title=Lint {iid} ({len(data["where"])})::{text.replace(chr(10)," ")[:900]}')
