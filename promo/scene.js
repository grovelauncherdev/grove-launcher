/* Grove promo — deterministic 40s timeline */

const $ = (id) => document.getElementById(id);
const clamp = (v, a = 0, b = 1) => (v < a ? a : v > b ? b : v);
const seg = (t, a, b) => clamp((t - a) / (b - a));
const lerp = (a, b, p) => a + (b - a) * p;
const eo = (x) => 1 - Math.pow(1 - x, 3);
const eio = (x) => (x < .5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2);
const eob = (x) => { const c = 1.70158; return 1 + (c + 1) * Math.pow(x - 1, 3) + c * Math.pow(x - 1, 2); };
const env = (t, a, b, fi = .45, fo = .35) => Math.min(seg(t, a, a + fi), 1 - seg(t, b - fo, b));

const S = {
    s1: $('s1'), s2: $('s2'), s3: $('s3'), s4: $('s4'), s5: $('s5'), s6: $('s6'), s7: $('s7')
};

const T = {};

function place(el, x, y, s = 1, r = 0, o = 1, blur = 0) {
    el.style.transform = `translate3d(${x}px,${y}px,0) scale(${s}) rotate(${r}deg)`;
    el.style.opacity = o;
    el.style.filter = blur > .01 ? `blur(${blur}px)` : 'none';
}

function center(el) {
    const r = el.getBoundingClientRect();
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
}

function intro(el, t, start, dur = .55, dist = 18) {
    const p = eo(seg(t, start, start + dur));
    el.style.opacity = p;
    el.style.transform = `translateY(${(1 - p) * dist}px)`;
    return p;
}

function lines(container, t, start, step = .11, dur = .62) {
    const items = container.querySelectorAll('.ln i');
    items.forEach((el, i) => {
        const p = eo(seg(t, start + i * step, start + i * step + dur));
        el.style.transform = `translateY(${(1 - p) * 112}%)`;
    });
}

/* ---------- build voice waveform ---------- */

const WAVE_BARS = 56;
const waveEl = $('voiceWave');
for (let i = 0; i < WAVE_BARS; i++) {
    const b = document.createElement('i');
    waveEl.appendChild(b);
}
const waveBars = [...waveEl.children];

let levels = new Array(1395).fill(0);

/* ---------- S1 ---------- */

function drawS1(t) {
    S.s1.style.opacity = env(t, 0, 6.42, .45, .28);
    const push = seg(t, 3.8, 6.4);
    $('s1center').style.transform = `translate(-50%,-50%) scale(${1 + .035 * eio(push)}) translateY(${-14 * eio(push)}px)`;

    const mp = seg(t, .32, 1.18);
    place($('s1mark'), 0, (1 - eo(mp)) * 44, .86 + .14 * eo(mp), 0, eo(mp), (1 - eo(mp)) * 16);

    const wp = eo(seg(t, .72, 1.5));
    $('s1word').style.transform = `translateY(${(1 - wp) * 112}%)`;
    $('s1word').style.backgroundPosition = `${120 - 150 * seg(t, .9, 2.6)}% 0`;

    const tp = seg(t, 1.48, 2.14);
    $('s1tag').style.opacity = eo(tp);
    $('s1tag').style.transform = `translateY(${(1 - eo(tp)) * 16}px)`;
    $('s1tag').style.letterSpacing = `${lerp(.5, .36, eo(tp))}em`;

    [...$('s1pills').children].forEach((el, i) => {
        const p = eo(seg(t, 2.5 + i * .16, 3.06 + i * .16));
        el.style.opacity = p;
        el.style.transform = `translateY(${(1 - p) * 26}px)`;
    });

    const fp = seg(t, 4.35, 5.2);
    const fq = eio(seg(t, 5.55, 6.4));
    const frame = $('s1frame');
    frame.style.opacity = eo(fp) * (1 - fq);
    frame.style.transform = `scale(${lerp(.965, 1, eo(fp)) + fq * 1.15})`;
    frame.style.borderRadius = `${34 + fq * 10}px`;

    $('s1glow').style.opacity = .75 + .25 * Math.sin(t * 1.7);
    $('s1glow').style.transform = `translate(-50%,-50%) scale(${1 + .05 * Math.sin(t * .9)})`;
    $('s1r1').style.transform = `translate(-50%,-50%) scale(${1 + .025 * Math.sin(t * .6)})`;
    $('s1r2').style.transform = `translate(-50%,-50%) scale(${1 + .02 * Math.sin(t * .5 + 1)})`;
    $('s1r3').style.transform = `translate(-50%,-50%) scale(${1 + .015 * Math.sin(t * .4 + 2)})`;
}

/* ---------- S2 ---------- */

