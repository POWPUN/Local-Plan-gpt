import test from 'node:test';
import assert from 'node:assert/strict';
import { dpapi } from './dpapi.mjs';
import { run } from './client.mjs';

test('Windows DPAPI round trip and tamper rejection', () => {
  const data = 'ไทย / English test fixture';
  const encrypted = dpapi.encrypt(data);
  assert.equal(encrypted.includes(Buffer.from(data)), false);
  assert.equal(dpapi.decrypt(encrypted), data);
  encrypted[encrypted.length - 1] ^= 1;
  assert.throws(() => dpapi.decrypt(encrypted));
});

for (const [command, input] of [['ask', 'สวัสดี'], ['stream', 'Hello']]) {
  test(command + ' keeps the selected model and text', async () => {
    let output = '';
    const client = {
      listModels: async () => [{slug:'fixture'}],
      async streamResponse(options) {
        assert.equal(options.input, input);
        assert.equal(options.model, 'fixture');
        options.onDelta?.(input);
        return {text:input};
      },
    };
    await run(client, [command, 'fixture', input], text => output += text);
    assert.equal(output, input + '\n');
  });
}

test('unknown model stops before inference', async () => {
  await assert.rejects(run({listModels: async () => []}, ['ask','other','Hi'], () => {}), /current catalog/);
});

test('partial streamed answer keeps error status', async () => {
  let output = '';
  await assert.rejects(run({
    listModels: async () => [{slug:'fixture'}],
    async streamResponse({onDelta}) {
      onDelta('partial');
      throw new Error('subscription_sharing_usage_limit_exceeded');
    },
  }, ['stream','fixture','hello'], s => output += s), /usage_limit/);
  assert.equal(output, 'partial');
});
