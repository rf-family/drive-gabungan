# Bundel GramJS

`vendor/gramjs.js` adalah build dari library resmi komunitas GramJS (`telegram` versi 2.26.22, lisensi MIT) yang
dibundel untuk browser dengan esbuild. Berkas ini hanya dimuat saat fitur Telegram dipakai.

Membangun ulang:

    cd tools/gramjs
    npm install
    npm run build

Modul bawaan Node (fs, net, ...) diganti stub kosong; `crypto` diarahkan ke implementasi crypto murni-JS/WebCrypto milik GramJS (`telegram/crypto/crypto.js`).