function drawS2(t) {
    S.s2.style.opacity = env(t, 6.34, 14.36, .42, .3);

    intro($('s2chapter'), t, 6.55, .5, 14);
    lines($('s2copy'), t, 6.72, .13, .7);
    const cp = seg(t, 7.02, 7.5);
    $('s2copy').querySelector('p').style.opacity = eo(cp);
    $('s2copy').querySelector('p').style.transform = `translateY(${(1 - eo(cp)) * 16}px)`;
    const st = seg(t, 7.16, 7.62);
    $('s2copy').querySelector('.stats').style.opacity = eo(st);
    $('s2copy').querySelector('.stats').style.transform = `translateY(${(1 - eo(st)) * 16}px)`;

    const we = seg(t, 6.46, 7.16);
    const push = eio(seg(t, 10.3, 14.2));
    const ws = .805 + .035 * eo(we) + .028 * push;
    $('s2win').style.opacity = eo(we);
    $('s2win').style.transform = `translate3d(${-6 * push}px,${(1 - eo(we)) * 72 - 6 * push}px,0) scale(${ws})`;

    const emptyOut = seg(t, 8.0, 8.28);
    $('s2empty').style.opacity = 1 - eo(emptyOut);
    $('s2empty').style.transform = `translateY(${-18 * eo(emptyOut)}px)`;

    const mp = seg(t, 8.0, 8.42);
    const mo = seg(t, 9.74, 10.06);
    $('s2scrim').style.opacity = .68 * eo(mp) * (1 - mo);
    const modal = $('s2modal');
    modal.style.opacity = eo(mp) * (1 - mo);
    modal.style.transform = `translateY(${(1 - eo(mp)) * 22}px) scale(${.945 + .055 * eo(mp) - .02 * mo})`;

    [...$('s2loaders').children].forEach((el, i) => {
        el.classList.toggle('on', i === 0 && t > 8.92);
    });

    const press = seg(t, 9.56, 9.7) - seg(t, 9.7, 9.9);
    $('s2create').style.transform = `scale(${1 - .03 * press})`;

    const dp = seg(t, 9.98, 10.6);
    const dash = $('s2dash');
    dash.style.opacity = eo(dp);
    dash.style.clipPath = `inset(0 0 ${(1 - eo(dp)) * 100}% 0)`;

    const hl = (a, b) => (t > a && t < b ? 1 : 0);
    $('s2mem').classList.toggle('hl', !!hl(11.15, 12.05));
    $('s2java').classList.toggle('hl', !!hl(12.0, 12.9));

    const pulse = Math.sin((t - 10) * 2.2);
    $('s2win').style.boxShadow = `0 70px 180px rgba(0,0,0,.68), 0 0 0 1px rgba(200,232,163,${.035 + .02 * Math.max(0, pulse)}), inset 0 1px 0 rgba(255,255,255,.035)`;

    drawCursorS2(t);
}

