#!/usr/bin/env python3
"""Publica como anotações do Actions (legíveis pela API): avisos do lint por tipo e falhas dos testes nativos."""
import collections, glob, os, re, sys, xml.etree.ElementTree as ET
failures=0
for report in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
    for case in ET.parse(report).getroot().iter('testcase'):
        for failure in list(case.findall('failure'))+list(case.findall('error')):
            failures+=1
            if failures<=8:print(f"::error title=Teste {case.get('classname','').split('.')[-1]}.{case.get('name')}::"+(failure.get('message') or failure.text or '')[:1800].replace('\n',' '))
if not failures and os.path.exists('build.log'):
    shown=0
    for line in open('build.log',errors='replace'):
        if re.search(r'(error:|What went wrong|FAILED|Exception:)',line) and shown<15:
            shown+=1;print('::error title=Build::'+line.strip()[:900])
files=glob.glob('app/build/reports/lint-results-debug.xml')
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
    if i<20:print(f'::{"warning" if i<10 else "notice"} title=Lint {iid} ({len(data["where"])})::{text.replace(chr(10)," ")[:900]}')
