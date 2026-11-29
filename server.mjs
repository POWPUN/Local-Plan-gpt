import http from 'node:http';
import { execFileSync } from 'node:child_process';
import { isIPv4 } from 'node:net';
import { randomBytes, timingSafeEqual } from 'node:crypto';
import { ChatGPTError } from '@siwc/local';
import { notebookClient } from './client.mjs';

const loopback = '127.0.0.1';
const limit = 32 * 1024;
export function makeServer(client, key, host = loopback) {
  const expected = Buffer.from('Bearer ' + key);
  return http.createServer({requestTimeout: 15000}, async (req, res) => {
    function reply(status, body) {
      res.writeHead(status, {'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store'});
      res.end(JSON.stringify(body));
    }
    const port = req.socket.localPort;
    if (req.headers.origin || req.headers.host !== host + ':' + port) return reply(403, {error:'local_only'});
    if (req.url === '/health' && req.method === 'GET') return reply(200, {ok:true});
    const token = Buffer.from(req.headers.authorization ?? '');
    if (token.length !== expected.length || !timingSafeEqual(token, expected)) return reply(401,{error:'invalid_local_key'});
    const abort = new AbortController();
    res.once('close', () => abort.abort());
    const signal = abort.signal;
    try {
      if (req.url === '/models' && req.method === 'GET') return reply(200,{models:await client.listModels({signal})});
      if (req.url !== '/ask' || req.method !== 'POST') return reply(404,{error:'unknown_route'});
      if (req.headers['content-type']?.split(';')[0].trim() !== 'application/json') return reply(415,{error:'expected_json'});
      const chunks = [];
      let size = 0;
      for await (const chunk of req) {
        size += chunk.length;
        if (size > limit) return reply(413,{error:'body_too_large'});
        chunks.push(chunk);
      }
      let body;
      try { body = JSON.parse(Buffer.concat(chunks).toString('utf8')); }
      catch { return reply(400,{error:'invalid_json'}); }
      if (typeof body?.message !== 'string' || !body.message.trim() ||
          (body.model !== undefined && typeof body.model !== 'string'))
        return reply(400,{error:'invalid_input'});
      const models = await client.listModels({signal});
      const model = body.model ?? models[0]?.slug;
      if (!model || !models.some(item => item.slug === model)) return reply(400,{error:'model_unavailable'});
      const {text} = await client.streamResponse({model,input:body.message,signal,
        instructions:'Give age-appropriate answers for a teenage user.'});
      reply(200,{model,text});
    } catch (err) {
      if (res.destroyed) return;
      const code = err instanceof ChatGPTError ? err.code : 'service_error';
      const localStatus = {sign_in_required:401,sharing_not_enabled:403,subscription_sharing_usage_limit_exceeded:429};
      reply(localStatus[code] ?? (err.status >= 400 && err.status <= 599 ? err.status : 502),{error:code});
    }
  });
}

if (import.meta.main) {
  if (!process.stdout.isTTY) throw new Error('Start the server in an interactive terminal to display the temporary key.');
  const remote = process.argv[2] === '--tailscale';
  const port = Number(remote ? process.argv[3] ?? 18080 : process.argv[2] ?? 8080);
  let host = loopback;
  if (remote) {
    try {
      const status = JSON.parse(execFileSync('tailscale.exe', ['status', '--json'], {encoding:'utf8',timeout:10000}));
      host = status.TailscaleIPs?.find(ip => isIPv4(ip) && /^100\./.test(ip) && +ip.split('.')[1] >= 64 && +ip.split('.')[1] <= 127);
      if (status.BackendState !== 'Running' || !host) throw new Error();
    } catch {
      console.error('Connect Tailscale on Windows first, then restart the server.');
      process.exit(1);
    }
  }
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid port');
  const key = randomBytes(32).toString('base64url');
  const server = makeServer(notebookClient(), key, host);
  server.once('error', err => { console.error(err.code); process.exitCode = 1; });
  server.listen(port, host, () => console.log('Local Plan Notebook http://' + host + ':' + port + '\nTemporary local key: ' + key + '\nStop with Ctrl+C'));
}
