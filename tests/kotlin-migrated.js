// Objetivo 2: regras nativas que viraram Kotlin. O npm não compila Kotlin; o teste funcional (o mesmo que
// rodava com javac) foi para o Gradle, com o oráculo Java congelado e o teste de equivalência.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const read=file=>readFileSync(path.join(root,file),'utf8');
export function assertMigrated(name,{functions=[],test=name+'Test',equivalence}){
  const kt=read(`app/src/main/kotlin/com/interbus/ondaplayer/${name}.kt`);
  assert.match(kt,new RegExp(`object ${name}\\b`),`${name} em Kotlin`);
  for(const fn of functions)assert.match(kt,new RegExp(`@JvmStatic(?: @Throws\\([^)]*\\))?\\s+fun ${fn}\\(`),`${name}.${fn} continua estático para o Java`);
  assert.throws(()=>read(`app/src/main/java/com/interbus/ondaplayer/${name}.java`),/ENOENT/,`${name}.java saiu da produção`);
  assert.match(read(`app/src/test/java/com/interbus/ondaplayer/${test}.java`),/@org\.junit\.Test public void originalChecks/,`${test} roda no Gradle`);
  assert.match(read(`app/src/test/java/com/interbus/ondaplayer/${name}Original.java`),new RegExp(`final class ${name}Original`),'oráculo Java congelado');
  assert.match(read('app/src/test/kotlin/com/interbus/ondaplayer/PolicyEquivalenceTest.kt'),new RegExp(`fun ${equivalence}\\(\\)`),'equivalência Kotlin x Java');
  return kt;
}
