/* Optional local production smoke checks. Requires Playwright with Chromium. No live host or account. */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {chromium} = require('playwright');
const {hosting} = require('../firebase.json');
const root = path.resolve(__dirname, '..', hosting.public);
const manifest = JSON.parse(fs.readFileSync(path.join(root, 'hiragame/precache.json'), 'utf8'));
const assets = new Set([...manifest.assets.map(asset => asset.url), '/hiragame/sw.js']);
const types = {'.js': 'text/javascript', '.css': 'text/css', '.html': 'text/html', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.json': 'application/json', '.webmanifest': 'application/manifest+json'};

// Only expose this release's app assets, on a temporary loopback port.
const server = http.createServer((req, res) => {
  const route = hosting.rewrites.find(rule => rule.source === req.url.split('?')[0]);
  const file = route?.destination || req.url;
  if (!assets.has(file)) return res.writeHead(404).end();
  res.setHeader('Content-Type', types[path.extname(file)] || 'application/octet-stream');
  res.setHeader('Cache-Control', 'no-store');
  res.end(fs.readFileSync(path.join(root, file)));
});

const phone = {viewport: {width: 360, height: 740}, isMobile: true, hasTouch: true, locale: 'en-US'};
async function nextFrame(page) {
  await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done()))));
}
async function mobileStudy(page, origin) {
  const tap = async label => {
    await page.getByText(label, {exact: true}).first().tap();
    await nextFrame(page);
  };
  const rect = selector => page.locator(selector).first().boundingBox();
  const search = page.locator('#lesson-search');
  await page.goto(origin + '/hiragame/');
  await page.locator('#daily-plan-title').waitFor();
  const action = await rect('.daily-plan .action-link');
  assert.ok(action.y + action.height < (await rect('.learning-nav')).y);
  assert.equal(await page.locator('.fold-body').count(), 0);

  const date = page.locator('.daily-plan .eyebrow').first();
  const today = await date.textContent();
  await page.evaluate(() => {
    const read = Date.now;
    Date.now = () => read() + 86400000;
    window.dispatchEvent(new Event('pageshow'));
  });
  await page.waitForFunction(text => document.querySelector('.daily-plan .eyebrow').textContent !== text, today);
  await tap('Lessons');
  await tap('Engineering & work');
  await search.fill('a');
  await tap('More study options');
  await page.locator('.catalog-options input').check();
  const card = page.locator('.lesson-card-actions a').nth(2);
  await card.evaluate(el => el.scrollIntoView({block: 'center', behavior: 'instant'}));
  await nextFrame(page);
  const y = await page.evaluate(() => scrollY);
  async function checkList() {
    await search.waitFor();
    await page.waitForFunction(y => Math.abs(scrollY - y) < 10, y);
    assert.equal(await search.inputValue(), 'a');
    assert.ok(await page.locator('.catalog-options input').isChecked());
    assert.ok(await page.locator('.area-filter input').last().isChecked());
  }
  await card.tap();
  await page.locator('.lesson-page-heading a').tap();
  await checkList();
  await page.locator('.preview-button').nth(2).tap();
  await tap('Back to catalog');
  await checkList();
  await tap('Review');
  await page.locator('.review-stats').waitFor();
  await tap('Lessons');
  await checkList();

  await tap('Settings');
  await tap('Kontrol Learning shortcut');
  const url = page.locator('#companion-url');
  await url.fill('https://sample.web.app/?code=abc');
  await tap('Save shortcut');
  assert.equal(await page.locator('.companion-settings a').count(), 0);
  await url.fill('https://sample.web.app/');
  await tap('Save shortcut');
  const link = page.locator('.companion-settings a');
  assert.equal(await link.getAttribute('href'), 'https://sample.web.app/');
  assert.equal(await link.getAttribute('rel'), 'noopener noreferrer');
  await tap('Remove shortcut');
  assert.equal(await link.count(), 0);

  await tap('My path');
  await page.locator('.daily-plan [aria-label*="write in kana"]').tap();
  await tap('Start the questions');
  const field = page.locator('.practice-answer');
  await tap('Kana pad');
  for (const width of [360, 320, 390]) {
    const height = width === 320 ? 568 : 740;
    await page.setViewportSize({width, height});
    await nextFrame(page);
    const sign = await rect('.kana-key-btn');
    assert.ok((await field.boundingBox()).y >= 60 && sign.y + sign.height <= height, 'Answer and first row visible');
    assert.ok(sign.width >= 44 && sign.height >= 44, 'Touch targets');
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), width);
    assert.equal(await page.locator('.learning-nav').isVisible(), false);
  }
  const key = async sign => {
    await page.locator('.kana-key-row').getByText(sign, {exact: true}).first().tap();
    await nextFrame(page);
  };
  await key('あ');
  await key('い');
  await key('う');
  await field.evaluate(el => el.setSelectionRange(1, 2));
  await key('か');
  assert.equal(await field.inputValue(), 'あかう');
  await tap('゛ Voiced');
  assert.equal(await field.inputValue(), 'あがう');
  await tap('⌫ Delete');
  await tap('Combos');
  await key('きゃ');
  assert.equal(await field.inputValue(), 'あきゃう');
  await tap('Close pad');
  await page.locator('.learning-nav').waitFor();
  await tap('Kana pad');
  await tap('Keyboard');
  assert.equal(await field.getAttribute('inputmode'), null);
  await field.fill('あこ');
  await field.evaluate(el => el.setSelectionRange(1, 1));
  await field.pressSequentially('ki', {delay: 60});
  assert.equal(await field.inputValue(), 'あきこ');
  await field.dispatchEvent('compositionstart');
  await field.press('Enter');
  await nextFrame(page);
  assert.equal(await field.inputValue(), 'あきこ');
  await field.dispatchEvent('compositionend');

  const before = await page.evaluate(() => {
    const y = scrollY;
    Object.defineProperty(document, 'hidden', {configurable: true, value: true});
    document.dispatchEvent(new Event('visibilitychange'));
    scrollTo(0, 0);
    delete document.hidden;
    document.dispatchEvent(new Event('visibilitychange'));
    return y;
  });
  await nextFrame(page);
  assert.equal(await page.evaluate(() => scrollY), before);
  assert.equal(await field.inputValue(), 'あきこ');
  await tap('Check');
  await field.waitFor({state: 'detached'});
}

