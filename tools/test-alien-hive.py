import json
from pathlib import Path
p=Path('agent/PhoneBox.Agent')
templates=json.loads((p/'templates.json').read_text())
widgets=json.loads((p/'widgets.json').read_text())
assert sum(t['id']=='alien-hive' for t in templates)==1
assert sum(w['type']=='hive' for w in widgets)==1
for t in templates:
    if t['id']=='alien-hive' or t['id'].startswith('hive-'):
        cells=set()
        for w in t['widgets']:
            assert w['type']=='hive'
            for x in range(w['x'],w['x']+w['w']):
                for y in range(w['y'],w['y']+w['h']):
                    assert 0<=x<12 and 0<=y<6 and (x,y) not in cells
                    cells.add((x,y))
        assert len(cells)==72
for node in ['nexo','mnemo','logos','vision']:
    for path in p.glob('config.default*.json'):
        s=path.read_text()
        assert 'NEXO/HIVE/'+node+'/telemetry' in s
        assert 'hive.'+node+'.availability' in s
print('HIVE layout, subscriptions and catalog OK')