function drawCursorS2(t) {
    const el = $('s2cursor');
    if (!T.s2new || !T.s2create) return;
    const a = { x: 1630, y: 842 };
    if (t < 8.28) {
        const p = eio(seg(t, 7.3, 7.92));
        const x = lerp(a.x, T.s2new.x, p), y = lerp(a.y, T.s2new.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = t > 7.24 && t < 8.28 ? 1 : 0;
        clickRing(el, t, 7.96);
    } else {
        const p = eio(seg(t, 9.1, 9.52));
        const sx = T.s2create.x + 90, sy = T.s2create.y + 150;
        const x = lerp(sx, T.s2create.x, p), y = lerp(sy, T.s2create.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = t > 9.08 && t < 9.86 ? 1 : 0;
        clickRing(el, t, 9.6);
    }
}

function clickRing(el, t, at) {
    const ring = el.querySelector('.click');
    if (!ring) return;
    const c = seg(t, at, at + .34);
    ring.style.opacity = c > 0 && c < 1 ? (1 - c) * .85 : 0;
    ring.style.transform = `scale(${1 + c * 1.7})`;
}

/* ---------- S3 ---------- */

function drawS3(t) {
    S.s3.style.opacity = env(t, 14.3, 22.58, .42, .3);

    intro($('s3chapter'), t, 14.48, .5, 14);
    lines($('s3copy'), t, 14.62, .13, .7);
    const cp = seg(t, 14.95, 15.42);
    $('s3copy').querySelector('p').style.opacity = eo(cp);
    $('s3copy').querySelector('p').style.transform = `translateY(${(1 - eo(cp)) * 16}px)`;
    const nn = seg(t, 15.1, 15.55);
    $('s3copy').querySelector('.inline-note').style.opacity = eo(nn);
    $('s3copy').querySelector('.inline-note').style.transform = `translateY(${(1 - eo(nn)) * 14}px)`;

    const enter = eo(seg(t, 14.44, 15.1));
    const settle = eio(seg(t, 14.55, 15.0));
    const late = eio(seg(t, 19.8, 22.4));
    const ry = lerp(-7.5, -2, settle) + .7 * late;
    const rx = lerp(1.6, .4, settle);
    const tx = (1 - enter) * 70;
    const sc = lerp(.985, 1, enter) + .022 * late;
    const panel = $('s3panel');
    panel.style.opacity = enter;
    panel.style.transform = `perspective(2200px) translateX(${tx}px) rotateY(${ry}deg) rotateX(${rx}deg) scale(${sc})`;

    const mp = eio(seg(t, 15.05, 16.85));
    const mem = Math.round(4 + 12 * mp);
    const fill = lerp(14, 62, mp);
    $('s3mem').textContent = String(mem);
    $('s3fill').style.width = `${fill}%`;
    $('s3knob').style.left = `${fill}%`;

    const jp = seg(t, 17.15, 18.8);
    $('s3bar').style.width = `${jp * 100}%`;
    $('s3jbadge').textContent = t > 18.82 ? 'Готово' : 'Grove';
    $('s3note').textContent = t < 17.15 ? 'Проверяю версию…' : t < 18.82 ? 'Скачиваю Java 25…' : 'Java 25 скачана · Grove';

    const dw = eo(seg(t, 15.78, 16.05));
    $('s3dlwrap').style.opacity = dw;

    const dlTimes = [15.9, 16.12, 16.34, 18.68];
    [$('s3dl1'), $('s3dl2'), $('s3dl3'), $('s3dl4')].forEach((el, i) => {
        const p = eo(seg(t, dlTimes[i], dlTimes[i] + .32));
        el.style.opacity = p;
        el.style.transform = `translateY(${(1 - p) * 10}px)`;
    });
    const tot = eo(seg(t, 19.9, 20.25));
    $('s3dlt').style.opacity = tot;

    drawCursorS3(t, mp);
}

function drawCursorS3(t, mp) {
    const el = $('s3cursor');
    if (!T.knobA || !T.knobB) return;
    if (t < 14.94 || t > 17.1) { el.style.opacity = 0; return; }
    const x = lerp(T.knobA.x, T.knobB.x, mp);
    const y = lerp(T.knobA.y, T.knobB.y, mp);
    el.style.opacity = t < 15.0 ? seg(t, 14.94, 15.0) : 1 - seg(t, 16.95, 17.1);
    el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
}

/* ---------- S7 themes ---------- */

const S7_START = 22.5;
const S7_END = 29.0;

const THEMES7 = {
    grove: {
        bg: '#0c100d', rail: '#101511', surface: '#151b16', surface2: '#1a221b', surface3: '#212c22',
        line: '#28342a', lineSoft: '#1d271e', text: '#eef2e7', text2: '#c5cec0', muted: '#8c998a',
        faint: '#637062', accent: '#c8e8a3', accent2: '#a4d47c', accentInk: '#131b0d'
    },
    midnight: {
        bg: '#0a0e18', rail: '#0e1422', surface: '#131a2a', surface2: '#182136', surface3: '#202b45',
        line: '#2a3752', lineSoft: '#1a2438', text: '#edf1fb', text2: '#c2cbe0', muted: '#8793ad',
        faint: '#5f6b84', accent: '#9cc4ff', accent2: '#78a9f5', accentInk: '#0a1220'
    },
    sakura: {
        bg: '#120d12', rail: '#171016', surface: '#1d141b', surface2: '#251a22', surface3: '#30222c',
        line: '#3d2b38', lineSoft: '#281c25', text: '#f7edf2', text2: '#d8c4ce', muted: '#a68d99',
        faint: '#7d6672', accent: '#f5b3d0', accent2: '#e08db4', accentInk: '#1b0d15'
    },
    ember: {
        bg: '#120e0b', rail: '#17120e', surface: '#1e1712', surface2: '#271d16', surface3: '#33261c',
        line: '#443326', lineSoft: '#2b2119', text: '#f7eee6', text2: '#d9c8b9', muted: '#a89382',
        faint: '#7f6d5e', accent: '#f0b878', accent2: '#d99a55', accentInk: '#1c1208'
    },
    mono: {
        bg: '#0d0e0f', rail: '#111314', surface: '#17191b', surface2: '#1d2022', surface3: '#262a2d',
        line: '#34393d', lineSoft: '#222629', text: '#f0f2f3', text2: '#c8cdd0', muted: '#90989d',
        faint: '#697176', accent: '#dfe6e9', accent2: '#b8c2c7', accentInk: '#101314'
    },
    light: {
        bg: '#f2efe5', rail: '#ebe7db', surface: '#fbf9f2', surface2: '#f2efe4', surface3: '#e9e5d8',
        line: '#d8d2c1', lineSoft: '#e3ded0', text: '#1a221b', text2: '#3d493c', muted: '#687565',
        faint: '#8b9687', accent: '#3e6b46', accent2: '#2f5536', accentInk: '#f7faef'
    },
    frost: {
        bg: '#eef2f6', rail: '#e6ebf1', surface: '#f9fbfd', surface2: '#eef3f8', surface3: '#e2e9f0',
        line: '#cfd9e3', lineSoft: '#dfe7ef', text: '#17202a', text2: '#3c4a59', muted: '#66788a',
        faint: '#8a99a8', accent: '#2f6f7a', accent2: '#245863', accentInk: '#f5fbfc'
    }
};

const S7_SEQ = [
    { id: 'midnight', at: 1.74 },
    { id: 'sakura', at: 2.46 },
    { id: 'ember', at: 3.18 },
    { id: 'mono', at: 3.90 },
    { id: 'light', at: 4.62 },
    { id: 'frost', at: 5.34 }
];

const S7_META = {
    grove: { name: 'Grove', hint: 'тёмная зелень' },
    midnight: { name: 'Полночь', hint: 'синий сумрак' },
    sakura: { name: 'Сакура', hint: 'розовая ночь' },
    ember: { name: 'Угли', hint: 'тёплый закат' },
    mono: { name: 'Графит', hint: 'строгий нейтральный' },
    light: { name: 'Светлая', hint: 'тёплая бумага' },
    frost: { name: 'Мороз', hint: 'холодный свет' }
};

const hexRgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
const rgbStr = (c) => `rgb(${Math.round(c[0])},${Math.round(c[1])},${Math.round(c[2])})`;
const mixRgb = (a, b, p) => a.map((v, i) => lerp(v, b[i], p));
const lumRgb = (c) => (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]) / 255;
const relLum = (c) => {
    const f = (v) => { v /= 255; return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); };
    return .2126 * f(c[0]) + .7152 * f(c[1]) + .0722 * f(c[2]);
};
const contrast = (a, b) => {
    const la = relLum(a);
    const lb = relLum(b);
    return (Math.max(la, lb) + .05) / (Math.min(la, lb) + .05);
};

