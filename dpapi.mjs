import { spawnSync } from 'node:child_process';
import { join } from 'node:path';

function transform(bytes, method) {
  const script = `
    $ErrorActionPreference = 'Stop'
    Add-Type -AssemblyName System.Security
    $bytes = [Convert]::FromBase64String([Console]::In.ReadToEnd())
    $result = [Security.Cryptography.ProtectedData]::${method}($bytes, $null, 'CurrentUser')
    [Console]::Write([Convert]::ToBase64String($result))
  `;
  const binary = join(process.env.SystemRoot, 'System32/WindowsPowerShell/v1.0/powershell.exe');
  const result = spawnSync(binary, ['-NoProfile', '-NonInteractive', '-Command', script], {
    input: Buffer.from(bytes).toString('base64'), encoding: 'utf8', windowsHide: true,
    timeout: 15000, maxBuffer: 4 * 1024 * 1024,
  });
  if (result.status !== 0) throw new Error('Windows DPAPI unavailable');
  return Buffer.from(result.stdout.trim(), 'base64');
}

export const dpapi = {
  id: 'windows-dpapi-current-user-v1',
  isAvailable: () => process.platform === 'win32',
  encrypt: text => transform(Buffer.from(text, 'utf8'), 'Protect'),
  decrypt: bytes => transform(bytes, 'Unprotect').toString('utf8'),
};