async function main() {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const origin = 'http://127.0.0.1:' + server.address().port;
  const browser = await chromium.launch();
  try {
    const errors = [];
    async function tab(workers) {
      const context = await browser.newContext({...phone, serviceWorkers: workers});
      await context.route('**/*', route => new URL(route.request().url()).origin === origin
        ? route.continue() : route.abort());
      const page = await context.newPage();
      page.setDefaultTimeout(6000);
      page.on('pageerror', e => errors.push(e.message));
      return page;
    }
    // Isolate the app's reads from the independent offline install.
    const page = await tab('block');
    const requests = [];
    page.on('request', r => requests.push(new URL(r.url()).pathname));
    await mobileStudy(page, origin);
    assert.deepEqual(requests.filter(u => u.endsWith('.json')), ['/hiragame/study-pack.json']);
    assert.ok(!requests.includes('/api/kobweb-status'));
    console.log('Mobile study, library, shortcut, draft, IME guard and single study request passed.');
    const offline = await tab('allow');
    let navigations = 0;
    offline.on('request', r => { if (r.isNavigationRequest()) navigations++; });
    await offline.goto(origin + '/hiragame/');
    await offline.waitForFunction(() => !!navigator.serviceWorker.controller);
    await offline.locator('#daily-plan-title').waitFor();
    assert.equal(navigations, 1, 'The first offline install must not reload the app');
    await offline.context().setOffline(true);
    await offline.locator('.plan-offline').waitFor();
    await offline.reload();
    await offline.locator('#daily-plan-title').waitFor();
    await offline.locator('.plan-offline').filter({hasText: 'Lessons downloaded'}).waitFor();
    await offline.goto(origin + '/hiragame/topics');
    await offline.locator('#lesson-search').waitFor();
    assert.deepEqual(errors, []);
    console.log('Offline home reload, cached status and direct Lessons navigation passed.');
  } finally {
    await browser.close();
  }
}
main().catch(error => { console.error(error); process.exitCode = 1; }).finally(() => server.close());
