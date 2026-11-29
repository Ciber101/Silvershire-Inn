// Checks the vault step by step without changing anything: run CHECK_VAULT.bat.
// What you type is never shown or saved; only whether each step works is printed.
const path = require('path');
const DATA = path.join(__dirname, '..', 'data');
const AtRest = require('../atrest.js')(DATA);
AtRest.setProbe(path.join(DATA, 'users.json'));

function readHidden(prompt) {
  return new Promise((resolve) => {
    const stdin = process.stdin;
    process.stdout.write(prompt);
    let buf = '', esc = false;
    try { stdin.setRawMode(true); } catch (_) {}
    stdin.setEncoding('utf8'); stdin.resume();
    const onData = (chunk) => {
      for (const ch of chunk) {
        if (esc) { if (/[A-Za-z~]/.test(ch)) esc = false; continue; }
        if (ch === '\u001b') { esc = true; continue; }
        if (ch === '\r' || ch === '\n') { stdin.removeListener('data', onData); try { stdin.setRawMode(false); } catch (_) {} stdin.pause(); process.stdout.write('\n'); resolve(buf); return; }
        if (ch === '\u0003') process.exit(1);
        if (ch === '\u007f' || ch === '\b') { if (buf.length) { buf = buf.slice(0, -1); process.stdout.write('\b \b'); } continue; }
        if (ch < ' ') continue;
        buf += ch; process.stdout.write('*');
      }
    };
    stdin.on('data', onData);
  });
}

(async () => {
  console.log('\n  Vault check (nothing is changed)\n');
  const pw = await readHidden('  Master password (Enter to skip): ');
  const rk = await readHidden('  Recovery key (Enter to skip): ');
  console.log('');
  for (const line of AtRest.diagnose(pw === '' ? null : pw, rk === '' ? null : rk)) console.log('  ' + line);
  console.log('');
})();
