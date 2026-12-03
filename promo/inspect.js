const puppeteer = require('C:/Users/yapesdalisik/AppData/Local/Temp/opencode/grove-build/puppeteer/node_modules/puppeteer-core');
const http = require('http');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const PORT = 4179;
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';

const MIME = {
    '.html': 'text/html; charset=utf-8',
    '.css': 'text/css; charset=utf-8',
    '.js': 'text/javascript; charset=utf-8',
    '.json': 'application/json; charset=utf-8',
    '.png': 'image/png',
    '.jpg': 'image/jpeg',
    '.woff2': 'font/woff2',
    '.mp3': 'audio/mpeg',
    '.wav': 'audio/wav'
};

function serve() {
    return new Promise((resolve) => {
        const server = http.createServer((req, res) => {
            const urlPath = decodeURIComponent(req.url.split('?')[0]);
            let file = path.join(ROOT, urlPath === '/' ? 'scene.html' : urlPath);
            if (!file.startsWith(ROOT)) { res.writeHead(403); res.end(); return; }
            fs.readFile(file, (err, data) => {
                if (err) { res.writeHead(404); res.end('not found'); return; }
                res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-store' });
                res.end(data);
            });
        });
        server.listen(PORT, '127.0.0.1', () => resolve(server));
    });
}

(async () => {
    const server = await serve();
    const browser = await puppeteer.launch({
        executablePath: EDGE,
        headless: true,
        args: ['--no-sandbox', '--disable-gpu', '--hide-scrollbars', '--force-color-profile=srgb', '--font-render-hinting=none', '--disable-lcd-text'],
        defaultViewport: { width: 1920, height: 1080, deviceScaleFactor: 1 }
    });
    const page = await browser.newPage();
    await page.goto(`http://127.0.0.1:${PORT}/scene.html`, { waitUntil: 'networkidle0', timeout: 60000 });
    await page.waitForFunction('window.sceneReady === true', { timeout: 60000 });
    await page.evaluate(() => window.seek(26.98));
    const data = await page.evaluate(() => {
        const pick = (sel) => {
            const el = document.querySelector(sel);
            if (!el) return { sel, missing: true };
            const r = el.getBoundingClientRect();
            const cs = getComputedStyle(el);
            return {
                sel, x: +r.x.toFixed(1), y: +r.y.toFixed(1), w: +r.width.toFixed(1), h: +r.height.toFixed(1),
                height: cs.height, minHeight: cs.minHeight, flex: cs.flex, overflow: cs.overflow, opacity: cs.opacity,
                background: cs.backgroundColor, color: cs.color, filter: cs.filter, mixBlendMode: cs.mixBlendMode
            };
        };
        const root = document.getElementById('s7');
        const cs = getComputedStyle(root);
        const before = getComputedStyle(root, '::before');
        const at = document.elementFromPoint(1200, 500);
        return {
            vars: {
                bg: cs.getPropertyValue('--t-bg').trim(),
                text: cs.getPropertyValue('--t-text').trim(),
                accent: cs.getPropertyValue('--t-accent').trim(),
                stage: cs.getPropertyValue('--t-accent-stage').trim()
            },
            rootOpacity: cs.opacity,
            before: { background: before.background, opacity: before.opacity, zIndex: before.zIndex },
            topElement: at ? { tag: at.tagName, cls: at.className, id: at.id } : null,
            items: [
                '.s7win', '.s7body', '.s7main', '.s7panel', '.s7panel-head', '.s7themes',
                '.s7theme', '.s7themes .s7theme:nth-child(5)', '.s7accents', '.s7-tip', '.s7preview'
            ].map(pick)
        };
    });
    console.log(JSON.stringify(data, null, 2));
    await browser.close();
    server.close();
})().catch((e) => { console.error(e); process.exit(1); });