const PAL7 = {};
Object.entries(THEMES7).forEach(([id, theme]) => {
    PAL7[id] = {};
    Object.entries(theme).forEach(([key, hex]) => { PAL7[id][key] = hexRgb(hex); });
});
PAL7.custom = {
    accent: hexRgb('#c4a7ff'),
    accent2: hexRgb('#9b7ee0'),
    accentInk: hexRgb('#160f24')
};

const s7Cards = {};
document.querySelectorAll('#s7themes .s7theme').forEach((el) => { s7Cards[el.dataset.theme] = el; });

const s7Sel = document.createElement('div');
s7Sel.className = 's7-sel';
$('s7themes').appendChild(s7Sel);

const s7Ring = document.createElement('div');
s7Ring.className = 's7-acc-ring';
$('s7accents').appendChild(s7Ring);

let s7Active = null;

function setS7Active(id) {
    if (id === s7Active) return;
    s7Active = id;
    Object.entries(s7Cards).forEach(([key, el]) => el.classList.toggle('is-active', key === id));
}

function setS7Palette(pal) {
    const root = S.s7;
    const set = (name, value) => root.style.setProperty(name, value);
    set('--t-bg', rgbStr(pal.bg));
    set('--t-rail', rgbStr(pal.rail));
    set('--t-surface', rgbStr(pal.surface));
    set('--t-surface-2', rgbStr(pal.surface2));
    set('--t-surface-3', rgbStr(pal.surface3));
    set('--t-line', rgbStr(pal.line));
    set('--t-line-soft', rgbStr(pal.lineSoft));
    set('--t-text', rgbStr(pal.text));
    set('--t-text-2', rgbStr(pal.text2));
    set('--t-muted', rgbStr(pal.muted));
    set('--t-faint', rgbStr(pal.faint));
    set('--t-accent', rgbStr(pal.accent));
    set('--t-accent-2', rgbStr(pal.accent2));
    set('--t-accent-ink', rgbStr(pal.accentInk));
    const accent = pal.accent.map(Math.round).join(',');
    set('--t-accent-soft', `rgba(${accent},.10)`);
    set('--t-glow', `rgba(${accent},.20)`);
    const stageAccent = lumRgb(pal.accent) < .5 ? mixRgb(pal.accent, [255, 255, 255], .55) : pal.accent;
    set('--t-accent-stage', rgbStr(stageAccent));
    const lum = lumRgb(pal.bg);
    set('--t-shadow', `rgba(0,0,0,${lerp(.62, .20, lum).toFixed(3)})`);
}

function s7State(u) {
    let from = 'grove';
    let to = 'grove';
    let p = 1;
    let last = 0;
    for (let i = 0; i < S7_SEQ.length; i++) {
        const change = S7_SEQ[i];
        if (u >= change.at) {
            from = to = change.id;
            p = 1;
            last = change.at;
        } else if (u >= change.at - .42) {
            from = i ? S7_SEQ[i - 1].id : 'grove';
            to = change.id;
            const fade = Math.abs(lumRgb(PAL7[from].bg) - lumRgb(PAL7[to].bg)) > .4 ? .16 : .42;
            p = eio(seg(u, change.at - fade, change.at));
            break;
        } else {
            break;
        }
    }
    return { from, to, p, last, id: p < .5 ? from : to };
}

