const puppeteer = require('C:/Users/yapesdalisik/AppData/Local/Temp/opencode/grove-build/puppeteer/node_modules/puppeteer-core');
const http = require('http');
const fs = require('fs');
const path = require('path');

const ROOT = __dirname;
const PORT = 4178;
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const FRAMES = path.join(ROOT, 'build', 'frames');
const STILLS = path.join(ROOT, 'build', 'stills');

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

function ensure(dir) {
    fs.mkdirSync(dir, { recursive: true });
}

async function main() {
    const mode = process.argv[2] || 'stills';
    ensure(FRAMES);
    ensure(STILLS);
    const server = await serve();

    const browser = await puppeteer.launch({
        executablePath: EDGE,
        headless: true,
        args: [
            '--no-sandbox',
            '--disable-gpu',
            '--hide-scrollbars',
            '--force-color-profile=srgb',
            '--font-render-hinting=none',
            '--disable-lcd-text',
            '--allow-file-access-from-files'
        ],
        defaultViewport: { width: 1920, height: 1080, deviceScaleFactor: 1 }
    });

    const page = await browser.newPage();
    page.on('console', (m) => { if (m.type() === 'error') console.log('PAGE ERROR:', m.text()); });
    page.on('pageerror', (e) => console.log('PAGE EXCEPTION:', e.message));

    await page.goto(`http://127.0.0.1:${PORT}/scene.html`, { waitUntil: 'networkidle0', timeout: 60000 });
    await page.waitForFunction('window.sceneReady === true', { timeout: 60000 });
    await page.evaluate(() => document.fonts.ready);
    await new Promise((r) => setTimeout(r, 300));

    if (mode === 'stills') {
        const times = process.argv.slice(3).map(Number);
        const list = times.length ? times : [1.4, 3.2, 5.2, 6.1, 8.2, 9.7, 11.8, 13.6, 15.6, 18.6, 21.4, 23.4, 25.2, 27.5, 30.8, 33.8, 35.2, 38.4];
        for (const t of list) {
            await page.evaluate((tt) => window.seek(tt), t);
            const file = path.join(STILLS, `t${t.toFixed(2).padStart(5, '0')}.jpg`);
            await page.screenshot({ path: file, type: 'jpeg', quality: 92, captureBeyondViewport: false });
            console.log('still', t, file);
        }
    } else {
        const fps = 30;
        const total = 1395;
        const started = Date.now();
        for (let i = 0; i < total; i++) {
            const t = i / fps;
            await page.evaluate((tt) => window.seek(tt), t);
            const file = path.join(FRAMES, `f${String(i).padStart(5, '0')}.jpg`);
            await page.screenshot({ path: file, type: 'jpeg', quality: 91, optimizeForSpeed: true, captureBeyondViewport: false });
            if (i % 60 === 0) {
                const el = ((Date.now() - started) / 1000).toFixed(1);
                console.log(`frame ${i}/${total}  ${el}s`);
            }
        }
        console.log('done frames in', ((Date.now() - started) / 1000).toFixed(1), 's');
    }

    await browser.close();
    server.close();
}

main().catch((err) => { console.error(err); process.exit(1); });
