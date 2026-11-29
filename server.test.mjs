import {test} from 'node:test';
import assert from 'node:assert/strict';
import {once} from 'node:events';
import {makeServer} from './server.mjs';

test('loopback HTTP authentication, validation, and Thai reply', async t => {
  const client = {
    listModels: async () => [{slug:'fixture'}],
    streamResponse: async ({model,input}) => {
      assert.equal(model,'fixture');
      assert.equal(input,'สวัสดี');
      return {text:'รับแล้ว'};
    },
  };
  const server = makeServer(client,'fixture-key');
  server.listen(0,'127.0.0.1');
  await once(server,'listening');
  t.after(() => new Promise(resolve => server.close(resolve)));
  const base = 'http://127.0.0.1:' + server.address().port;
  const headers = {authorization:'Bearer fixture-key','content-type':'application/json'};
  const ask = body => fetch(base+'/ask',{method:'POST',headers,body:JSON.stringify(body)});
  assert.equal((await fetch(base+'/health')).status,200);
  assert.equal((await fetch(base+'/models')).status,401);
  assert.equal((await fetch(base+'/models',{headers:{...headers,origin:'https://example.org'}})).status,403);
  assert.equal((await (await fetch(base+'/models',{headers})).json()).models[0].slug,'fixture');
  assert.equal((await ask({message:''})).status,400);
  assert.equal((await ask({message:'x'.repeat(40000)})).status,413);
  assert.equal((await ask({message:'x',model:'unknown'})).status,400);
  assert.deepEqual(await (await ask({message:'สวัสดี'})).json(),{model:'fixture',text:'รับแล้ว'});
});
