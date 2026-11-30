const { chromium } = require('playwright');
(async () => {
  const [mode, ...ts] = process.argv.slice(2);
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  await p.goto('file://' + __dirname + '/reel.html'); await p.evaluate(() => document.fonts.ready);
  await p.waitForTimeout(300);
  if (mode === 'test') {
    for (const t of ts) { await p.evaluate(t => render(+t), t); await p.screenshot({ path: `test_${t}.jpg`, quality: 80, type: 'jpeg' }); }
  } else {
    const fs = require('fs'); fs.mkdirSync('frames', { recursive: true });
    const N = Math.round(36 * 30);
    for (let i = 0; i < N; i++) { await p.evaluate(t => render(t), i / 30); await p.screenshot({ path: `frames/f${String(i).padStart(4, '0')}.jpg`, quality: 92, type: 'jpeg' }); }
  }
  await b.close();
})();
