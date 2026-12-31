# LiteRT-LM 0.21.0

The engine that runs Ask tutor's language model in the browser, on the device's graphics chip
([google-ai-edge/LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), Apache 2.0, see `LICENSE`).
Only `js/tutor-worker.js` loads it, the first time the tutor is used.

| File | What it is |
|---|---|
| `litert-lm.js` | The npm packages `@litert-lm/core` 0.21.0 and `@litertjs/utils` 2.6.0 in one script. They are ES modules, and the worker needs a classic script (the reason is at the top of `js/tutor-worker.js`). |
| `litertlm_wasm_internal.js` | Unchanged from `@litert-lm/core/wasm`: starts the WebAssembly below. |
| `litertlm_wasm_internal.wasm.br` | `litertlm_wasm_internal.wasm` from the same folder, compressed with Brotli. The server sends it as the `.wasm` (`serveStatic` in `server/server.mjs`). |

To make them again, for this or a newer version:

```bash
npm install @litert-lm/core@0.21.0 @litertjs/utils@2.6.0 esbuild
echo "export { Engine, loadLiteRtLm } from '@litert-lm/core';" > entry.js
npx esbuild entry.js --bundle --format=iife --global-name=LiteRT --minify --legal-comments=eof --target=chrome137 --outfile=litert-lm.js
cp node_modules/@litert-lm/core/wasm/litertlm_wasm_internal.js .
brotli -q 11 --lgwin=24 -o litertlm_wasm_internal.wasm.br node_modules/@litert-lm/core/wasm/litertlm_wasm_internal.wasm
```

A new version goes in a new folder, because browsers keep these files for a year, and `ENGINE` in
`js/tutor-worker.js` has to point at it.
