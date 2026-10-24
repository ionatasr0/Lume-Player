import test from 'node:test';
import assert from 'node:assert/strict';
import {collator,BASE_NUMERIC,NUMERIC,BASE,memoText} from '../app/src/main/assets/www/text-compare.js';

test('reused collators order exactly like localeCompare with the same options',()=>{
  const words=['faixa 10','Faixa 2','Ávila','avila','Zé','zebra','Êxtase','ex','CD1','cd 10','Música','musica','',' 1'];
  for(const [cmp,options] of [[BASE_NUMERIC,{sensitivity:'base',numeric:true}],[NUMERIC,{numeric:true}],[BASE,{sensitivity:'base'}]])
    for(const a of words)for(const b of words)assert.equal(Math.sign(cmp.compare(a,b)),Math.sign(a.localeCompare(b,'pt-BR',options)),`${a} vs ${b}`);
  assert.equal(collator({numeric:true}),NUMERIC,'one collator per option set');
});
test('memoText caches pure results',()=>{
  let calls=0;const upper=memoText(v=>{calls++;return v.toUpperCase();},2);
  assert.equal(upper('a'),'A');assert.equal(upper('a'),'A');assert.equal(calls,1);upper('b');upper('c');assert.equal(upper('a'),'A');assert.equal(calls,4);
  assert.equal(upper(null),'');
});