function drawS7(t) {
    S.s7.style.opacity = env(t, S7_START, S7_END, .42, .30);
    const u = t - S7_START;

    const enter = eo(seg(u, 0, .58));
    const settle = eio(seg(u, 0, .95));
    const late = eio(seg(u, 5.92, 6.5));
    const win = $('s7win');
    win.style.opacity = enter;
    win.style.transform = `perspective(2200px) translateY(${(1 - enter) * 36 - late * 8}px) scale(${lerp(.975, 1, enter) + .012 * late}) rotateY(${lerp(-2.6, 0, settle)}deg)`;

    $('s7glow').style.opacity = (.45 + .35 * enter + .06 * Math.sin(u * 1.4)).toFixed(3);
    $('s7glow').style.transform = `scale(${1 + .02 * Math.sin(u * .8)})`;

    intro($('s7chapter'), u, .10, .5, 14);
    lines($('s7copy'), u, .24, .12, .7);
    const cp = eo(seg(u, .62, 1.08));
    const copy = $('s7copy');
    copy.querySelector('p').style.opacity = cp;
    copy.querySelector('p').style.transform = `translateY(${(1 - cp) * 16}px)`;

    const state = s7State(u);
    const pal = {};
    Object.keys(PAL7.grove).forEach((key) => { pal[key] = mixRgb(PAL7[state.from][key], PAL7[state.to][key], state.p); });

    const accentP = eio(seg(u, 5.70, 6.12));
    if (accentP > 0) {
        pal.accent = mixRgb(pal.accent, PAL7.custom.accent, accentP);
        pal.accent2 = mixRgb(pal.accent2, PAL7.custom.accent2, accentP);
    }

    // A straight colour blend between a dark and a light palette lands on
    // mid-grey, where neither white nor black text reads. Keep the text from
    // whichever palette has the better contrast against the blended background.
    const lum = lumRgb;
    const textSrc = contrast(PAL7[state.from].text, pal.bg) >= contrast(PAL7[state.to].text, pal.bg)
        ? PAL7[state.from]
        : PAL7[state.to];
    pal.text = textSrc.text;
    pal.text2 = textSrc.text2;
    pal.muted = textSrc.muted;
    pal.faint = textSrc.faint;
    pal.accentInk = accentP > .5
        ? PAL7.custom.accentInk
        : (lum(pal.accent) > .55 ? PAL7.grove.accentInk : PAL7.light.accentInk);
    setS7Palette(pal);

    const meta = S7_META[state.id];
    const nearest = S7_SEQ.reduce((best, c) => (Math.abs(u - c.at) < Math.abs(u - best.at) ? c : best), S7_SEQ[0]);
    const labelPulse = clamp(Math.abs(u - nearest.at) / .14);
    const nowBase = eo(seg(u, .80, 1.22));
    const now = $('s7now');
    now.style.opacity = nowBase * (.55 + .45 * labelPulse);
    now.style.transform = `translateY(${(1 - nowBase) * 14 + (1 - labelPulse) * 5}px)`;

    $('s7name').textContent = accentP > .45 ? 'Мороз' : meta.name;
    $('s7hint').textContent = accentP > .45 ? 'свой акцент' : meta.hint;
    $('s7wintag').textContent = meta.name;
    setS7Active(state.id);

    if (T.s7cards && T.s7cards[state.id]) {
        const card = T.s7cards[state.id];
        s7Sel.style.left = `${card.x}px`;
        s7Sel.style.top = `${card.y}px`;
        s7Sel.style.width = `${card.w}px`;
        s7Sel.style.height = `${card.h}px`;
        s7Sel.style.opacity = enter * clamp(Math.abs(u - nearest.at) / .16);
    }

    if (T.s7custom) {
        s7Ring.style.left = `${T.s7custom.x + T.s7custom.w / 2 - 16}px`;
        s7Ring.style.top = `${T.s7custom.y + T.s7custom.h / 2 - 16}px`;
        s7Ring.style.opacity = accentP;
        s7Ring.style.transform = `scale(${.72 + .28 * accentP})`;
    }
}

/* ---------- S4 ---------- */

const mods = {};
document.querySelectorAll('.mod').forEach((el) => { mods[el.dataset.name] = el; });

