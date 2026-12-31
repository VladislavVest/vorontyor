// Шляпа ворона: рисунок свой, кодом. node tools/bake_cowboy.js файл.png, потом обрезать и сохранить в part_cowboy.webp
// Поле 480 на 480, как у остальных частей ворона (tools/bake_puppet.py).
const { chromium } = require('playwright');
const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="480" height="480" viewBox="0 0 480 480">
<defs>
<linearGradient id="c" x1="0" y1="0" x2="1" y2=".35"><stop offset="0" stop-color="#a06a3f"/><stop offset=".45" stop-color="#7b4a29"/><stop offset="1" stop-color="#54301a"/></linearGradient>
<linearGradient id="b" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#9a653b"/><stop offset=".55" stop-color="#744525"/><stop offset="1" stop-color="#4f2d18"/></linearGradient>
<linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffe08a"/><stop offset="1" stop-color="#d9992b"/></linearGradient>
</defs>
<g transform="translate(178 116) rotate(-15) scale(.9)" stroke-linejoin="round" stroke-linecap="round">
<!-- поля: края загнуты вверх, перед опущен на лоб -->
<path d="M-158 -30 C-150 -44 -132 -38 -112 -26 C-70 -8 70 -8 112 -26 C132 -38 150 -44 158 -30 C160 -8 118 22 62 30 C22 35 -22 35 -62 30 C-118 22 -160 -8 -158 -30 Z" fill="url(#b)" stroke="#2f1a0e" stroke-width="6"/>
<path d="M-148 -24 C-118 4 -60 17 0 17 C60 17 118 4 148 -24" fill="none" stroke="#b98452" stroke-width="4" opacity=".55"/>
<!-- тулья с ложбинкой -->
<path d="M-86 -8 C-90 -44 -80 -82 -60 -98 C-44 -110 -22 -106 0 -92 C22 -106 44 -110 60 -98 C80 -82 90 -44 86 -8 C48 10 -48 10 -86 -8 Z" fill="url(#c)" stroke="#2f1a0e" stroke-width="6"/>
<path d="M0 -90 C-7 -76 -7 -62 -2 -50" fill="none" stroke="#3c2212" stroke-width="5"/>
<path d="M-62 -84 C-72 -68 -75 -50 -74 -38" fill="none" stroke="#c4915f" stroke-width="7" opacity=".7"/>
<path d="M44 -92 C54 -80 58 -66 58 -54" fill="none" stroke="#3c2212" stroke-width="4" opacity=".55"/>
<!-- золотистый шнур и бляшки -->
<path d="M-87 -22 C-48 -2 48 -2 87 -22" fill="none" stroke="#5b3410" stroke-width="15"/>
<path d="M-87 -26 C-48 -6 48 -6 87 -26" fill="none" stroke="url(#g)" stroke-width="5"/>
<path d="M-87 -17 C-48 3 48 3 87 -17" fill="none" stroke="#e8b345" stroke-width="5"/>
<g fill="url(#g)" stroke="#5b3410" stroke-width="3.5"><ellipse cx="-50" cy="-11" rx="11" ry="9"/><ellipse cx="4" cy="-6" rx="13" ry="10"/><ellipse cx="56" cy="-12" rx="11" ry="9"/></g>
<g fill="#fff3c4"><circle cx="-53" cy="-14" r="2.6"/><circle cx="0" cy="-10" r="3"/><circle cx="53" cy="-15" r="2.6"/></g>
</g></svg>`;
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 480, height: 480 }, deviceScaleFactor: 2 });
  await p.setContent(`<body style="margin:0;background:transparent">${svg}`);
  await p.screenshot({ path: process.argv[2], omitBackground: true }); await b.close();
})();
