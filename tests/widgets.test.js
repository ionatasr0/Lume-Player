import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
import {assertMigrated} from './kotlin-migrated.js';
const root=fileURLToPath(new URL('../',import.meta.url));
test('native widget actions preserve the shared transport, bookmarks and limited refresh policy',()=>{
  assertMigrated('WidgetPlaybackPolicy',{functions:['updateDue','action','progress','resumePosition','compact'],equivalence:'widgetPlaybackPolicy'});
});
test('both widget sizes use supported RemoteViews, private transport and no periodic job',()=>{
  assert.match(execFileSync('python3',[path.join(root,'tests/check_widgets.py')],{encoding:'utf8'}),/verified/);
});