function drawS4old(t) {
    S.s4.style.opacity = env(t, 22.5, 29.4, .42, .34);

    intro($('s4chapter'), t, 22.6, .5, 14);
    const hp = eo(seg(t, 22.64, 23.2));
    $('s4head').style.opacity = hp;
    $('s4head').style.transform = `translateY(${(1 - hp) * 18}px)`;

    const typed = Math.min(6, Math.floor(seg(t, 23.12, 23.76) * 6.4));
    const erased = Math.min(6, Math.floor(seg(t, 26.1, 26.62) * 6.4));
    const n = Math.max(0, typed - erased);
    $('s4query').textContent = 'sodium'.slice(0, n);
    $('s4hint').style.opacity = n === 0 ? 1 : 0;
    $('s4caret').style.opacity = t > 22.95 && t < 27.2 && Math.floor(t * 2.4) % 2 === 0 ? 1 : 0;

    const filtering = t > 23.82 && t < 26.45;
    const names = ['sodium', 'iris', 'lithium', 'fabric', 'jei', 'xaero'];
    names.forEach((name, i) => {
        const el = mods[name];
        const p = eo(seg(t, 22.74 + i * .055, 23.3 + i * .055));
        const match = name === 'sodium' || name === 'fabric';
        const dim = filtering && !match ? .28 : 1;
        el.style.opacity = p * dim;
        el.style.transform = `translateY(${(1 - p) * 26}px) scale(${filtering && !match ? .985 : 1})`;
        el.style.borderColor = filtering && match ? 'rgba(200,232,163,.30)' : '#263327';
    });

    const sod = mods.sodium;
    const sodP = seg(t, 24.6, 25.36);
    const sodBtn = $('s4sodbtn');
    const sodDone = t > 25.4;
    sodBtn.classList.toggle('done', sodDone);
    sodBtn.querySelector('.mb-label').textContent = t < 24.58 ? 'Установить' : t < 25.4 ? 'Установка…' : 'Удалить';
    sodBtn.querySelector('.mb-prog').style.width = `${(t >= 24.58 && !sodDone ? sodP : 0) * 100}%`;

    const sodSw = sod.querySelector('.sw');
    sodSw.style.opacity = sodDone ? 1 : 0;
    const sodOn = (t > 25.4 && t < 27.32) || t > 27.96;
    sodSw.classList.toggle('on', sodOn && sodDone);
    $('s4sodst').textContent = !sodDone ? 'Не установлен' : sodOn ? 'Включён' : 'Выключен';
    if (sodDone && !sodOn) sod.style.opacity = `${.55}`;

    const dep = $('s4dep');
    dep.style.opacity = t > 25.42 ? 1 : 0;
    dep.textContent = '1 зависимость';

    const fab = mods.fabric;
    const fabP = seg(t, 25.0, 25.76);
    const fabBtn = $('s4fapbtn');
    const fabDone = t > 25.8;
    fabBtn.classList.toggle('done', fabDone);
    fabBtn.querySelector('.mb-label').textContent = t < 24.9 ? 'Установить' : t < 25.8 ? 'Установка…' : 'Удалить';
    fabBtn.querySelector('.mb-prog').style.width = `${(t >= 24.9 && !fabDone ? fabP : 0) * 100}%`;
    const fabSw = fab.querySelector('.sw');
    fabSw.style.opacity = fabDone ? 1 : 0;
    fabSw.classList.toggle('on', fabDone);
    $('s4fapst').textContent = fabDone ? 'Включён' : 'Не установлен';
    $('s4dep2').style.opacity = t > 24.86 ? 1 : 0;

    const toast = $('s4toast');
    const ti = eo(seg(t, 26.0, 26.34));
    const to = seg(t, 28.55, 28.85);
    toast.style.opacity = ti * (1 - to);
    toast.style.transform = `translateY(${(1 - ti) * 14 + to * 10}px)`;

    const push = eio(seg(t, 28.2, 29.35));
    $('s4grid').style.transform = `translateY(${-4 * push}px) scale(${1 + .03 * push})`;
    $('s4grid').style.transformOrigin = '28% 42%';

    drawCursorS4(t);
}

