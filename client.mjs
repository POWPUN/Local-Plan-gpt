import { join } from 'node:path';
import { createChatGPT, ChatGPTError } from '@siwc/local';
import { dpapi } from './dpapi.mjs';

export async function run(client, [command, ...args], write) {
  if (command === 'help' || !command) {
    write('login | status | models | ask MODEL PROMPT | stream MODEL PROMPT | logout\n');
    return;
  }
  const asking = command === 'ask' || command === 'stream';
  if (asking ? args.length !== 2 || !args.every(s => s.trim()) : args.length !== 0)
    throw new Error('Invalid arguments. See help.');
  if (command === 'logout') {
    await client.disconnect();
    write('Disconnected\n');
    return;
  }
  if (command === 'status' || command === 'login') {
    const session = command === 'login' ? await client.signIn({reconsent: true}) : await client.getSession();
    write(JSON.stringify({status: session.status, sharing: session.sharing, error: session.error?.code}) + '\n');
    return;
  }
  if (!asking && command !== 'models') throw new Error('Unknown command. See help.');
  const models = await client.listModels();
  if (!asking) {
    write(JSON.stringify(models, null, 2) + '\n');
    return;
  }
  const [model, input] = args;
  if (!models.some(item => item.slug === model)) throw new Error('Choose a model from the current catalog.');
  const stream = command === 'stream';
  const result = await client.streamResponse({ model, input, instructions: 'Give age-appropriate answers for a teenage user.', onDelta: stream ? write : undefined });
  write((stream ? '' : result.text) + '\n');
}

export function notebookClient() {
  return createChatGPT({
      appId: 'local-plan-notebook', appName: 'Local Plan Notebook', redirectPort: 0,
      sendHostId: true, storageDir: join(process.env.LOCALAPPDATA, 'LocalPlanNotebook'),
      credentialEncryption: dpapi,
    });
    }

if (import.meta.main) {
  try {
    const client = notebookClient();
    if (process.argv[2] === 'login') process.once('SIGINT', () => { client.cancelSignIn(); process.exitCode = 130; });
    await run(client, process.argv.slice(2), text => process.stdout.write(text));
  } catch (error) {
    console.error(error instanceof ChatGPTError ? error.code + ' — ' + error.message : error.message);
    process.exitCode = 1;
  }
}
