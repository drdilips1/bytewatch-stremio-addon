// App Store screenshots (6.9" iPhone, 1320x2868) from the reel's scenes, subtitles hidden.
const { chromium } = require('playwright');
const SHOTS = [['1-home', 5.6], ['2-sounds-human', 12.5], ['3-tap-play', 21.2], ['4-voices', 26.2], ['5-offline', 17.6], ['6-medical', 30.6]];
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 2347 }, deviceScaleFactor: 1320 / 1080 });
  await p.goto('file://' + __dirname + '/reel.html');
  await p.addStyleTag({ content: '#cap{display:none!important} .scene{top:213px!important;bottom:auto!important;height:1920px}' });
  await p.evaluate(() => { document.querySelectorAll('img[src="assets/ios-home-dark.png"]').forEach(i => i.src = 'assets/ios-home-dark-neutral.png'); return document.fonts.ready; });
  await p.waitForTimeout(500);
  require('fs').mkdirSync('appstore', { recursive: true });
  for (const [n, t] of SHOTS) { await p.evaluate(t => render(t), t); await p.screenshot({ path: `appstore/${n}.png` }); }
  await b.close();
})();
