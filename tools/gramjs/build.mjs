// Jalankan: npm install && npm run build   (hasil: ../../vendor/gramjs.js)
import * as esbuild from 'esbuild';
import {fileURLToPath} from 'node:url';
import path from 'node:path';
const here = path.dirname(fileURLToPath(import.meta.url));
const stub = path.join(here, 'stub.js');
await esbuild.build({
  entryPoints: [path.join(here, 'entry.js')], bundle: true, minify: true, platform: 'browser', format: 'iife', target: 'es2020',
  outfile: path.join(here, '..', '..', 'vendor', 'gramjs.js'), logLevel: 'warning', legalComments: 'none',
  define: {global: 'globalThis', 'process.env.NODE_ENV': '"production"'},
  alias: {fs: stub, net: stub, crypto: path.join(here, 'node_modules', 'telegram', 'crypto', 'crypto.js'), constants: stub, tls: stub, dns: stub, zlib: stub, http: stub, https: stub,
    events: 'events', util: 'util', assert: 'assert', stream: 'stream-browserify', path: 'path-browserify', os: 'os-browserify/browser'},
});
console.log('OK vendor/gramjs.js');