function drawCursorS4(t) {
    const el = $('s4cursor');
    if (!T.sodBtn || !T.sodSw) return;
    if (t < 24.0 || t > 28.1) { el.style.opacity = 0; return; }
    if (t < 26.9) {
        const p = eio(seg(t, 24.0, 24.5));
        const x = lerp(1700, T.sodBtn.x, p), y = lerp(900, T.sodBtn.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = 1 - seg(t, 25.5, 25.75);
        clickRing(el, t, 24.55);
    } else {
        const p = eio(seg(t, 26.9, 27.24));
        const x = lerp(T.sodBtn.x, T.sodSw.x, p), y = lerp(T.sodBtn.y, T.sodSw.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = seg(t, 26.9, 27.08) * (1 - seg(t, 27.9, 28.1));
        clickRing(el, t, 27.32);
        if (t > 27.6) clickRing(el, t, 27.96);
    }
}

function drawS4(t) { drawS4old(t - 6.4); }

/* ---------- S5 ---------- */

const LOGS = [
    [30.56, 'dim', '[12:04:01]', ' [main/INFO] Loading Minecraft 1.21.11'],
    [30.66, '', '[12:04:01]', ' [main/INFO] Fabric Loader 0.20.1'],
    [30.76, '', '[12:04:02]', ' [main/INFO] Java 25 (Grove) — 16 GB'],
    [30.86, '', '[12:04:02]', ' [main/INFO] 1 mod loaded: sodium'],
    [30.96, '', '[12:04:03]', ' [Render thread/INFO] OpenGL 4.6 · NVIDIA'],
    [31.06, 'dim', '[12:04:04]', ' [Render thread/INFO] Narrator library loaded'],
    [31.16, 'dim', '[12:04:05]', ' [main/INFO] Sound engine started'],
    [31.26, '', '[12:04:06]', ' [Render thread/INFO] Created: 1024x512 textures'],
    [31.36, '', '[12:04:07]', ' [main/INFO] Starting integrated server'],
    [31.46, '', '[12:04:08]', ' [Server thread/INFO] Preparing level "world"'],
    [31.56, '', '[12:04:09]', ' [Render thread/INFO] Loaded 431 recipes'],
    [31.66, 'ok', '[12:04:10]', ' [main/INFO] Done (3.812s)!'],
    [32.90, 'err', '[12:04:11]', ' [main/ERROR] Incompatible mods found!'],
    [33.02, 'err', '[12:04:11]', ' [main/ERROR] sodium 0.6.1 requires minecraft 1.21.4'],
    [33.14, 'err', '[12:04:11]', ' [main/ERROR] current version: 1.21.11'],
    [34.50, 'ok', '[12:04:13]', ' [Grove/INFO] sodium отключён — перезапустите игру']
];

function drawS5old(t) {
    S.s5.style.opacity = env(t, 29.3, 36.74, .42, .3);

    intro($('s5chapter'), t, 29.45, .5, 14);
    lines($('s5copy'), t, 29.56, .12, .68);
    const cp = seg(t, 29.86, 30.3);
    $('s5copy').querySelector('p').style.opacity = eo(cp);
    $('s5copy').querySelector('p').style.transform = `translateY(${(1 - eo(cp)) * 16}px)`;

    const ce = eo(seg(t, 29.52, 30.14));
    const te = eo(seg(t, 29.62, 30.24));
    const late = eio(seg(t, 35.0, 36.5));
    $('s5card').style.opacity = ce;
    $('s5card').style.transform = `translateX(${(1 - ce) * -54}px) scale(${1 + .012 * late})`;
    $('s5term').style.opacity = te;
    $('s5term').style.transform = `translateX(${(1 - te) * 54}px) scale(${1 + .012 * late})`;

    const pp = seg(t, 30.56, 31.56);
    const running = t > 30.55 && t < 31.6;
    const launched = t >= 31.6 && t < 32.95;
    const error = t >= 32.95 && t < 34.4;
    $('s5prog').style.width = `${running ? pp * 100 : launched ? 100 : 0}%`;
    $('s5playlabel').textContent = running ? 'Запускаю…' : launched ? 'Игра идёт' : 'Играть';

    const st = $('s5status');
    if (error) {
        st.style.color = '#e6937c';
        st.style.background = 'rgba(230,147,124,.10)';
        st.style.borderColor = 'rgba(230,147,124,.28)';
        st.lastChild.textContent = 'Ошибка';
    } else {
        st.style.color = '#c8e8a3';
        st.style.background = 'rgba(200,232,163,.07)';
        st.style.borderColor = 'rgba(200,232,163,.16)';
        st.lastChild.textContent = running ? 'Запускаю…' : launched ? 'Запущено' : 'Готов';
    }

    const body = $('s5log');
    const visible = LOGS.filter((l) => l[0] <= t);
    body.innerHTML = visible.map((l) => {
        const fade = clamp((t - l[0]) / .16);
        return `<span class="ln ${l[1]}" style="opacity:${fade}"><span class="ts">${l[2]}</span>${l[3]}</span>`;
    }).join('') + (t > 30.56 ? `<span class="ln dim" style="opacity:.5">▍</span>` : '');
    $('s5live').style.opacity = running || launched ? .85 : .25;

    const ok = t > 34.32;
    const dp = eo(seg(t, 33.1, 33.52));
    const diag = $('s5diag');
    diag.style.opacity = dp;
    diag.style.transform = `translateY(${(1 - dp) * 26}px) scale(${.97 + .03 * dp})`;
    diag.classList.toggle('ok', ok);
    $('s5diagico').querySelector('use').setAttribute('href', ok ? '#i-check' : '#i-alert');
    $('s5kicker').textContent = ok ? 'ГОТОВО' : 'ДИАГНОСТИКА';
    $('s5title').textContent = ok ? 'Sodium отключён' : 'Sodium не подходит';
    $('s5text').textContent = ok
        ? 'Сборка запустится без него. Мод останется в списке — включите, когда обновится.'
        : 'Мод собран для Minecraft 1.21.4, а сборка — на 1.21.11.';
    $('s5fix').style.display = ok ? 'none' : 'inline-flex';

    drawCursorS5(t, running);
}

function drawCursorS5(t, running) {
    const el = $('s5cursor');
    if (!T.play || !T.fix) return;
    if (t < 30.0 || t > 34.6) { el.style.opacity = 0; return; }
    if (t < 31.0) {
        const p = eio(seg(t, 30.0, 30.46));
        const x = lerp(1520, T.play.x, p), y = lerp(900, T.play.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = 1 - seg(t, 30.72, 30.95);
        clickRing(el, t, 30.5);
    } else {
        const p = eio(seg(t, 33.66, 34.1));
        const x = lerp(T.play.x, T.fix.x, p), y = lerp(T.play.y, T.fix.y, p);
        el.style.transform = `translate3d(${x - 4}px,${y - 3}px,0)`;
        el.style.opacity = 1 - seg(t, 34.34, 34.58);
        clickRing(el, t, 34.15);
    }
}

function drawS5(t) { drawS5old(t - 6.4); }

/* ---------- S6 ---------- */

function drawS6old(t) {
    S.s6.style.opacity = env(t, 36.62, 40.0, .5, .42);

    const ep = eo(seg(t, 36.74, 37.44));
    const end = $('s6end');
    end.style.opacity = ep;
    end.style.transform = `translate(-50%,-50%) translateY(${(1 - ep) * 30}px) scale(${.985 + .015 * ep})`;

    const mp = eo(seg(t, 36.7, 37.24));
    $('s6end').querySelector('.end-mark').style.opacity = mp;
    $('s6end').querySelector('.end-mark').style.transform = `translateY(${(1 - mp) * 18}px) scale(${.9 + .1 * mp})`;

    const tp = eo(seg(t, 37.28, 37.95));
    $('s6end').querySelector('.end-tag').style.opacity = tp;
    $('s6end').querySelector('.end-tag').style.transform = `translateY(${(1 - tp) * 20}px)`;

    const sp = eo(seg(t, 37.92, 38.48));
    $('s6end').querySelector('.end-sub').style.opacity = sp;

    $('s6r1').style.transform = `translate(-50%,-50%) scale(${1 + .03 * Math.sin(t * .5)})`;
    $('s6r2').style.transform = `translate(-50%,-50%) scale(${1 + .02 * Math.sin(t * .4 + 1)})`;
}

function drawS6(t) { drawS6old(t - 6.4); }

/* ---------- global ---------- */

function drawWave(t) {
    const idx = Math.min(1394, Math.max(0, Math.floor(t * 30)));
    const op = Math.max(
        seg(t, 2.3, 2.85) * (1 - seg(t, 5.15, 5.6)),
        seg(t, 43.45, 43.95) * (1 - seg(t, 45.7, 46.1))
    );
    waveEl.style.opacity = op;
    for (let i = 0; i < WAVE_BARS; i++) {
        const src = levels[Math.max(0, idx - (WAVE_BARS - 1 - i) * 2)] || 0;
        const h = .1 + .9 * src;
        waveBars[i].style.transform = `scaleY(${h.toFixed(3)})`;
    }
}

function drawGlobal(t) {
    $('timelineFill').style.transform = `scaleX(${t / 46.5})`;
    $('aurora').style.transform = `translate(${Math.sin(t * .12) * 18}px,${Math.cos(t * .09) * 14}px) scale(1.02)`;
    const f = Math.round(t * 30);
    $('grain').style.backgroundPosition = `${(f * 37) % 140}px ${(f * 61) % 140}px`;
}

function seek(t) {
    t = clamp(t, 0, 46.5);
    drawS1(t);
    drawS2(t);
    drawS3(t);
    drawS7(t);
    drawS4(t);
    drawS5(t);
    drawS6(t);
    drawWave(t);
    drawGlobal(t);
}

/* ---------- boot ---------- */

async function boot() {
    try {
        const r = await fetch('build/levels.json');
        levels = await r.json();
    } catch (e) {
        levels = new Array(1395).fill(.4);
    }

    await document.fonts.ready;
    await Promise.all([...document.images].map((img) => img.complete ? Promise.resolve() : new Promise((res) => { img.onload = img.onerror = res; })));

    // Measure click targets in their real transformed positions.
    seek(8.0); T.s2new = center($('s2new'));
    seek(9.6); T.s2create = center($('s2create'));
    seek(15.0); T.knobA = center($('s3knob'));
    seek(16.9); T.knobB = center($('s3knob'));
    seek(30.9); T.sodBtn = center($('s4sodbtn'));
    seek(33.7); T.sodSw = center(mods.sodium.querySelector('.sw'));
    seek(36.7); T.play = center($('s5play'));
    seek(40.4); T.fix = center($('s5fix'));

    seek(24.0);
    T.s7cards = {};
    document.querySelectorAll('#s7themes .s7theme').forEach((el) => {
        T.s7cards[el.dataset.theme] = { x: el.offsetLeft, y: el.offsetTop, w: el.offsetWidth, h: el.offsetHeight };
    });
    const custom = $('s7custom');
    T.s7custom = { x: custom.offsetLeft, y: custom.offsetTop, w: custom.offsetWidth, h: custom.offsetHeight };

    seek(0);
    window.sceneReady = true;
}

window.seek = seek;
boot();
