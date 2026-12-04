const state = {
    app: null,
    repository: 'grove-launcher/grove',
    accounts: [],
    instances: [],
    settings: null,
    javas: [],
    gpus: [],
    running: new Set(),
    view: 'dashboard',
    tasks: new Map(),
    pending: new Map(),
    early: new Map(),
    launch: null,
    mods: {
        instanceId: null,
        tab: 'search',
        type: 'mod',
        query: '',
        results: [],
        installed: [],
        loading: false,
        hasMore: false
    },
    logs: {
        instanceId: null,
        lines: [],
        crash: null,
        autoScroll: true
    },
    update: null,
    updateDownload: null,
    deviceCode: null,
    deviceCodeOpened: false,
    skin: { viewer: null, controls: null, raf: 0, key: null, canvas: null },
    skinEditor: { viewer: null, controls: null, raf: 0, modal: null, source: null, model: 'classic' },
    modal: null
};

const LOADERS = [
    { id: 'vanilla', label: 'Vanilla' },
    { id: 'fabric', label: 'Fabric' },
    { id: 'quilt', label: 'Quilt' },
    { id: 'forge', label: 'Forge' },
    { id: 'neoforge', label: 'NeoForge' }
];

const CONTENT_TYPES = [
    {
        id: 'mod',
        label: 'Моды',
        singular: 'мод',
        genitive: 'мода',
        folder: 'mods',
        icon: 'package',
        placeholder: 'Например, Sodium, JEI или Create',
        searchHint: 'Подбор под вашу версию и загрузчик',
        installedHint: 'Файлы лежат в папке mods сборки',
        empty: 'Пока ни одного мода. Найдите что-нибудь в каталоге, и Grove поставит нужные зависимости сам.',
        removeTitle: 'Удалить мод?',
        removeLabel: 'Удалить мод',
        needsLoader: true
    },
    {
        id: 'resourcepack',
        label: 'Ресурспаки',
        singular: 'ресурспак',
        genitive: 'ресурспака',
        folder: 'resourcepacks',
        icon: 'palette',
        placeholder: 'Например, Faithful, Fresh Animations или Stay True',
        searchHint: 'Текстуры и звуки для любой сборки',
        installedHint: 'Файлы лежат в папке resourcepacks сборки',
        empty: 'Пока ни одного ресурспака. Выберите его в каталоге — Grove скачает и положит в нужную папку.',
        removeTitle: 'Удалить ресурспак?',
        removeLabel: 'Удалить ресурспак',
        needsLoader: false
    },
    {
        id: 'shader',
        label: 'Шейдеры',
        singular: 'шейдер',
        genitive: 'шейдера',
        folder: 'shaderpacks',
        icon: 'sparkles',
        placeholder: 'Например, Complementary, BSL или Solas',
        searchHint: 'Нужен Iris или OptiFine в сборке',
        installedHint: 'Файлы лежат в папке shaderpacks сборки',
        empty: 'Пока ни одного шейдера. Установите Iris или OptiFine, затем добавьте шейдер из каталога.',
        removeTitle: 'Удалить шейдер?',
        removeLabel: 'Удалить шейдер',
        needsLoader: false
    },
    {
        id: 'datapack',
        label: 'Датапаки',
        singular: 'датапак',
        genitive: 'датапака',
        folder: 'datapacks',
        icon: 'scroll',
        placeholder: 'Например, Terralith, Incendium или Vanilla Tweaks',
        searchHint: 'Можно поставить в мир или в папку сборки',
        installedHint: 'Файлы лежат в datapacks или saves/<мир>/datapacks',
        empty: 'Пока ни одного датапака. Выберите его в каталоге и укажите мир, если он уже создан.',
        removeTitle: 'Удалить датапак?',
        removeLabel: 'Удалить датапак',
        needsLoader: false
    }
];

const PLATFORM = {
    MICROSOFT: {
        className: 'ms',
        title: 'Microsoft',
        svg: `<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="3" width="8" height="8" fill="#f25022"/><rect x="13" y="3" width="8" height="8" fill="#7fba00"/><rect x="3" y="13" width="8" height="8" fill="#00a4ef"/><rect x="13" y="13" width="8" height="8" fill="#ffb900"/></svg>`
    },
    ELY_BY: {
        className: 'ely',
        title: 'Ely.by',
        svg: `<svg viewBox="0 0 389 365.16" aria-hidden="true"><path fill="currentColor" d="M130 161H37V257H145V285H0V19H144V47H37V133H130V161Z"/><path fill="currentColor" d="M213 285H177V0H213V285Z"/><path fill="currentColor" d="M319 246.42L353 104.42H395L329 331.42C323.93 348.49 318.46 362.03 309 370.91C299.54 379.79 291.1 382.58 279 382.58C274.33 382.58 265.11 380.93 258 379.42L262.11 352.42C262.11 352.42 281 354.2 284.8 348.05C289.34 343.79 293.51 334.59 297.01 323.57L303.01 300.41L245.01 104.41H286.01L319 246.41Z" transform="translate(-6 -17.42)"/></svg>`
    },
    OFFLINE: {
        className: 'offline',
        title: 'Офлайн-аккаунт',
        svg: `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3a7 7 0 0 0-7 7c0 2.2 1 4.1 2.7 5.3V18a1 1 0 0 0 1 1h1v1.3h1.8V19h1.4v1.3H15V19h1a1 1 0 0 0 1-1v-2.7A6.6 6.6 0 0 0 19 10a7 7 0 0 0-7-7Zm-2.7 5.8a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3Zm5.4 0a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3ZM12 12.6l1.3 1.4h-2.6Z" fill="currentColor" fill-rule="evenodd"/></svg>`
    }
};

const $ = (selector, root = document) => root.querySelector(selector);

function icon(name) {
    return `<svg class="icon" aria-hidden="true"><use href="#i-${name}"></use></svg>`;
}

function esc(value) {
    return String(value ?? '')
        .replaceAll('&', '&amp;')
        .replaceAll('<', '&lt;')
        .replaceAll('>', '&gt;')
        .replaceAll('"', '&quot;')
        .replaceAll("'", '&#39;');
}

function loaderLabel(id) {
    return LOADERS.find(loader => loader.id === id)?.label || id || 'Vanilla';
}

function stableGameVersion(version) {
    if (!version) return false;
    if (typeof version.stable === 'boolean') return version.stable;
    if (version.type) return version.type === 'release';
    return !/-(pre|rc|snapshot)/i.test(version.id || '');
}

function activeAccount() {
    return state.accounts.find(account => account.active) || state.accounts[0] || null;
}

function activeInstance() {
    const selected = state.settings?.activeInstanceId;
    return state.instances.find(instance => instance.id === selected) || state.instances[0] || null;
}

function skinSource(account) {
    if (account?.skinUrl) {
        return `/api/skin?url=${encodeURIComponent(account.skinUrl)}`;
    }
    return 'assets/steve.png';
}

function accountHead(account) {
    const style = account ? ` style="background-image:url('${esc(skinSource(account))}')"` : '';
    return `<span class="account-head ${account ? '' : 'is-empty'}"${style}></span>`;
}

function platformBadge(type) {
    const badge = PLATFORM[type] || PLATFORM.OFFLINE;
    return `<span class="platform-badge ${badge.className}" title="${badge.title}" aria-label="${badge.title}">${badge.svg}</span>`;
}

function contentTypeMeta(id) {
    return CONTENT_TYPES.find(type => type.id === id) || CONTENT_TYPES[0];
}

function contentTypeOf(mod) {
    return mod?.contentType || 'mod';
}

function installedForType() {
    return state.mods.installed.filter(mod => contentTypeOf(mod) === state.mods.type);
}

function installedLocationLabel(mod) {
    const location = mod?.location || '';
    if (contentTypeOf(mod) === 'datapack' && location.startsWith('saves/')) {
        const world = location.split('/')[1];
        return world ? `Мир: ${world}` : '';
    }
    return '';
}

function memoryGb(mb) {
    const value = (mb || 0) / 1024;
    return (Math.round(value * 10) / 10).toString().replace('.', ',');
}

function formatDownloads(value) {
    const number = Number(value || 0);
    if (number >= 1000000) {
        return `${(number / 1000000).toFixed(number >= 10000000 ? 0 : 1).replace('.', ',')} млн`;
    }
    if (number >= 1000) {
        return `${(number / 1000).toFixed(number >= 10000 ? 0 : 1).replace('.', ',')} тыс.`;
    }
    return String(number);
}

function formatSize(value) {
    const bytes = Number(value || 0);
    if (!bytes) return '';
    if (bytes >= 1024 * 1024 * 1024) return `${(bytes / 1073741824).toFixed(1).replace('.', ',')} ГБ`;
    if (bytes >= 1024 * 1024) return `${Math.round(bytes / 1048576)} МБ`;
    if (bytes >= 1024) return `${Math.round(bytes / 1024)} КБ`;
    return `${bytes} Б`;
}

function formatDate(iso) {
    if (!iso) return '';
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) return '';
    return date.toLocaleDateString('ru-RU', { day: 'numeric', month: 'short' });
}

function playedLabel(iso) {
    if (!iso) return 'Ещё не запускали';
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) return 'Ещё не запускали';
    const now = new Date();
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const day = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
    const diff = Math.round((start - day) / 86400000);
    if (diff === 0) return 'Сегодня';
    if (diff === 1) return 'Вчера';
    if (diff > 1 && diff < 7) return `${diff} дня назад`;
    return date.toLocaleDateString('ru-RU', { day: 'numeric', month: 'long' });
}

function sigil(id) {
    let hash = 2166136261;
    for (let i = 0; i < id.length; i++) {
        hash ^= id.charCodeAt(i);
        hash = Math.imul(hash, 16777619);
    }
    const cells = [];
    for (let y = 0; y < 5; y++) {
        for (let x = 0; x < 3; x++) {
            const on = ((hash >>> ((x * 5 + y) % 30)) & 1) === 1;
            cells.push({ x, y, on });
            if (x < 2) cells.push({ x: 4 - x, y, on });
        }
    }
    cells.sort((a, b) => a.y - b.y || a.x - b.x);
    return `<span class="sigil" aria-hidden="true">${cells.map(cell =>
        `<i style="${cell.on ? `background:var(--accent);opacity:${0.4 + ((cell.x + cell.y) % 3) * 0.2}` : ''}"></i>`
    ).join('')}</span>`;
}

const THEMES = [
    { id: 'system', label: 'Системная', hint: 'Как в Windows', tone: 'auto', bg: '#0c100d', surface: '#151b16', accent: '#c8e8a3' },
    { id: 'grove', label: 'Grove', hint: 'Тёмная зелень', tone: 'dark', bg: '#0c100d', surface: '#151b16', accent: '#c8e8a3' },
    { id: 'midnight', label: 'Полночь', hint: 'Синий сумрак', tone: 'dark', bg: '#0a0e18', surface: '#131a2a', accent: '#9cc4ff' },
    { id: 'sakura', label: 'Сакура', hint: 'Розовая ночь', tone: 'dark', bg: '#120d12', surface: '#1d141b', accent: '#f5b3d0' },
    { id: 'ember', label: 'Угли', hint: 'Тёплый закат', tone: 'dark', bg: '#120e0b', surface: '#1e1712', accent: '#f0b878' },
    { id: 'mono', label: 'Графит', hint: 'Строгий нейтральный', tone: 'dark', bg: '#0d0e0f', surface: '#17191b', accent: '#dfe6e9' },
    { id: 'light', label: 'Светлая', hint: 'Тёплая бумага', tone: 'light', bg: '#f2efe5', surface: '#fbf9f2', accent: '#3e6b46' },
    { id: 'frost', label: 'Мороз', hint: 'Холодный свет', tone: 'light', bg: '#eef2f6', surface: '#f9fbfd', accent: '#2f6f7a' }
];

const THEME_ALIASES = { dark: 'grove' };

const ACCENTS = [
    { label: 'Лайм', hex: '#c8e8a3' },
    { label: 'Мята', hex: '#8fe3c0' },
    { label: 'Небо', hex: '#9cc4ff' },
    { label: 'Лаванда', hex: '#c4a7ff' },
    { label: 'Роза', hex: '#f5a3c7' },
    { label: 'Янтарь', hex: '#f2c879' },
    { label: 'Коралл', hex: '#f29b82' },
    { label: 'Лёд', hex: '#a9e4ef' }
];

function themeById(id) {
    const key = THEME_ALIASES[id] || id;
    return THEMES.find(theme => theme.id === key) || THEMES[0];
}

function resolvedTheme(id) {
    const theme = themeById(id);
    if (theme.id !== 'system') return theme;
    return themeById(window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'grove');
}

function readStoredAccent() {
    try {
        return normalizeAccent(localStorage.getItem('grove.accent'));
    } catch (ignored) {
        return null;
    }
}

let currentTheme = 'system';
let currentAccent = readStoredAccent();

function normalizeAccent(value) {
    if (!value) return null;
    let hex = String(value).trim();
    if (!hex.startsWith('#')) hex = `#${hex}`;
    if (/^#[0-9a-f]{3}$/i.test(hex)) {
        hex = `#${hex.slice(1).split('').map(char => char + char).join('')}`;
    }
    return /^#[0-9a-f]{6}$/i.test(hex) ? hex.toLowerCase() : null;
}

function colorLuminance(r, g, b) {
    const channel = value => {
        const scaled = value / 255;
        return scaled <= 0.03928 ? scaled / 12.92 : ((scaled + 0.055) / 1.055) ** 2.4;
    };
    return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
}

function applyAccent(value, persist = true) {
    const root = document.documentElement;
    const hex = normalizeAccent(value);
    if (!hex) {
        currentAccent = null;
        ['--accent', '--accent-2', '--accent-ink', '--accent-soft', '--glow']
            .forEach(name => root.style.removeProperty(name));
        if (persist) {
            try {
                localStorage.removeItem('grove.accent');
            } catch (ignored) {
                // Storage can be blocked; the theme still applies.
            }
        }
        updateAccentSelection();
        return;
    }
    const r = parseInt(hex.slice(1, 3), 16);
    const g = parseInt(hex.slice(3, 5), 16);
    const b = parseInt(hex.slice(5, 7), 16);
    const luminance = colorLuminance(r, g, b);
    const light = luminance > 0.52;
    const inkDark = luminance > 0.40;
    const tone = root.dataset.tone || 'dark';
    const darken = tone === 'light' || light;
    const mix = (channel, target) => Math.round(channel + (target - channel) * 0.18);
    const accent2 = darken
        ? `rgb(${mix(r, 0)}, ${mix(g, 0)}, ${mix(b, 0)})`
        : `rgb(${mix(r, 255)}, ${mix(g, 255)}, ${mix(b, 255)})`;
    currentAccent = hex;
    root.style.setProperty('--accent', hex);
    root.style.setProperty('--accent-2', accent2);
    root.style.setProperty('--accent-ink', inkDark ? '#10160f' : '#f7faef');
    root.style.setProperty('--accent-soft', `rgba(${r}, ${g}, ${b}, ${tone === 'light' ? .08 : .12})`);
    root.style.setProperty('--glow', `0 14px 44px rgba(${r}, ${g}, ${b}, .18)`);
    if (persist) {
        try {
            localStorage.setItem('grove.accent', hex);
        } catch (ignored) {
            // Storage can be blocked; the accent still applies.
        }
    }
    updateAccentSelection();
}

function applyTheme(theme) {
    const wanted = themeById(theme).id;
    const resolved = resolvedTheme(wanted);
    const root = document.documentElement;
    currentTheme = wanted;
    root.dataset.theme = resolved.id;
    root.dataset.tone = resolved.tone;
    applyAccent(currentAccent, false);
    try {
        localStorage.setItem('grove.theme', wanted);
    } catch (ignored) {
        // A locked down profile may block storage; the theme still applies.
    }
}

window.matchMedia('(prefers-color-scheme: light)').addEventListener?.('change', () => {
    if (currentTheme === 'system') applyTheme('system');
});

function updateThemeSelection() {
    document.querySelectorAll('[data-action="pick-theme"]').forEach(button => {
        const active = button.dataset.themeId === currentTheme;
        button.classList.toggle('active', active);
        button.setAttribute('aria-checked', active ? 'true' : 'false');
    });
}

function updateAccentSelection() {
    document.querySelectorAll('[data-action="pick-accent"]').forEach(button => {
        const active = Boolean(currentAccent) && button.dataset.accent.toLowerCase() === currentAccent;
        button.classList.toggle('active', active);
        button.setAttribute('aria-checked', active ? 'true' : 'false');
    });
    const custom = document.getElementById('setAccent');
    if (custom) {
        custom.value = currentAccent || themeById(document.documentElement.dataset.theme).accent || '#c8e8a3';
    }
    const reset = document.querySelector('[data-action="reset-accent"]');
    if (reset) reset.disabled = !currentAccent;
}

function selectTheme(id) {
    const theme = themeById(id);
    const input = document.getElementById('setTheme');
    if (input) input.value = theme.id;
    applyTheme(theme.id);
    updateThemeSelection();
    persistAppearance();
}

let appearanceTimer = 0;

function persistAppearance() {
    clearTimeout(appearanceTimer);
    appearanceTimer = setTimeout(async () => {
        try {
            const saved = await call('settings.appearance', {
                theme: currentTheme,
                accent: currentAccent || ''
            });
            if (saved && state.settings) {
                state.settings.theme = saved.theme;
                state.settings.accent = saved.accent;
            }
        } catch (error) {
            toastError(error);
        }
    }, 180);
}

function toast(message, kind = 'ok', hint = '') {
    const root = $('#toasts');
    if (!root) return;
    const element = document.createElement('div');
    element.className = `toast ${kind === 'error' ? 'error' : ''}`;
    element.innerHTML = `${icon(kind === 'error' ? 'alert' : 'check')}<span>${esc(message)}${hint ? `<span class="toast-hint"> ${esc(hint)}</span>` : ''}</span>`;
    root.appendChild(element);
    setTimeout(() => {
        element.classList.add('out');
        setTimeout(() => element.remove(), 260);
    }, kind === 'error' ? 5200 : 3600);
}

function toastError(error) {
    const message = error?.message || 'Что-то пошло не так.';
    toast(message, 'error', error?.hint || '');
}

function call(method, params = {}) {
    return new Promise((resolve, reject) => {
        if (typeof window.cefQuery !== 'function') {
            reject({
                code: 'no-bridge',
                message: 'Окно открыто без лаунчера.',
                hint: 'Запустите Grove.exe, и интерфейс подключится к Java.'
            });
            return;
        }
        const id = `q${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
        window.cefQuery({
            request: JSON.stringify({ id, method, params }),
            persistent: false,
            onSuccess: raw => {
                let data;
                try {
                    data = JSON.parse(raw);
                } catch (error) {
                    reject({ code: 'bad-response', message: 'Лаунчер ответил неразборчиво.' });
                    return;
                }
                if (data.ok) {
                    resolve(data.result || {});
                } else {
                    reject(data.error || { code: 'unknown', message: 'Лаунчер не смог выполнить команду.' });
                }
            },
            onFailure: (code, message) => {
                reject({
                    code: String(code),
                    message: message || 'Связь с лаунчером прервалась.',
                    hint: 'Попробуйте ещё раз.'
                });
            }
        });
    });
}

function runTask(method, params, options = {}) {
    return new Promise((resolve, reject) => {
        call(method, params).then(response => {
            const taskId = response?.taskId;
            if (!taskId) {
                resolve(response);
                return;
            }
            const entry = { resolve, reject, options };
            state.pending.set(taskId, entry);
            ensureTask(taskId, options.label || 'Работаю', options);
            renderTasks();
            const queued = state.early.get(taskId);
            if (queued) {
                state.early.delete(taskId);
                applyTaskEvent(queued.type, queued.payload);
            }
        }).catch(reject);
    });
}

function ensureTask(id, label, options = {}) {
    let task = state.tasks.get(id);
    if (!task) {
        task = {
            id,
            label,
            status: 'running',
            done: 0,
            total: 0,
            detail: '',
            stage: '',
            kind: options.kind || null,
            instanceId: options.instanceId || null,
            silent: options.silent === true,
            startedAt: Date.now()
        };
        state.tasks.set(id, task);
    }
    if (label) task.label = label;
    if (options.kind) task.kind = options.kind;
    if (options.instanceId) task.instanceId = options.instanceId;
    if (options.silent) task.silent = true;
    return task;
}

function renderTasks() {
    const dock = $('#taskDock');
    if (!dock) return;
    const tasks = [...state.tasks.values()].filter(task => !task.silent && (task.status === 'running' || Date.now() - (task.finishedAt || 0) < 1600));
    if (!tasks.length) {
        dock.innerHTML = '';
        return;
    }
    dock.innerHTML = tasks.map(task => {
        const percent = task.total > 0 ? Math.min(100, Math.round(task.done / task.total * 100)) : null;
        const detail = task.detail || task.stage || (task.status === 'running' ? 'Секунду' : '');
        return `<div class="task ${task.status === 'error' ? 'error' : ''}">
            <div class="task-head">
                ${task.status === 'running' ? '<span class="spinner"></span>' : task.status === 'error' ? icon('alert') : icon('check')}
                <span>${esc(task.label)}</span>
                ${percent !== null ? `<span class="pct">${percent}%</span>` : ''}
            </div>
            ${detail ? `<div class="task-detail">${esc(detail)}</div>` : ''}
            ${percent !== null ? `<div class="progress-track"><div class="progress-fill" style="width:${percent}%"></div></div>` : ''}
        </div>`;
    }).join('');
}

function applyTaskEvent(type, payload) {
    const id = payload.id || payload.taskId;
    if (!id) return;
    if ((type === 'task.done' || type === 'task.error') && !state.pending.has(id)) {
        state.early.set(id, { type, payload });
        return;
    }
    if (type === 'task.start') {
        const options = state.pending.get(id)?.options || {};
        ensureTask(id, payload.label, options);
        renderTasks();
        return;
    }
    if (type === 'progress') {
        let task = state.tasks.get(id);
        if (!task) {
            const options = state.pending.get(id)?.options || {};
            task = ensureTask(id, options.label || 'Работаю', options);
        }
        task.done = payload.done || 0;
        task.total = payload.total || 0;
        task.detail = payload.detail || '';
        task.stage = payload.stage || '';
        if (task.kind === 'launch') {
            updateLaunchProgress(payload);
        }
        renderTasks();
        return;
    }
    if (type === 'task.done') {
        const entry = state.pending.get(id);
        state.pending.delete(id);
        const task = state.tasks.get(id);
        if (task) {
            task.status = 'done';
            task.finishedAt = Date.now();
            task.detail = 'Готово';
        }
        renderTasks();
        setTimeout(() => {
            state.tasks.delete(id);
            renderTasks();
        }, 1500);
        if (entry) {
            entry.resolve(payload.result || {});
        }
        return;
    }
    if (type === 'task.error') {
        const entry = state.pending.get(id);
        state.pending.delete(id);
        const task = state.tasks.get(id);
        if (task) {
            task.status = 'error';
            task.finishedAt = Date.now();
            task.detail = payload.error?.message || 'Не получилось';
        }
        renderTasks();
        setTimeout(() => {
            state.tasks.delete(id);
            renderTasks();
        }, 4200);
        if (entry) {
            entry.reject(payload.error || { message: 'Не получилось выполнить задачу.' });
        } else {
            toastError(payload.error);
        }
    }
}

function updateLaunchProgress(payload) {
    if (payload) {
        state.launch = {
            stage: payload.stage || 'Готовлю запуск',
            detail: payload.detail || '',
            done: payload.done || 0,
            total: payload.total || 0
        };
    } else {
        state.launch = null;
    }
    const box = document.getElementById('launchProgress');
    if (!box) return;
    if (!state.launch) {
        box.hidden = true;
        return;
    }
    box.hidden = false;
    const percent = state.launch.total > 0
        ? Math.min(100, Math.round(state.launch.done / state.launch.total * 100))
        : null;
    const stage = document.getElementById('launchStage');
    const detail = document.getElementById('launchDetail');
    const fill = document.getElementById('launchFill');
    if (stage) stage.textContent = state.launch.stage;
    if (detail) detail.textContent = state.launch.detail;
    if (fill) {
        fill.classList.toggle('indeterminate', percent === null);
        fill.style.width = `${percent ?? 0}%`;
    }
}

function renderAll() {
    renderRail();
    renderTopbar();
    renderView();
}

function renderRail() {
    const account = activeAccount();
    const head = $('#railHead');
    if (head) {
        head.className = `account-head ${account ? '' : 'is-empty'}`;
        head.style.backgroundImage = account ? `url('${skinSource(account)}')` : '';
    }
    const name = $('#railName');
    if (name) name.textContent = account ? account.username : 'Войти';
    const kind = $('#railKind');
    if (kind) {
        kind.classList.toggle('has-badge', !!account);
        if (account) {
            kind.innerHTML = platformBadge(account.type);
        } else {
            kind.textContent = 'Microsoft, Ely.by или офлайн';
        }
    }

    const list = $('#instanceList');
    if (list) {
        const active = activeInstance();
        if (!state.instances.length) {
            list.innerHTML = '<div class="rail-empty">Пока ни одной сборки. Нажмите плюс, чтобы создать первую.</div>';
        } else {
            list.innerHTML = state.instances.map(instance => `
                <button class="instance-item ${active?.id === instance.id ? 'active' : ''}" type="button" data-action="select-instance" data-id="${esc(instance.id)}">
                    ${sigil(instance.id)}
                    <span class="instance-copy">
                        <span class="instance-name">${esc(instance.name)}</span>
                        <span class="instance-meta">${esc(instance.minecraftVersion)} · ${esc(instance.loaderLabel)}</span>
                    </span>
                    ${state.running.has(instance.id) ? '<span class="instance-running" title="Игра запущена"></span>' : ''}
                </button>
            `).join('');
        }
    }

    const version = $('#appVersion');
    if (version) version.textContent = state.app ? `Grove ${state.app.version}` : 'Grove';
    const dot = $('#updateDot');
    if (dot) dot.hidden = !state.update?.available;
}

function renderTopbar() {
    const instance = activeInstance();
    const crumbs = $('#crumbs');
    if (crumbs) {
        let html = '<span>Сборки</span>';
        if (instance) {
            html += `<span class="sep">/</span><strong>${esc(instance.name)}</strong>`;
        }
        if (state.view === 'mods') html += '<span class="sep">/</span><span>Контент</span>';
        if (state.view === 'logs') html += '<span class="sep">/</span><span>Логи</span>';
        if (state.view === 'settings') html += '<span class="sep">/</span><span>Настройки</span>';
        crumbs.innerHTML = html;
    }
    const pill = $('#statusPill');
    if (pill) {
        const running = state.running.size > 0;
        const busy = [...state.tasks.values()].some(task => task.status === 'running' && !task.silent);
        pill.classList.toggle('running', running || busy);
        const label = pill.querySelector('span:last-child');
        if (label) label.textContent = busy ? 'Работаю' : running ? 'Игра идёт' : 'Готов';
    }
    const topName = $('#topAccountName');
    const account = activeAccount();
    if (topName) {
        topName.innerHTML = account
            ? `${esc(account.username)}${platformBadge(account.type)}`
            : 'Аккаунт';
    }
}

function renderView() {
    const view = $('#view');
    if (!view) return;
    if (!state.settings) return;
    if (!activeInstance() && state.view !== 'settings') {
        state.view = 'dashboard';
    }
    switch (state.view) {
        case 'mods':
            view.innerHTML = modsHtml();
            break;
        case 'logs':
            view.innerHTML = logsHtml();
            hydrateLogs();
            break;
        case 'settings':
            view.innerHTML = settingsHtml();
            updateThemeSelection();
            updateAccentSelection();
            break;
        default:
            view.innerHTML = dashboardHtml();
            mountSkinStage();
            break;
    }
}

function pageHead(eyebrow, title, subtitle, actions = '') {
    return `<div class="page-head">
        <div>
            <div class="eyebrow">${esc(eyebrow)}</div>
            <h1 class="page-title">${esc(title)}</h1>
            ${subtitle ? `<p class="page-sub">${subtitle}</p>` : ''}
        </div>
        ${actions ? `<div class="page-actions">${actions}</div>` : ''}
    </div>`;
}

function dashboardHtml() {
    const instance = activeInstance();
    if (!instance) return emptyHtml();
    const account = activeAccount();
    const running = state.running.has(instance.id);
    const launching = !!state.launch;
    const playLabel = running ? 'Остановить' : launching ? 'Запускаю' : account ? 'Играть' : 'Войти и играть';
    const playIcon = running ? 'stop' : 'play';
    const java = javaFor(instance);
    const launch = state.launch;
    const percent = launch && launch.total > 0
        ? Math.min(100, Math.round(launch.done / launch.total * 100))
        : null;

    return `<div class="page">
        <div class="hero">
            <section class="hero-main">
                <div class="hero-top">
                    <span class="chip accent">Активная сборка</span>
                    <span class="chip muted">${esc(instance.loaderLabel)}</span>
                    ${running ? '<span class="chip">Игра идёт</span>' : ''}
                </div>
                <h1 class="hero-title">${esc(instance.name)}</h1>
                <p class="hero-version">Minecraft ${esc(instance.minecraftVersion)}${instance.loader !== 'vanilla' && instance.loaderVersion ? ` · ${esc(instance.loaderLabel)} ${esc(instance.loaderVersion)}` : ''}</p>
                <div class="hero-stats">
                    <div class="hero-stat"><span class="label">Последний запуск</span><span class="value">${esc(playedLabel(instance.lastPlayed))}</span></div>
                    <div class="hero-stat"><span class="label">Память</span><span class="value">${memoryGb(instance.memoryMb)} ГБ</span></div>
                    <div class="hero-stat"><span class="label">Java</span><span class="value">${esc(java.label)}</span></div>
                </div>
                <div class="hero-actions">
                    <button class="btn primary large play-btn ${running ? 'running' : ''}" type="button" data-action="${running ? 'stop' : 'play'}" ${launching && !running ? 'disabled' : ''}>
                        ${icon(playIcon)}<span>${playLabel}</span>
                    </button>
                    <button class="btn" type="button" data-action="go" data-view="mods">${icon('grid')} Контент</button>
                    <button class="btn icon-only" type="button" data-action="open-folder" title="Папка сборки" aria-label="Папка сборки">${icon('folder')}</button>
                    <button class="btn icon-only" type="button" data-action="instance-settings" title="Настройки сборки" aria-label="Настройки сборки">${icon('settings')}</button>
                </div>
                <div class="hero-progress" id="launchProgress" ${launch ? '' : 'hidden'}>
                    <div class="line"><strong id="launchStage">${esc(launch?.stage || 'Готовлю запуск')}</strong><span id="launchDetail">${esc(launch?.detail || '')}</span></div>
                    <div class="progress-track"><div class="progress-fill ${percent === null ? 'indeterminate' : ''}" id="launchFill" style="width:${percent ?? 0}%"></div></div>
                </div>
            </section>
            <aside class="skin-stage">
                <canvas id="skinCanvas"></canvas>
                <div class="skin-floor"></div>
                <div class="skin-nametag ${account ? '' : 'is-guest'}">
                    <span class="skin-nametag-name">${esc(account?.username || 'Гость')}</span>
                    ${account ? platformBadge(account.type) : ''}
                </div>
                ${account?.type === 'MICROSOFT' ? `<button class="skin-edit" type="button" data-action="edit-skin" data-uuid="${esc(account.uuid)}" title="Сменить скин" aria-label="Сменить скин">${icon('shirt')}<span class="skin-edit-label">Сменить скин</span></button>` : ''}
                <div class="skin-meta">
                    <span class="skin-hint">Потяните, чтобы повернуть</span>
                    <span class="skin-badge">${account ? 'Скин аккаунта' : 'Пример скина'}</span>
                </div>
            </aside>
        </div>
        <div class="quick-grid">
            <button class="quick-card" type="button" data-action="go" data-view="settings">
                <span class="quick-icon">${icon('cpu')}</span>
                <span class="quick-title">Java</span>
                <span class="quick-value">${esc(java.label)}</span>
                <span class="quick-note">${esc(java.note)}</span>
                <span class="quick-arrow">${icon('arrow')}</span>
            </button>
            <button class="quick-card" type="button" data-action="instance-settings">
                <span class="quick-icon">${icon('memory')}</span>
                <span class="quick-title">Память</span>
                <span class="quick-value">${memoryGb(instance.memoryMb)} ГБ</span>
                <span class="quick-note">Выделено этой сборке</span>
                <span class="quick-arrow">${icon('arrow')}</span>
            </button>
            <button class="quick-card" type="button" data-action="go" data-view="mods">
                <span class="quick-icon">${icon('grid')}</span>
                <span class="quick-title">Контент</span>
                <span class="quick-value">${instance.modCount}</span>
                <span class="quick-note">Моды, ресурспаки, шейдеры и датапаки</span>
                <span class="quick-arrow">${icon('arrow')}</span>
            </button>
        </div>
        ${state.update?.available ? `<button class="update-banner" type="button" data-action="go" data-view="settings">
            <span class="quick-icon">${icon('download')}</span>
            <span class="update-banner-copy"><strong>Вышла версия ${esc(state.update.latestVersion)}</strong><span>Откройте настройки, чтобы скачать обновление.</span></span>
            ${icon('arrow')}
        </button>` : ''}
    </div>`;
}

function javaFor(instance) {
    if (instance.javaPath) {
        return { label: 'Своя', note: instance.javaPath };
    }
    if (state.settings?.javaPath) {
        return { label: 'Своя', note: state.settings.javaPath };
    }
    const required = instance.requiredJavaMajor || 21;
    const installed = state.javas.find(runtime => runtime.major === required && runtime.managed)
        || state.javas.find(runtime => runtime.major === required)
        || state.javas.find(runtime => runtime.major > required);
    if (installed) {
        const newer = installed.major > required;
        const note = installed.managed
            ? `Скачана Grove${installed.version ? ` · ${installed.version}` : ''}${newer ? `, требуется Java ${required}` : ''}`
            : `${installed.vendor || 'Системная'}${installed.version ? ` ${installed.version}` : ''}${newer ? `, требуется Java ${required}` : ''}`;
        return { label: `Java ${installed.major}`, note };
    }
    return { label: `Java ${required}`, note: 'Grove скачает её при первом запуске' };
}

function emptyHtml() {
    const account = activeAccount();
    return `<div class="page">
        <section class="empty">
            <svg class="empty-art" viewBox="0 0 168 120" fill="none" aria-hidden="true">
                <circle cx="124" cy="28" r="13" fill="currentColor" opacity=".22"/>
                <path d="M18 101h132" stroke="currentColor" stroke-width="2" stroke-linecap="round" opacity=".45"/>
                <path d="M62 98 84 42l22 56Z" fill="currentColor" opacity=".8"/>
                <path d="M36 98 52 60l16 38Z" fill="currentColor" opacity=".42"/>
                <path d="M116 98 132 60l16 38Z" fill="currentColor" opacity=".42"/>
                <path d="M84 24v22M74 38h20" stroke="currentColor" stroke-width="2" stroke-linecap="round" opacity=".5"/>
            </svg>
            <h1>Здесь будет ваш Minecraft</h1>
            <p>Создайте первую сборку: выберите версию, добавьте моды и запускайте игру в один клик. Grove сам скачает всё нужное.</p>
            <div class="empty-actions">
                <button class="btn primary large" type="button" data-action="new-instance">${icon('plus')} Создать сборку</button>
                <button class="btn large" type="button" data-action="open-modpacks">${icon('grid')} Готовые сборки</button>
                ${account ? '' : `<button class="btn large" type="button" data-action="open-accounts">${icon('user')} Войти в аккаунт</button>`}
            </div>
            <div class="empty-steps">
                <div class="empty-step"><div class="n">01</div><strong>Выберите версию</strong><span>Vanilla или сборка с Fabric, Quilt, Forge и NeoForge.</span></div>
                <div class="empty-step"><div class="n">02</div><strong>Добавьте моды</strong><span>Каталог Modrinth с подбором под вашу версию и загрузчик.</span></div>
                <div class="empty-step"><div class="n">03</div><strong>Играйте</strong><span>Отдельная папка, свой скин и понятные объяснения при крашах.</span></div>
            </div>
        </section>
    </div>`;
}

function modsHtml() {
    const instance = activeInstance();
    if (!instance) return emptyHtml();
    const mods = state.mods;
    const type = contentTypeMeta(mods.type);
    const installed = installedForType();
    const vanillaBlocked = type.needsLoader && instance.loader === 'vanilla';
    const head = pageHead(
        'Сборка',
        'Контент',
        `Для «${esc(instance.name)}»: Minecraft ${esc(instance.minecraftVersion)} и ${esc(instance.loaderLabel)}.`,
        `<button class="btn small" type="button" data-action="instance-settings">${icon('settings')} Настройки сборки</button>`
    );

    const kinds = `<div class="content-kinds" role="tablist" aria-label="Тип контента">
        ${CONTENT_TYPES.map(item => `<button class="kind-tab ${mods.type === item.id ? 'active' : ''}" type="button" data-action="mods-kind" data-kind="${item.id}" role="tab" aria-selected="${mods.type === item.id}">${icon(item.icon)}<span>${item.label}</span></button>`).join('')}
    </div>`;

    const tabs = `<div class="tabs" role="tablist">
        <button class="tab ${mods.tab === 'search' ? 'active' : ''}" type="button" data-action="mods-tab" data-tab="search" role="tab">Каталог</button>
        <button class="tab ${mods.tab === 'installed' ? 'active' : ''}" type="button" data-action="mods-tab" data-tab="installed" role="tab">Установленные <span class="faint">${installed.length}</span></button>
    </div>`;

    let body;
    if (mods.tab === 'installed') {
        body = installedHtml();
    } else if (vanillaBlocked) {
        body = `<div class="notice">${icon('alert')}<span>Моды работают на Fabric, Quilt, Forge или NeoForge. Создайте сборку с загрузчиком — ресурспаки, шейдеры и датапаки можно ставить и в Vanilla.</span></div>
            <div class="empty-actions" style="justify-content:flex-start;margin-top:18px">
                <button class="btn primary" type="button" data-action="new-instance">${icon('plus')} Создать сборку с модами</button>
            </div>`;
    } else {
        body = `<form class="search-row" id="modSearchForm">
            <div class="search-box">
                ${icon('search')}
                <input class="input" name="query" id="modQuery" value="${esc(mods.query)}" placeholder="${esc(type.placeholder)}" autocomplete="off">
            </div>
            <button class="btn" type="submit">${icon('search')} Искать</button>
        </form>
        ${searchResultsHtml()}`;
    }

    const hint = mods.tab === 'search' ? type.searchHint : type.installedHint;
    return `<div class="page">${head}${kinds}<div class="section-head">${tabs}<span class="hint">${esc(hint)}</span></div>${body}</div>`;
}

function searchResultsHtml() {
    const mods = state.mods;
    const type = contentTypeMeta(mods.type);
    if (mods.loading && !mods.results.length) {
        return `<div class="notice">${icon('search')}<span>Ищу подходящие ${esc(type.label.toLowerCase())} на Modrinth.</span></div>`;
    }
    if (!mods.results.length) {
        return `<div class="empty" style="padding:42px 30px 38px">
            <h1 style="font-size:24px">Ничего не нашлось</h1>
            <p style="margin-top:8px">Попробуйте другой запрос или проверьте, что для этой версии игры есть ${esc(type.label.toLowerCase())}.</p>
        </div>`;
    }
    return `<div class="mod-grid">${mods.results.map(result => `
        <button class="mod-card" type="button" data-action="mod-detail" data-project="${esc(result.projectId)}">
            <div class="mod-top">
                ${modIcon(result.iconUrl, result.title)}
                <div class="mod-copy">
                    <span class="mod-title">${esc(result.title)}</span>
                    <span class="mod-author">${esc(result.author || 'Автор не указан')}</span>
                </div>
            </div>
            <div class="mod-desc">${esc(result.description || 'Описание появится на странице проекта.')}</div>
            <div class="mod-foot">${icon('download')} ${formatDownloads(result.downloads)}<span class="spacer"></span><span>${esc((result.categories || []).slice(0, 2).join(' · '))}</span></div>
        </button>
    `).join('')}</div>
    ${mods.hasMore ? `<div class="empty-actions" style="justify-content:center;margin-top:20px"><button class="btn" type="button" data-action="mods-more">Показать ещё</button></div>` : ''}`;
}

function installedHtml() {
    const type = contentTypeMeta(state.mods.type);
    const installed = installedForType();
    if (!installed.length) {
        return `<div class="notice">${icon(type.icon)}<span>${esc(type.empty)}</span></div>`;
    }
    return `<div class="installed-list">${installed.map(mod => {
        const location = mod.location || mod.fileName;
        const world = installedLocationLabel(mod);
        const missing = mod.fileExists === false ? '<span class="badge">файл не найден</span>' : '';
        return `<div class="installed-row">
            ${modIcon(mod.iconUrl, mod.name)}
            <div class="installed-copy">
                <div class="installed-name">${esc(mod.name)}${missing}</div>
                <div class="installed-meta">${esc(mod.fileName)}${mod.versionNumber ? ` · ${esc(mod.versionNumber)}` : ''}${world ? ` · ${esc(world)}` : ''}</div>
            </div>
            <div class="row-actions">
                <button class="switch ${mod.enabled ? 'on' : ''}" type="button" data-action="mod-toggle" data-location="${esc(location)}" data-enabled="${mod.enabled}" aria-pressed="${mod.enabled}" title="${mod.enabled ? 'Выключить' : 'Включить'}"></button>
                <button class="mini-btn danger" type="button" data-action="mod-remove" data-location="${esc(location)}" title="Удалить ${esc(type.singular)}">${icon('trash')}</button>
            </div>
        </div>`;
    }).join('')}</div>`;
}

function modIcon(url, title) {
    if (url) {
        return `<img class="mod-icon" src="${esc(url)}" alt="" loading="lazy" data-letter="${esc((title || '?').slice(0, 1).toUpperCase())}">`;
    }
    return `<div class="mod-icon fallback">${esc((title || '?').slice(0, 1).toUpperCase())}</div>`;
}

function themePickerHtml() {
    return THEMES.map(theme => {
        const active = theme.id === currentTheme;
        const system = theme.id === 'system';
        return `<button class="theme-card${active ? ' active' : ''}" type="button" role="radio"
                aria-checked="${active}" data-action="pick-theme" data-theme-id="${theme.id}"
                title="${esc(theme.hint)}">
            <span class="theme-swatch${system ? ' is-system' : ''}"
                    style="--sw-bg:${theme.bg};--sw-surface:${theme.surface};--sw-accent:${theme.accent};">
                <span class="theme-swatch-rail"></span>
                <span class="theme-swatch-body"><i></i><i></i><i></i></span>
                <span class="theme-swatch-dot"></span>
            </span>
            <span class="theme-card-text">
                <strong>${esc(theme.label)}</strong>
                <small>${esc(theme.hint)}</small>
            </span>
        </button>`;
    }).join('');
}

function accentPickerHtml() {
    const theme = themeById(document.documentElement.dataset.theme || 'grove');
    const custom = currentAccent || theme.accent || '#c8e8a3';
    return `<div class="accent-row" role="radiogroup" aria-label="Акцентный цвет">
        ${ACCENTS.map(accent => `<button class="accent-swatch${currentAccent === accent.hex ? ' active' : ''}"
                type="button" role="radio" aria-checked="${currentAccent === accent.hex}"
                data-action="pick-accent" data-accent="${accent.hex}"
                style="--swatch:${accent.hex}" title="${accent.label}" aria-label="${accent.label}"></button>`).join('')}
        <label class="accent-custom" title="Свой цвет">
            <span class="accent-custom-well">
                <input type="color" id="setAccent" value="${custom}" aria-label="Свой акцентный цвет">
            </span>
            <span>Свой</span>
        </label>
        <button class="accent-reset" type="button" data-action="reset-accent" ${currentAccent ? '' : 'disabled'}>
            ${icon('refresh')} По теме
        </button>
    </div>`;
}

function settingsHtml() {
    const settings = state.settings;
    const gb = Math.round(settings.memoryMb / 1024);
    const ratio = (gb - 1) / 31;
    const gpus = state.gpus || [];
    const discrete = gpus.filter(gpu => gpu.kind === 'discrete');
    const integrated = gpus.filter(gpu => gpu.kind === 'integrated');
    const savedGpu = settings.gpu || 'auto';
    const selectedGpu = savedGpu === 'discrete' && !discrete.length
        ? 'auto'
        : savedGpu === 'integrated' && !integrated.length
            ? 'auto'
            : savedGpu;
    const gpuNames = list => list.map(gpu => gpu.name).join(', ');
    const gpuHint = !gpus.length
        ? 'Не удалось определить видеокарты. Windows выберет сам.'
        : discrete.length && integrated.length
            ? 'Авто выбирает дискретную карту, если она есть. Встроенная экономит батарею.'
            : discrete.length
                ? 'Авто запустит игру на дискретной карте.'
                : 'Дискретной карты нет. Игра пойдёт на встроенной графике.';
    const javaRows = state.javas.length
        ? state.javas.slice(0, 5).map(runtime => `<div class="java-row">
                <span class="badge ${runtime.managed ? 'accent' : ''}">${runtime.managed ? 'Grove' : 'Система'}</span>
                <span class="java-copy">
                    <span class="java-name">Java ${runtime.major}${runtime.vendor ? ` · ${esc(runtime.vendor)}` : ''}</span>
                    <span class="java-path mono" title="${esc(runtime.path)}">${esc(runtime.path)}</span>
                </span>
                <button class="mini-btn" type="button" data-action="use-java" data-path="${esc(runtime.path)}" title="Подставить этот путь">${icon('check')}</button>
            </div>`).join('')
        : '<div class="notice">' + icon('cpu') + '<span>Java пока не найдена. Grove скачает нужную версию при первом запуске игры.</span></div>';

    return `<div class="page settings-page">
        ${pageHead('Grove', 'Настройки', 'Общие параметры для новых сборок. Память и Java можно переопределить внутри каждой сборки.', `<button class="btn primary" type="submit" form="settingsForm">${icon('check')} Сохранить</button>`)}
        <form id="settingsForm" class="settings-layout" autocomplete="off">
            <div class="settings-stack">
                <section class="panel">
                    <h3>Игра</h3>
                    <p class="panel-sub">Сколько памяти дать и каким будет окно по умолчанию.</p>
                    <div class="field">
                        <label for="setMemory">Память</label>
                        <div class="range-row">
                            <input id="setMemory" type="range" min="1" max="32" step="1" value="${gb}" data-gb style="--ratio:${ratio}">
                            <span class="range-value" id="setMemoryValue">${memoryGb(settings.memoryMb)} ГБ</span>
                        </div>
                        <span class="help">Для лёгких сборок хватает 4 ГБ. Модовым сборкам может понадобиться 6 или 8 ГБ.</span>
                    </div>
                    <div class="field-row">
                        <div class="field"><label for="setWidth">Ширина окна</label><input class="input" id="setWidth" type="number" min="640" max="7680" value="${settings.width}"></div>
                        <div class="field"><label for="setHeight">Высота окна</label><input class="input" id="setHeight" type="number" min="480" max="4320" value="${settings.height}"></div>
                    </div>
                    ${toggleRow('fullscreen', 'Полный экран', 'Игра откроется без рамки и займёт весь монитор.', settings.fullscreen)}
                    <div class="field" style="margin-top:16px">
                        <label for="setGpu">Видеокарта для игры</label>
                        <select class="select" id="setGpu">
                            <option value="auto" ${selectedGpu === 'auto' ? 'selected' : ''}>Авто — дискретная, если есть</option>
                            <option value="discrete" ${selectedGpu === 'discrete' ? 'selected' : ''} ${discrete.length ? '' : 'disabled'}>Дискретная${discrete.length ? ` · ${esc(gpuNames(discrete))}` : ' — не найдена'}</option>
                            <option value="integrated" ${selectedGpu === 'integrated' ? 'selected' : ''} ${integrated.length ? '' : 'disabled'}>Встроенная${integrated.length ? ` · ${esc(gpuNames(integrated))}` : ' — не найдена'}</option>
                        </select>
                        <span class="help">${esc(gpuHint)}</span>
                    </div>
                    ${gpus.length ? `<div class="java-list" style="margin-top:10px">${gpus.map(gpu => `<div class="java-row">
                        <span class="badge ${gpu.kind === 'discrete' ? 'accent' : ''}">${esc(gpu.kindLabel || gpu.kind)}</span>
                        <span class="java-copy"><span class="java-name">${esc(gpu.name)}</span></span>
                    </div>`).join('')}</div>` : ''}
                    <div class="field" style="margin-top:16px">
                        <label for="setJvmArgs">Аргументы Java</label>
                        <input class="input" id="setJvmArgs" value="${esc((settings.jvmArgs || []).join(' '))}" placeholder="-XX:+UseG1GC">
                        <span class="help">Необязательно. Пишите через пробел, Grove добавит их к запуску.</span>
                    </div>
                </section>
                <section class="panel">
                    <h3>Java</h3>
                    <p class="panel-sub">Grove умеет скачивать Temurin сам. Можно указать и свою установку.</p>
                    <div class="java-list">${javaRows}</div>
                    <div class="inline-row" style="margin-top:14px">
                        <button class="btn small" type="button" data-action="download-java">${icon('download')} Скачать Java 21</button>
                        <button class="btn small" type="button" data-action="open-url" data-url="https://adoptium.net/temurin/releases/">${icon('external')} Adoptium</button>
                    </div>
                    <div class="field" style="margin-top:16px;margin-bottom:0">
                        <label for="setJavaPath">Свой путь к java.exe</label>
                        <div class="inline-row">
                            <input class="input" id="setJavaPath" value="${esc(settings.javaPath || '')}" placeholder="Авто: Grove подберёт сам">
                            <button class="btn small" type="button" data-action="choose-java" data-target="setJavaPath">${icon('folder')} Выбрать</button>
                        </div>
                    </div>
                </section>
                <section class="panel">
                    <h3>Поведение</h3>
                    <p class="panel-sub">Мелочи, которые делают запуск удобнее.</p>
                    <div class="field">
                        <label>Тема</label>
                        <div class="theme-grid" role="radiogroup" aria-label="Тема оформления">${themePickerHtml()}</div>
                        <input type="hidden" id="setTheme" value="${currentTheme}">
                    </div>
                    <div class="field">
                        <label>Акцент</label>
                        ${accentPickerHtml()}
                        <span class="help">Цвет кнопок, ссылок и подсветки. Подходит к любой теме.</span>
                    </div>
                    ${toggleRow('closeOnLaunch', 'Сворачивать при запуске', 'Grove спрячется в панель задач, игра останется на экране.', settings.closeOnLaunch)}
                    ${toggleRow('autoUpdate', 'Проверять обновления', 'Тихая проверка при старте. Ничего не скачается без вашего согласия.', settings.autoUpdate)}
                    ${toggleRow('showSnapshots', 'Показывать снапшоты', 'В списке версий появятся экспериментальные сборки Minecraft.', settings.showSnapshots)}
                </section>
            </div>
            <aside class="settings-side">
                <div class="about-card">
                    <div class="about-mark">${icon('grove')}</div>
                    <h3>Grove</h3>
                    <p>Тихий лаунчер для Minecraft. Версия ${esc(state.app?.version || '')}. Сборки, моды и аккаунты живут в одной папке.</p>
                    <div class="about-links">
                        <button class="link-row" type="button" data-action="open-url" data-url="https://github.com/${esc(state.repository)}/releases">${icon('external')} Релизы и обновления</button>
                        <button class="link-row" type="button" data-action="open-root">${icon('folder')} Папка лаунчера</button>
                    </div>
                </div>
                ${updateCardHtml()}
                <div class="panel">
                    <h3>Помощь</h3>
                    <p class="panel-sub">Если что-то не запускается, откройте логи: Grove объяснит причину простыми словами.</p>
                    <button class="btn small" type="button" data-action="go" data-view="logs">${icon('terminal')} Открыть логи</button>
                </div>
            </aside>
        </form>
    </div>`;
}

function toggleRow(flag, title, description, on) {
    return `<div class="toggle-row">
        <div class="toggle-copy"><strong>${esc(title)}</strong><span>${esc(description)}</span></div>
        <button class="switch ${on ? 'on' : ''}" type="button" data-action="toggle-flag" data-flag="${flag}" aria-pressed="${on}"></button>
    </div>`;
}

function updateCardHtml() {
    const update = state.update;
    const current = state.app?.version || '';
    let body;
    if (!update) {
        body = `<p class="panel-sub">Проверю GitHub, когда вы нажмёте кнопку. Без вашего согласия ничего не скачивается.</p>
            <button class="btn small" type="button" data-action="check-update">${icon('refresh')} Проверить обновления</button>`;
    } else if (update.available) {
        const notes = update.notes ? `<p class="help" style="margin-top:10px">${esc(update.notes.slice(0, 320))}${update.notes.length > 320 ? '…' : ''}</p>` : '';
        const action = state.updateDownload
            ? `<button class="btn small primary" type="button" data-action="install-update">${icon('play')} Установить и перезапустить</button>`
            : update.downloadUrl
                ? `<button class="btn small primary" type="button" data-action="download-update">${icon('download')} Скачать ${esc(update.assetName || 'обновление')}</button>`
                : `<button class="btn small" type="button" data-action="open-url" data-url="${esc(update.pageUrl || '')}">${icon('external')} Открыть релиз</button>`;
        body = `<p class="panel-sub">Версия ${esc(update.latestVersion)} уже доступна. Сейчас у вас ${esc(current)}.</p>
            ${notes}
            <div class="inline-row" style="margin-top:14px;flex-wrap:wrap">${action}
            <button class="btn small ghost" type="button" data-action="open-url" data-url="${esc(update.pageUrl || '')}">Что нового</button></div>`;
    } else {
        body = `<p class="panel-sub">${esc(update.message || 'У вас последняя версия.')}</p>
            <button class="btn small" type="button" data-action="check-update">${icon('refresh')} Проверить снова</button>`;
    }
    return `<div class="panel">
        <h3>Обновления</h3>
        ${body}
        <p class="help" style="margin-top:12px">Текущая версия: <span class="mono">${esc(current)}</span></p>
    </div>`;
}

function logsHtml() {
    const instance = activeInstance();
    if (!instance) return emptyHtml();
    const crash = state.logs.crash;
    return `<div class="page">
        ${pageHead('Сборка', 'Логи и краши', `Последние строки из logs/latest.log сборки «${esc(instance.name)}».`, `<button class="btn small" type="button" data-action="instance-settings">${icon('settings')} Настройки сборки</button>`)}
        ${crash?.found ? crashCard(crash) : ''}
        <div class="log-toolbar">
            <button class="btn small" type="button" data-action="refresh-logs">${icon('refresh')} Обновить</button>
            <button class="btn small" type="button" data-action="open-folder">${icon('folder')} Папка сборки</button>
            <span class="spacer"></span>
            <span class="muted">Автопрокрутка</span>
            <button class="switch ${state.logs.autoScroll ? 'on' : ''}" type="button" data-action="toggle-autoscroll" aria-pressed="${state.logs.autoScroll}"></button>
        </div>
        <div class="terminal">
            <div class="terminal-head">
                <span class="terminal-dots"><i></i><i></i><i></i></span>
                <span>latest.log</span>
                <span class="spacer"></span>
                <span id="logCount">${state.logs.lines.length} строк</span>
            </div>
            <div class="terminal-body" id="logBody"></div>
        </div>
    </div>`;
}

function crashCard(crash) {
    return `<div class="crash-card">
        <div class="crash-head">
            <span class="crash-icon">${icon('alert')}</span>
            <div>
                <h2>${esc(crash.title || 'Игра закрылась с ошибкой')}</h2>
                <p class="summary">${esc(crash.summary || '')}</p>
            </div>
        </div>
        ${crash.steps?.length ? `<ol class="crash-steps">${crash.steps.map(step => `<li>${esc(step)}</li>`).join('')}</ol>` : ''}
        ${crash.mods?.length ? `<div class="crash-mods">${crash.mods.map(mod => `<span class="chip">${esc(mod)}</span>`).join('')}</div>` : ''}
        ${crash.logPath ? `<p class="help mono" style="margin-top:14px">${esc(crash.logPath)}</p>` : ''}
    </div>`;
}

function hydrateLogs() {
    const body = document.getElementById('logBody');
    if (!body) return;
    body.innerHTML = '';
    if (!state.logs.lines.length) {
        const empty = document.createElement('div');
        empty.className = 'terminal-empty';
        empty.textContent = 'Пока пусто. Запустите игру, и здесь появятся строки.';
        body.appendChild(empty);
        return;
    }
    const fragment = document.createDocumentFragment();
    for (const line of state.logs.lines) fragment.appendChild(logLine(line));
    body.appendChild(fragment);
    body.scrollTop = body.scrollHeight;
}

function logLine(text) {
    const element = document.createElement('div');
    element.className = 'log-line';
    if (/ERROR|FATAL|Exception|Caused by/i.test(text)) element.classList.add('err');
    else if (/WARN/i.test(text)) element.classList.add('warn');
    element.textContent = text;
    return element;
}

function appendLogs(lines) {
    const instance = activeInstance();
    if (!instance || state.logs.instanceId !== instance.id || state.view !== 'logs') return;
    const body = document.getElementById('logBody');
    if (!body) return;
    const nearBottom = body.scrollHeight - body.scrollTop - body.clientHeight < 90;
    const empty = body.querySelector('.terminal-empty');
    if (empty) empty.remove();
    const fragment = document.createDocumentFragment();
    for (const item of lines) {
        if (item?.instanceId && item.instanceId !== instance.id) continue;
        const text = item?.line;
        if (typeof text !== 'string') continue;
        state.logs.lines.push(text);
        fragment.appendChild(logLine(text));
    }
    if (state.logs.lines.length > 4000) {
        state.logs.lines.splice(0, state.logs.lines.length - 4000);
    }
    body.appendChild(fragment);
    while (body.childElementCount > 4000) body.firstElementChild.remove();
    if (state.logs.autoScroll || nearBottom) body.scrollTop = body.scrollHeight;
    const count = document.getElementById('logCount');
    if (count) count.textContent = `${state.logs.lines.length} строк`;
}

/* Actions */

function go(view) {
    state.view = view;
    renderTopbar();
    renderView();
    if (view === 'mods') ensureMods();
    if (view === 'logs') loadLogs();
}

async function selectInstance(id) {
    if (state.settings.activeInstanceId === id) {
        go('dashboard');
        return;
    }
    state.settings.activeInstanceId = id;
    state.view = 'dashboard';
    state.mods.instanceId = null;
    state.logs.instanceId = null;
    state.logs.lines = [];
    state.logs.crash = null;
    renderAll();
    try {
        await call('instances.select', { id });
    } catch (error) {
        toastError(error);
    }
}

async function refreshInstances() {
    try {
        const instances = await call('instances.list');
        state.instances = Array.isArray(instances) ? instances : [];
        const selected = state.instances.find(instance => instance.id === state.settings?.activeInstanceId);
        if (!selected && state.instances.length) {
            state.settings.activeInstanceId = state.instances[0].id;
            call('instances.select', { id: state.instances[0].id }).catch(() => {});
        }
        if (!state.instances.length) state.settings.activeInstanceId = null;
        renderAll();
    } catch (error) {
        toastError(error);
    }
}

let instancesTimer = 0;
function scheduleInstances() {
    clearTimeout(instancesTimer);
    instancesTimer = setTimeout(refreshInstances, 140);
}

async function refreshAccounts() {
    try {
        state.accounts = await call('accounts.list');
        renderAll();
    } catch (error) {
        toastError(error);
    }
}

async function refreshSettings() {
    try {
        state.settings = await call('settings.get');
        currentAccent = normalizeAccent(state.settings.accent);
        applyTheme(state.settings.theme);
        if (state.view === 'settings') renderView();
    } catch (error) {
        toastError(error);
    }
}

async function refreshJavas() {
    try {
        state.javas = await call('java.list');
        if (state.view === 'settings') renderView();
    } catch (error) {
        toastError(error);
    }
}

async function playInstance(instance) {
    if (!instance) return;
    if (state.running.has(instance.id)) {
        try {
            await call('game.stop', { id: instance.id });
            toast('Останавливаю игру');
        } catch (error) {
            toastError(error);
        }
        return;
    }
    if (!activeAccount()) {
        toast('Сначала войдите в аккаунт', 'error');
        openAccounts();
        return;
    }
    state.launch = { stage: 'Готовлю запуск', detail: 'Проверяю файлы игры', done: 0, total: 0 };
    renderView();
    try {
        await runTask('game.launch', { id: instance.id }, {
            label: 'Запуск игры',
            kind: 'launch',
            instanceId: instance.id
        });
    } catch (error) {
        toastError(error);
    } finally {
        state.launch = null;
        updateLaunchProgress(null);
        if (state.view === 'dashboard') renderView();
        refreshInstances();
    }
}

async function ensureMods() {
    const instance = activeInstance();
    if (!instance) return;
    if (state.mods.instanceId === instance.id) return;
    state.mods = {
        instanceId: instance.id,
        tab: 'search',
        type: instance.loader === 'vanilla' ? 'resourcepack' : 'mod',
        query: '',
        results: [],
        installed: [],
        loading: false,
        hasMore: false
    };
    await loadInstalled();
    await searchMods('', true);
}

async function switchContentKind(kind) {
    if (state.mods.type === kind) return;
    state.mods.type = kind;
    state.mods.tab = 'search';
    state.mods.query = '';
    state.mods.results = [];
    state.mods.hasMore = false;
    state.mods.loading = false;
    if (state.view === 'mods') renderView();
    const instance = activeInstance();
    const type = contentTypeMeta(kind);
    if (instance && (!type.needsLoader || instance.loader !== 'vanilla')) {
        await searchMods('', true);
    }
}

async function loadInstalled() {
    const instance = activeInstance();
    if (!instance) return;
    try {
        state.mods.installed = await call('mods.installed', { id: instance.id });
        if (state.view === 'mods') renderView();
    } catch (error) {
        toastError(error);
    }
}

async function searchMods(query, reset) {
    const instance = activeInstance();
    const type = contentTypeMeta(state.mods.type);
    if (!instance || (type.needsLoader && instance.loader === 'vanilla')) return;
    const instanceId = instance.id;
    const typeId = type.id;
    state.mods.query = query;
    state.mods.loading = true;
    const offset = reset ? 0 : state.mods.results.length;
    if (reset) state.mods.results = [];
    if (state.view === 'mods') renderView();
    try {
        const result = await runTask('mods.search', {
            instanceId: instance.id,
            query,
            projectType: type.id,
            limit: 20,
            offset
        }, { label: `Поиск: ${type.label.toLowerCase()}` });
        if (state.mods.instanceId !== instanceId || state.mods.type !== typeId) return;
        const results = result.results || [];
        state.mods.results = reset ? results : state.mods.results.concat(results);
        state.mods.hasMore = results.length >= 20;
    } catch (error) {
        toastError(error);
    } finally {
        state.mods.loading = false;
        if (state.view === 'mods') renderView();
    }
}

async function loadLogs(showToast = false) {
    const instance = activeInstance();
    if (!instance) return;
    if (state.logs.instanceId !== instance.id) {
        state.logs.instanceId = instance.id;
        state.logs.lines = [];
        state.logs.crash = null;
    }
    try {
        const [logsResult, crash] = await Promise.all([
            call('game.logs', { id: instance.id, lines: 900 }),
            call('game.crash', { id: instance.id })
        ]);
        if (activeInstance()?.id !== instance.id) return;
        state.logs.lines = Array.isArray(logsResult?.lines) ? logsResult.lines : [];
        state.logs.crash = crash || null;
        if (state.view === 'logs') renderView();
        if (showToast) toast('Логи обновлены');
    } catch (error) {
        toastError(error);
    }
}

async function saveSettings() {
    if (!state.settings) return;
    const read = id => document.getElementById(id);
    const flag = name => document.querySelector(`.switch[data-flag="${name}"]`)?.classList.contains('on') || false;
    const payload = {
        memoryMb: Number(read('setMemory')?.value || 4) * 1024,
        width: Number(read('setWidth')?.value || 1280),
        height: Number(read('setHeight')?.value || 720),
        fullscreen: flag('fullscreen'),
        jvmArgs: read('setJvmArgs')?.value || '',
        theme: read('setTheme')?.value || 'system',
        closeOnLaunch: flag('closeOnLaunch'),
        autoUpdate: flag('autoUpdate'),
        showSnapshots: flag('showSnapshots'),
        javaPath: read('setJavaPath')?.value || '',
        gpu: read('setGpu')?.value || 'auto',
        accent: currentAccent || ''
    };
    try {
        const saved = await call('settings.save', payload);
        state.settings = saved;
        currentAccent = normalizeAccent(saved.accent);
        applyTheme(saved.theme);
        renderAll();
        toast('Настройки сохранены');
    } catch (error) {
        toastError(error);
    }
}

async function downloadJava() {
    try {
        const result = await runTask('java.download', { major: 21 }, { label: 'Загрузка Java 21' });
        await refreshJavas();
        toast(result.label ? `Java готова: ${result.label}` : 'Java установлена');
    } catch (error) {
        toastError(error);
    }
}

async function chooseJava(targetId) {
    try {
        const result = await call('app.chooseJava');
        const input = document.getElementById(targetId);
        if (result?.path && input) input.value = result.path;
    } catch (error) {
        toastError(error);
    }
}

async function checkUpdate(silent = false) {
    try {
        const info = await runTask('app.checkUpdate', {}, { label: 'Проверка обновлений', silent });
        if (state.update?.latestVersion !== info.latestVersion) {
            state.updateDownload = null;
        }
        state.update = info;
        renderRail();
        if (state.view === 'settings' || state.view === 'dashboard') renderView();
        if (info.available) {
            toast(`Вышла версия ${info.latestVersion}`);
        } else if (!silent) {
            toast(info.message || 'Обновлений нет');
        }
    } catch (error) {
        if (!silent) toastError(error);
    }
}

async function downloadUpdate() {
    if (!state.update?.downloadUrl) return;
    try {
        const result = await runTask('app.downloadUpdate', {
            url: state.update.downloadUrl,
            fileName: state.update.assetName || 'Grove-update.exe'
        }, { label: 'Загрузка обновления' });
        state.updateDownload = result;
        renderView();
        toast('Обновление скачано. Можно установить.');
    } catch (error) {
        toastError(error);
    }
}

async function installUpdate() {
    if (!state.updateDownload?.path) return;
    try {
        await call('app.openUpdate', { path: state.updateDownload.path });
    } catch (error) {
        toastError(error);
    }
}

/* Modal helpers */

function openModal({ title, subtitle, body, footer, wide = false, onMount }) {
    closeModal();
    const root = $('#modalRoot');
    root.innerHTML = `<div class="modal-backdrop" data-modal-backdrop>
        <div class="modal ${wide ? 'wide' : ''}" role="dialog" aria-modal="true" aria-label="${esc(title)}">
            <div class="modal-head">
                <div class="modal-head-copy">
                    <h2>${esc(title)}</h2>
                    ${subtitle ? `<p>${esc(subtitle)}</p>` : ''}
                </div>
                <button class="modal-close" type="button" data-close-modal aria-label="Закрыть">${icon('x')}</button>
            </div>
            <div class="modal-body">${body}</div>
            ${footer ? `<div class="modal-foot">${footer}</div>` : ''}
        </div>
    </div>`;
    const backdrop = root.querySelector('[data-modal-backdrop]');
    const modal = root.querySelector('.modal');
    state.modal = modal;
    backdrop.addEventListener('mousedown', event => {
        if (event.target === backdrop) closeModal();
    });
    if (onMount) onMount(modal);
    setTimeout(() => modal.querySelector('input, select, textarea, button')?.focus(), 40);
    return modal;
}

function closeModal() {
    disposeSkinEditor();
    const root = $('#modalRoot');
    if (root) root.innerHTML = '';
    state.modal = null;
    state.deviceCode = null;
}

function modalError(modal, error) {
    if (!modal) return;
    let box = modal.querySelector('.modal-error');
    if (!box) {
        box = document.createElement('div');
        box.className = 'modal-error';
        const foot = modal.querySelector('.modal-foot');
        modal.insertBefore(box, foot || null);
    }
    box.textContent = `${error?.message || 'Что-то пошло не так.'}${error?.hint ? ` ${error.hint}` : ''}`;
}

function confirmDialog(title, text, label, action) {
    const modal = openModal({
        title,
        body: `<p class="muted" style="margin:0;font-size:13px;line-height:1.55">${esc(text)}</p>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Отмена</button><button class="btn danger" type="button" id="confirmYes">${esc(label)}</button>`
    });
    const button = modal.querySelector('#confirmYes');
    button.addEventListener('click', async () => {
        button.disabled = true;
        try {
            await action();
            closeModal();
        } catch (error) {
            modalError(modal, error);
            button.disabled = false;
        }
    });
}

/* Accounts */

function accountRow(account) {
    return `<div class="account-row ${account.active ? 'active' : ''}">
        <button class="account-pick" type="button" data-action="use-account" data-uuid="${esc(account.uuid)}">
            ${accountHead(account)}
            <span class="account-row-copy">
                <span class="account-row-name">${esc(account.username)}${platformBadge(account.type)}${account.active ? '<span class="badge accent">Активный</span>' : ''}</span>
            </span>
        </button>
        ${account.type === 'MICROSOFT' ? `<button class="mini-btn" type="button" data-action="edit-skin" data-uuid="${esc(account.uuid)}" title="Сменить скин">${icon('shirt')}</button>` : ''}
        <button class="mini-btn danger" type="button" data-action="remove-account" data-uuid="${esc(account.uuid)}" title="Удалить аккаунт">${icon('trash')}</button>
    </div>`;
}

function openAccounts() {
    const accounts = state.accounts;
    const modal = openModal({
        title: 'Аккаунты',
        subtitle: 'Один профиль будет активным. Его ник и скин увидит игра.',
        body: `${accounts.length ? `<div class="account-list">${accounts.map(accountRow).join('')}</div>` : `<div class="notice" style="margin-bottom:18px">${icon('user')}<span>Пока ни одного аккаунта. Выберите способ входа ниже.</span></div>`}
            <div class="section-head" style="margin:4px 0 10px"><h2>Добавить аккаунт</h2></div>
            <div class="auth-options">
                <button class="auth-option" type="button" data-action="auth-microsoft"><span class="auth-badge ms">MS</span><strong>Microsoft</strong><span>Официальный вход через браузер</span></button>
                <button class="auth-option" type="button" data-action="auth-elyby"><span class="auth-badge ely">ELY</span><strong>Ely.by</strong><span>Логин и пароль от Ely.by</span></button>
                <button class="auth-option" type="button" data-action="auth-offline"><span class="auth-badge off">OFF</span><strong>Офлайн</strong><span>Для локальной игры и серверов</span></button>
            </div>
            <div id="authPane"></div>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Закрыть</button>`
    });
    modal.querySelectorAll('[data-action="auth-microsoft"]').forEach(button => {
        button.addEventListener('click', () => showMicrosoftPane(modal));
    });
    modal.querySelectorAll('[data-action="auth-elyby"]').forEach(button => {
        button.addEventListener('click', () => showElyByPane(modal));
    });
    modal.querySelectorAll('[data-action="auth-offline"]').forEach(button => {
        button.addEventListener('click', () => showOfflinePane(modal));
    });
}

function showMicrosoftPane(modal) {
    const pane = modal.querySelector('#authPane');
    if (!pane) return;
    state.deviceCode = null;
    state.deviceCodeOpened = false;
    pane.innerHTML = `<div class="divider"></div>
        <div class="device-code">
            <p>Сейчас откроется страница Microsoft. Введите код и подтвердите вход.</p>
            <div class="code" id="deviceCodeValue">…</div>
            <button class="btn small" type="button" id="openDevicePage" data-action="open-device-page" disabled>${icon('external')} Открыть страницу</button>
            <span class="waiting"><span class="spinner"></span> Жду подтверждения</span>
        </div>`;
    runTask('accounts.microsoft', {}, { label: 'Вход через Microsoft', silent: true })
        .then(() => {
            closeModal();
            refreshAccounts();
            toast('Вы вошли через Microsoft');
        })
        .catch(error => {
            if (state.modal === modal) modalError(modal, error);
            toastError(error);
        });
}

function showElyByPane(modal) {
    const pane = modal.querySelector('#authPane');
    if (!pane) return;
    pane.innerHTML = `<div class="divider"></div>
        <form id="elyForm" autocomplete="off">
            <div class="field"><label for="elyLogin">Логин или почта</label><input class="input" id="elyLogin" name="login" required autocomplete="username"></div>
            <div class="field"><label for="elyPassword">Пароль</label><input class="input" id="elyPassword" name="password" type="password" required autocomplete="current-password"></div>
            <button class="btn primary" type="submit" id="elySubmit">${icon('arrow')} Войти</button>
        </form>`;
    const form = pane.querySelector('#elyForm');
    form.addEventListener('submit', async event => {
        event.preventDefault();
        const button = form.querySelector('#elySubmit');
        const login = form.querySelector('#elyLogin').value.trim();
        const password = form.querySelector('#elyPassword').value;
        if (!login || !password) {
            modalError(modal, { message: 'Заполните логин и пароль.' });
            return;
        }
        button.disabled = true;
        button.innerHTML = '<span class="spinner"></span> Вхожу';
        try {
            await runTask('accounts.elyby', { login, password }, { label: 'Вход через Ely.by', silent: true });
            closeModal();
            refreshAccounts();
            toast('Вы вошли через Ely.by');
        } catch (error) {
            modalError(modal, error);
            button.disabled = false;
            button.innerHTML = `${icon('arrow')} Войти`;
        }
    });
    form.querySelector('#elyLogin')?.focus();
}

function showOfflinePane(modal) {
    const pane = modal.querySelector('#authPane');
    if (!pane) return;
    pane.innerHTML = `<div class="divider"></div>
        <form id="offlineForm" autocomplete="off">
            <div class="field">
                <label for="offlineName">Ник</label>
                <input class="input" id="offlineName" name="username" required maxlength="16" placeholder="Например, Steve" autocomplete="off">
                <span class="help">Ник от 3 до 16 символов. UUID считается локально, как в офлайн-режиме Minecraft.</span>
            </div>
            <button class="btn primary" type="submit" id="offlineSubmit">${icon('arrow')} Играть офлайн</button>
        </form>`;
    const form = pane.querySelector('#offlineForm');
    form.addEventListener('submit', async event => {
        event.preventDefault();
        const button = form.querySelector('#offlineSubmit');
        const username = form.querySelector('#offlineName').value.trim();
        button.disabled = true;
        try {
            await call('accounts.offline', { username });
            closeModal();
            refreshAccounts();
            toast(`Аккаунт ${username} готов`);
        } catch (error) {
            modalError(modal, error);
            button.disabled = false;
        }
    });
    form.querySelector('#offlineName')?.focus();
}

async function useAccount(uuid) {
    try {
        await call('accounts.setActive', { uuid });
        await refreshAccounts();
        closeModal();
        toast('Аккаунт переключён');
    } catch (error) {
        toastError(error);
    }
}

function removeAccount(uuid) {
    const account = state.accounts.find(item => item.uuid === uuid);
    confirmDialog(
        'Удалить аккаунт?',
        `Аккаунт ${account?.username || ''} исчезнет из Grove. Токены будут удалены, игру это не затронет.`,
        'Удалить',
        async () => {
            await runTask('accounts.signOut', { uuid }, { label: 'Удаление аккаунта' });
            await refreshAccounts();
            toast('Аккаунт удалён');
        }
    );
}

/* Create instance */

function openCreateModal() {
    const settings = state.settings;
    const defaultGb = Math.max(1, Math.min(16, Math.round(settings.memoryMb / 1024)));
    const draft = {
        loader: 'fabric',
        gameVersion: null,
        loaderVersion: null,
        versions: [],
        loaderVersions: [],
        token: 0
    };
    const modal = openModal({
        title: 'Новая сборка',
        subtitle: 'Выберите версию игры и загрузчик. Сборка живёт в отдельной папке со своими модами и мирами.',
        wide: true,
        body: `<div class="form-grid">
            <div class="field span-2">
                <label for="newName">Название</label>
                <input class="input" id="newName" maxlength="48" placeholder="Например, Уютный мир" autocomplete="off">
            </div>
            <div class="field span-2">
                <label>Загрузчик</label>
                <div class="segmented" id="loaderChoice">
                    ${LOADERS.map(loader => `<button type="button" class="${loader.id === draft.loader ? 'active' : ''}" data-loader="${loader.id}">${esc(loader.label)}</button>`).join('')}
                </div>
                <span class="help">Fabric и Quilt легче, Forge и NeoForge подходят для больших модовых сборок.</span>
            </div>
            <div class="field">
                <label for="newGameVersion">Версия Minecraft</label>
                <select class="select" id="newGameVersion"><option value="">Загружаю…</option></select>
            </div>
            <div class="field" id="loaderVersionField">
                <label for="newLoaderVersion">Версия загрузчика</label>
                <select class="select" id="newLoaderVersion"><option value="">Сначала выберите версию игры</option></select>
            </div>
            <div class="field">
                <label for="newMemory">Память</label>
                <div class="range-row">
                    <input id="newMemory" type="range" min="1" max="16" step="1" value="${defaultGb}" data-gb style="--ratio:${(defaultGb - 1) / 15}">
                    <span class="range-value" id="newMemoryValue">${defaultGb} ГБ</span>
                </div>
            </div>
            <div class="field">
                <label>Разрешение окна</label>
                <div class="version-row">
                    <input class="input" id="newWidth" type="number" min="640" max="7680" value="${settings.width}" aria-label="Ширина">
                    <input class="input" id="newHeight" type="number" min="480" max="4320" value="${settings.height}" aria-label="Высота">
                </div>
            </div>
            <div class="field span-2">
                <label>Готовая сборка</label>
                <div class="pack-import">
                    <div class="pack-import-copy">
                        <strong>Есть .mrpack?</strong>
                        <span>Grove поставит загрузчик, моды и настройки из файла в отдельную папку.</span>
                    </div>
                    <div class="inline-row">
                        <button class="btn small" type="button" data-action="open-modpacks">${icon('grid')} Готовые сборки</button>
                        <button class="btn small" type="button" id="importPack">${icon('folder')} Импорт .mrpack</button>
                    </div>
                </div>
            </div>
        </div>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Отмена</button>
            <button class="btn primary" type="button" id="createSubmit">${icon('plus')} Создать сборку</button>`
    });

    const gameSelect = modal.querySelector('#newGameVersion');
    const loaderSelect = modal.querySelector('#newLoaderVersion');
    const loaderField = modal.querySelector('#loaderVersionField');
    const choice = modal.querySelector('#loaderChoice');
    const submit = modal.querySelector('#createSubmit');

    choice.addEventListener('click', async event => {
        const button = event.target.closest('[data-loader]');
        if (!button || button.dataset.loader === draft.loader) return;
        draft.loader = button.dataset.loader;
        choice.querySelectorAll('button').forEach(item => item.classList.toggle('active', item === button));
        loaderField.classList.toggle('hidden', draft.loader === 'vanilla');
        await loadCreateVersions(modal, draft);
    });

    gameSelect.addEventListener('change', async () => {
        draft.gameVersion = gameSelect.value;
        await loadCreateLoaderVersions(modal, draft);
    });

    loaderSelect.addEventListener('change', () => {
        draft.loaderVersion = loaderSelect.value;
    });

    submit.addEventListener('click', async () => {
        const name = modal.querySelector('#newName').value.trim();
        if (!name) {
            modalError(modal, { message: 'Дайте сборке имя.', hint: 'Например, «Уютный мир».' });
            return;
        }
        if (!draft.gameVersion) {
            modalError(modal, { message: 'Выберите версию Minecraft.' });
            return;
        }
        if (draft.loader !== 'vanilla' && !draft.loaderVersion) {
            modalError(modal, { message: 'Выберите версию загрузчика.' });
            return;
        }
        submit.disabled = true;
        submit.innerHTML = '<span class="spinner"></span> Создаю';
        try {
            const result = await runTask('instances.create', {
                name,
                minecraftVersion: draft.gameVersion,
                loader: draft.loader,
                loaderVersion: draft.loaderVersion,
                memoryMb: Number(modal.querySelector('#newMemory').value) * 1024,
                width: Number(modal.querySelector('#newWidth').value) || settings.width,
                height: Number(modal.querySelector('#newHeight').value) || settings.height
            }, { label: 'Создание сборки' });
            closeModal();
            await refreshInstances();
            if (result.id) {
                state.settings.activeInstanceId = result.id;
                renderAll();
            }
            go('dashboard');
            toast(`Сборка «${name}» готова`);
        } catch (error) {
            modalError(modal, error);
            submit.disabled = false;
            submit.innerHTML = `${icon('plus')} Создать сборку`;
        }
    });

    loadCreateVersions(modal, draft);
    modal.querySelector('#importPack')?.addEventListener('click', () => importModpack(modal));
    modal.querySelector('#newName')?.focus();
}

async function loadCreateVersions(modal, draft) {
    const token = ++draft.token;
    const gameSelect = modal.querySelector('#newGameVersion');
    const loaderSelect = modal.querySelector('#newLoaderVersion');
    gameSelect.disabled = true;
    gameSelect.innerHTML = '<option value="">Загружаю…</option>';
    loaderSelect.innerHTML = '<option value="">Сначала выберите версию игры</option>';
    draft.gameVersion = null;
    draft.loaderVersion = null;
    try {
        let versions;
        if (draft.loader === 'vanilla') {
            const result = await runTask('versions.list', { refresh: false }, { label: 'Список версий Minecraft' });
            versions = (result.versions || [])
                .filter(version => state.settings.showSnapshots || version.type === 'release')
                .map(version => ({ id: version.id, label: version.id, stable: version.type === 'release' }));
        } else {
            const result = await runTask('loaders.gameVersions', { loader: draft.loader }, { label: `Версии ${loaderLabel(draft.loader)}` });
            versions = (result.versions || [])
                .filter(version => state.settings.showSnapshots || stableGameVersion(version))
                .map(version => ({ id: version.id, label: version.id, stable: stableGameVersion(version) }));
        }
        if (token !== draft.token) return;
        draft.versions = versions;
        fillSelect(gameSelect, versions, versions.find(version => version.stable)?.id || versions[0]?.id);
        draft.gameVersion = gameSelect.value;
        await loadCreateLoaderVersions(modal, draft);
    } catch (error) {
        if (token !== draft.token) return;
        gameSelect.innerHTML = '<option value="">Не получилось загрузить</option>';
        modalError(modal, error);
    } finally {
        gameSelect.disabled = false;
    }
}

async function loadCreateLoaderVersions(modal, draft) {
    const token = ++draft.token;
    const field = modal.querySelector('#loaderVersionField');
    const select = modal.querySelector('#newLoaderVersion');
    if (draft.loader === 'vanilla') {
        field.classList.add('hidden');
        draft.loaderVersion = null;
        return;
    }
    field.classList.remove('hidden');
    select.disabled = true;
    select.innerHTML = '<option value="">Загружаю…</option>';
    try {
        const result = await runTask('loaders.versions', {
            loader: draft.loader,
            gameVersion: draft.gameVersion
        }, { label: `Версии ${loaderLabel(draft.loader)}` });
        if (token !== draft.token) return;
        const versions = (result.versions || []).map(version => ({
            id: version.version,
            label: version.label || version.version,
            recommended: version.recommended,
            stable: version.stable
        }));
        draft.loaderVersions = versions;
        const preferred = versions.find(version => version.recommended)?.id
            || versions.find(version => version.stable)?.id
            || versions[0]?.id;
        fillSelect(select, versions, preferred);
        draft.loaderVersion = select.value;
    } catch (error) {
        if (token !== draft.token) return;
        select.innerHTML = '<option value="">Не получилось загрузить</option>';
        modalError(modal, error);
    } finally {
        select.disabled = false;
    }
}

function fillSelect(select, items, preferred) {
    if (!items.length) {
        select.innerHTML = '<option value="">Нет доступных версий</option>';
        return;
    }
    select.innerHTML = items.map(item => `<option value="${esc(item.id)}" ${item.id === preferred ? 'selected' : ''}>${esc(item.label || item.id)}</option>`).join('');
}

/* Instance settings */

function openInstanceSettings() {
    const instance = activeInstance();
    if (!instance) return;
    const gb = Math.max(1, Math.round(instance.memoryMb / 1024));
    const ratio = (gb - 1) / 31;
    const modal = openModal({
        title: 'Настройки сборки',
        subtitle: `«${instance.name}», Minecraft ${instance.minecraftVersion}, ${instance.loaderLabel}.`,
        wide: true,
        body: `<div class="form-grid">
            <div class="field span-2">
                <label for="instName">Название</label>
                <input class="input" id="instName" maxlength="48" value="${esc(instance.name)}">
            </div>
            <div class="field">
                <label for="instMemory">Память</label>
                <div class="range-row">
                    <input id="instMemory" type="range" min="1" max="32" step="1" value="${gb}" data-gb style="--ratio:${ratio}">
                    <span class="range-value" id="instMemoryValue">${gb} ГБ</span>
                </div>
            </div>
            <div class="field">
                <label>Разрешение</label>
                <div class="version-row">
                    <input class="input" id="instWidth" type="number" min="640" max="7680" value="${instance.width}" aria-label="Ширина">
                    <input class="input" id="instHeight" type="number" min="480" max="4320" value="${instance.height}" aria-label="Высота">
                </div>
            </div>
            <div class="field span-2">
                <label for="instJava">Java для этой сборки</label>
                <div class="inline-row">
                    <input class="input" id="instJava" value="${esc(instance.javaPath || '')}" placeholder="Авто: Grove подберёт под версию игры">
                    <button class="btn small" type="button" data-action="choose-java" data-target="instJava">${icon('folder')} Выбрать</button>
                </div>
            </div>
            <div class="field span-2">
                <label for="instJvmArgs">Аргументы Java</label>
                <input class="input" id="instJvmArgs" value="${esc((instance.jvmArgs || []).join(' '))}" placeholder="Необязательно">
            </div>
        </div>`,
        footer: `<button class="btn danger" type="button" id="deleteInstance">${icon('trash')} Удалить сборку</button>
            <button class="btn" type="button" id="exportPack">${icon('package')} Экспорт .mrpack</button>
            <span class="spacer"></span>
            <button class="btn ghost" type="button" data-close-modal>Отмена</button>
            <button class="btn primary" type="button" id="saveInstance">${icon('check')} Сохранить</button>`
    });
    modal.querySelector('#saveInstance').addEventListener('click', async () => {
        const button = modal.querySelector('#saveInstance');
        button.disabled = true;
        try {
            await call('instances.update', {
                id: instance.id,
                name: modal.querySelector('#instName').value.trim(),
                memoryMb: Number(modal.querySelector('#instMemory').value) * 1024,
                width: Number(modal.querySelector('#instWidth').value) || instance.width,
                height: Number(modal.querySelector('#instHeight').value) || instance.height,
                javaPath: modal.querySelector('#instJava').value.trim(),
                jvmArgs: modal.querySelector('#instJvmArgs').value
            });
            closeModal();
            await refreshInstances();
            toast('Настройки сборки сохранены');
        } catch (error) {
            modalError(modal, error);
            button.disabled = false;
        }
    });
    modal.querySelector('#exportPack').addEventListener('click', () => {
        exportModpack(instance, modal.querySelector('#exportPack'));
    });
    modal.querySelector('#deleteInstance').addEventListener('click', () => {
        closeModal();
        confirmDialog(
            'Удалить сборку?',
            `«${instance.name}» исчезнет вместе с папкой сборки, модами и мирами. Отменить это не получится.`,
            'Удалить сборку',
            async () => {
                await call('instances.delete', { id: instance.id });
                await refreshInstances();
                go('dashboard');
                toast('Сборка удалена');
            }
        );
    });
}

/* Mod detail */

async function openModDetail(projectId) {
    const instance = activeInstance();
    if (!instance) return;
    const type = contentTypeMeta(state.mods.type);
    const project = state.mods.results.find(item => item.projectId === projectId);
    const target = type.needsLoader
        ? `Minecraft ${esc(instance.minecraftVersion)} и ${esc(instance.loaderLabel)}`
        : `Minecraft ${esc(instance.minecraftVersion)}`;
    const modal = openModal({
        title: project?.title || type.singular,
        subtitle: project?.author ? `Автор: ${project.author}` : 'Modrinth',
        wide: true,
        body: `<div id="modDetailBody"><div class="notice">${icon('search')}<span>Загружаю версии, совместимые с ${target}.</span></div></div>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Закрыть</button>`
    });
    try {
        const [result, worlds] = await Promise.all([
            runTask('mods.versions', {
                instanceId: instance.id,
                projectId,
                contentType: type.id
            }, { label: `Версии ${type.genitive}` }),
            type.id === 'datapack'
                ? call('mods.worlds', { instanceId: instance.id }).catch(() => [])
                : Promise.resolve([])
        ]);
        if (state.modal !== modal) return;
        const versions = result.versions || [];
        const body = modal.querySelector('#modDetailBody');
        if (!versions.length) {
            body.innerHTML = `<div class="notice">${icon('alert')}<span>Для этой сборки нет подходящих версий. Проверьте версию игры${type.needsLoader ? ' и загрузчик' : ''}.</span></div>`;
            return;
        }
        const worldPicker = type.id === 'datapack' ? `<div class="datapack-target">
            <div class="field">
                <label for="datapackWorld">Куда установить</label>
                <select class="select" id="datapackWorld">
                    ${(worlds || []).map(world => `<option value="${esc(world)}">Мир: ${esc(world)}</option>`).join('')}
                    <option value=""${(worlds || []).length ? '' : ' selected'}>В папку сборки (datapacks)</option>
                </select>
            </div>
            <span class="hint">${(worlds || []).length ? 'Датапак заработает в выбранном мире сразу.' : 'Миров пока нет, поэтому файл ляжет в папку сборки.'}</span>
        </div>` : '';
        body.innerHTML = `<div class="project-hero">
                ${modIcon(project?.iconUrl, project?.title || '?')}
                <div>
                    <h3>${esc(project?.title || type.singular)}</h3>
                    <p>${esc(project?.description || 'Описание появится после загрузки страницы проекта.')}</p>
                </div>
            </div>
            ${worldPicker}
            <div class="section-head" style="margin:4px 0 8px"><h2>Подходящие версии</h2><span class="hint">${type.needsLoader ? 'Зависимости Grove поставит сам' : 'Grove положит файл в нужную папку'}</span></div>
            <div class="version-list">${versions.map(version => `<div class="version-row-item">
                <div class="copy">
                    <strong>${esc(version.name || version.versionNumber || 'Версия')}</strong>
                    <span>${esc(version.versionNumber || '')} · ${esc(version.type || 'release')} · ${formatDownloads(version.downloads)}</span>
                </div>
                <button class="btn small primary" type="button" data-action="install-version" data-version="${esc(version.id)}" data-name="${esc(version.name || version.versionNumber || type.singular)}">${icon('download')} Установить</button>
            </div>`).join('')}</div>`;
    } catch (error) {
        if (state.modal === modal) modalError(modal, error);
    }
}

async function installMod(versionId, name, button) {
    const instance = activeInstance();
    if (!instance) return;
    const type = contentTypeMeta(state.mods.type);
    const world = type.id === 'datapack'
        ? (state.modal?.querySelector('#datapackWorld')?.value || null)
        : null;
    button.disabled = true;
    button.innerHTML = '<span class="spinner"></span> Ставлю';
    try {
        const result = await runTask('mods.install', {
            instanceId: instance.id,
            versionId,
            contentType: type.id,
            world
        }, { label: `Установка ${type.genitive}` });
        const count = result.installed?.length || 1;
        await loadInstalled();
        const where = type.id === 'datapack' && world ? ` в мир ${world}` : '';
        toast(count > 1 ? `Установлено: ${name} и зависимости (${count})` : `Установлено: ${name}${where}`);
        if (state.modal) {
            button.innerHTML = `${icon('check')} Установлено`;
        }
    } catch (error) {
        toastError(error);
        button.disabled = false;
        button.innerHTML = `${icon('download')} Установить`;
    }
}

async function toggleMod(location, enabled) {
    const instance = activeInstance();
    if (!instance) return;
    try {
        await call('mods.toggle', { instanceId: instance.id, location, enabled });
    } catch (error) {
        toastError(error);
    }
}

function removeMod(location) {
    const instance = activeInstance();
    if (!instance) return;
    const type = contentTypeMeta(state.mods.type);
    const fileName = String(location || '').split('/').pop();
    confirmDialog(type.removeTitle, `Файл ${fileName} будет удалён из папки сборки.`, type.removeLabel, async () => {
        await call('mods.remove', { instanceId: instance.id, location });
        await loadInstalled();
        toast(`${type.label.slice(0, -1)} удалён`);
    });
}

/* Modpacks */

function openModpacks() {
    const draft = {
        query: '',
        loader: '',
        gameVersion: '',
        results: [],
        loading: false,
        hasMore: false
    };
    const modal = openModal({
        title: 'Готовые сборки',
        subtitle: 'Сборки с Modrinth: Grove сам поставит загрузчик, моды и настройки.',
        wide: true,
        body: `<form id="packSearchForm">
            <div class="search-row">
                <div class="search-box">
                    ${icon('search')}
                    <input class="input" id="packQuery" placeholder="Например, Create, приключение или оптимизация" autocomplete="off">
                </div>
                <button class="btn" type="submit">${icon('search')} Искать</button>
            </div>
            <div class="pack-filters">
                <select class="select" id="packLoader">
                    <option value="">Любой загрузчик</option>
                    ${LOADERS.filter(loader => loader.id !== 'vanilla').map(loader => `<option value="${loader.id}">${esc(loader.label)}</option>`).join('')}
                </select>
                <input class="input" id="packGameVersion" placeholder="Версия Minecraft, например 1.20.1" autocomplete="off">
            </div>
        </form>
        <div id="packResults"></div>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Закрыть</button>
            <button class="btn" type="button" id="packImport">${icon('folder')} Импорт .mrpack</button>`
    });
    const results = modal.querySelector('#packResults');
    results.addEventListener('click', event => {
        const more = event.target.closest('[data-pack-more]');
        if (more) {
            loadPackResults(modal, draft, false);
            return;
        }
        const card = event.target.closest('[data-pack]');
        if (!card) return;
        const project = draft.results.find(item => item.projectId === card.dataset.pack);
        if (project) openModpackDetail(project);
    });
    modal.querySelector('#packSearchForm').addEventListener('submit', event => {
        event.preventDefault();
        draft.query = modal.querySelector('#packQuery').value.trim();
        draft.loader = modal.querySelector('#packLoader').value;
        draft.gameVersion = modal.querySelector('#packGameVersion').value.trim();
        loadPackResults(modal, draft, true);
    });
    modal.querySelector('#packLoader').addEventListener('change', () => {
        draft.loader = modal.querySelector('#packLoader').value;
        loadPackResults(modal, draft, true);
    });
    modal.querySelector('#packImport').addEventListener('click', () => importModpack(modal));
    loadPackResults(modal, draft, true);
}

async function loadPackResults(modal, draft, reset) {
    if (draft.loading) return;
    draft.loading = true;
    if (reset) {
        draft.results = [];
        draft.hasMore = false;
    }
    renderPackResults(modal, draft);
    try {
        const result = await runTask('modpacks.search', {
            query: draft.query,
            loader: draft.loader,
            gameVersion: draft.gameVersion,
            limit: 18,
            offset: reset ? 0 : draft.results.length
        }, { label: 'Поиск сборок', silent: true });
        if (state.modal !== modal) return;
        const items = result.results || [];
        draft.results = reset ? items : draft.results.concat(items);
        draft.hasMore = items.length >= 18;
        draft.loading = false;
        renderPackResults(modal, draft);
    } catch (error) {
        draft.loading = false;
        if (state.modal === modal) {
            modalError(modal, error);
            renderPackResults(modal, draft);
        }
    }
}

function renderPackResults(modal, draft) {
    const root = modal.querySelector('#packResults');
    if (!root) return;
    if (draft.loading && !draft.results.length) {
        root.innerHTML = `<div class="notice">${icon('search')}<span>Ищу сборки на Modrinth.</span></div>`;
        return;
    }
    if (!draft.results.length) {
        root.innerHTML = `<div class="empty" style="padding:42px 30px 38px">
            <h1 style="font-size:24px">Ничего не нашлось</h1>
            <p style="margin-top:8px">Попробуйте другой запрос или уберите фильтры.</p>
        </div>`;
        return;
    }
    root.innerHTML = `<div class="mod-grid">${draft.results.map(pack => `
        <button class="mod-card pack-card" type="button" data-pack="${esc(pack.projectId)}">
            <div class="mod-top">
                ${modIcon(pack.iconUrl, pack.title)}
                <div class="mod-copy">
                    <span class="mod-title">${esc(pack.title)}</span>
                    <span class="mod-author">${esc(pack.author || 'Автор не указан')}</span>
                </div>
            </div>
            <div class="mod-desc">${esc(pack.description || 'Описание появится на странице сборки.')}</div>
            <div class="mod-foot">${icon('download')} ${formatDownloads(pack.downloads)}<span class="spacer"></span><span class="pack-tag">Сборка</span></div>
        </button>
    `).join('')}</div>
    ${draft.hasMore ? `<div class="empty-actions" style="justify-content:center;margin-top:18px"><button class="btn" type="button" data-pack-more>Показать ещё</button></div>` : ''}`;
}

async function openModpackDetail(project) {
    const modal = openModal({
        title: project.title || 'Сборка',
        subtitle: 'Modrinth · сборка живёт в отдельной папке со своими модами и мирами.',
        wide: true,
        body: `<div class="project-hero">
            ${modIcon(project.iconUrl, project.title || '?')}
            <div>
                <h3>${esc(project.title || 'Сборка')}</h3>
                <p>${esc(project.description || 'Описание появится после загрузки страницы сборки.')}</p>
            </div>
        </div>
        <div class="section-head" style="margin:4px 0 8px"><h2>Версии сборки</h2><span class="hint">Можно выбрать любую</span></div>
        <div id="packVersionList"><div class="notice">${icon('search')}<span>Загружаю версии сборки.</span></div></div>`,
        footer: `<button class="btn ghost" type="button" data-close-modal>Закрыть</button>`
    });
    try {
        const result = await runTask('modpacks.versions', {
            projectId: project.projectId
        }, { label: 'Версии сборки', silent: true });
        if (state.modal !== modal) return;
        const versions = result.versions || [];
        const list = modal.querySelector('#packVersionList');
        if (!versions.length) {
            list.innerHTML = `<div class="notice">${icon('alert')}<span>У этой сборки нет доступных версий.</span></div>`;
            return;
        }
        list.innerHTML = `<div class="version-list">${versions.map(version => {
            const meta = [
                (version.gameVersions || []).slice(0, 2).join(', '),
                (version.loaders || []).join(', '),
                formatSize(version.fileSize)
            ].filter(Boolean).join(' · ');
            const name = version.name || version.versionNumber || 'Версия';
            return `<div class="version-row-item">
                <div class="copy">
                    <strong>${esc(name)}</strong>
                    <span>${esc(meta)}</span>
                </div>
                <button class="btn small primary" type="button" data-action="install-pack" data-version="${esc(version.id)}" data-name="${esc(name)}" data-instance="${esc(project.title || 'Сборка Modrinth')}">${icon('download')} Установить</button>
            </div>`;
        }).join('')}</div>`;
    } catch (error) {
        if (state.modal === modal) modalError(modal, error);
    }
}

async function installModpack(versionId, name, button, instanceName) {
    if (!versionId) return;
    button.disabled = true;
    button.innerHTML = '<span class="spinner"></span> Ставлю';
    try {
        const result = await runTask('modpacks.install', {
            versionId,
            name: instanceName || name
        }, { label: `Установка «${name}»` });
        closeModal();
        await refreshInstances();
        if (result.id) {
            state.settings.activeInstanceId = result.id;
            renderAll();
        }
        go('dashboard');
        toast(`Сборка «${result.name || name}» готова`);
    } catch (error) {
        toastError(error);
        button.disabled = false;
        button.innerHTML = `${icon('download')} Установить`;
    }
}

async function importModpack(modal) {
    let picked;
    try {
        picked = await call('modpacks.choose');
    } catch (error) {
        if (state.modal === modal) modalError(modal, error);
        return;
    }
    if (!picked?.path) return;
    closeModal();
    try {
        const result = await runTask('modpacks.import', {
            path: picked.path
        }, { label: 'Импорт сборки' });
        await refreshInstances();
        if (result.id) {
            state.settings.activeInstanceId = result.id;
            renderAll();
        }
        go('dashboard');
        toast(`Сборка «${result.name || picked.name || 'Импорт'}» готова`);
    } catch (error) {
        toastError(error);
    }
}

async function exportModpack(instance, button) {
    if (!instance) return;
    button.disabled = true;
    button.innerHTML = '<span class="spinner"></span> Сохраняю';
    try {
        const result = await runTask('modpacks.export', {
            id: instance.id
        }, { label: 'Экспорт сборки' });
        if (!result.cancelled) {
            toast(`Сборка сохранена: ${result.name || '.mrpack'}`);
        }
    } catch (error) {
        toastError(error);
    }
    button.disabled = false;
    button.innerHTML = `${icon('package')} Экспорт .mrpack`;
}

/* Events */

function onDeviceCode(payload) {
    state.deviceCode = payload;
    const code = document.getElementById('deviceCodeValue');
    if (code) code.textContent = payload.userCode || '…';
    const button = document.getElementById('openDevicePage');
    if (button) button.disabled = !payload.verificationUri;
    if (!state.deviceCodeOpened && payload.verificationUri) {
        state.deviceCodeOpened = true;
        call('app.openUrl', { url: payload.verificationUri }).catch(() => {});
    }
}

async function handleEvent(event) {
    const type = event?.type;
    const payload = event?.payload || {};
    switch (type) {
        case 'task.start':
        case 'task.progress':
        case 'task.done':
        case 'task.error':
            applyTaskEvent(type, payload);
            break;
        case 'progress': {
            if (payload.taskId) {
                applyTaskEvent('progress', payload);
            } else if (state.launch) {
                updateLaunchProgress(payload);
            }
            break;
        }
        case 'auth.deviceCode':
            onDeviceCode(payload);
            break;
        case 'accounts.changed':
            refreshAccounts();
            break;
        case 'instances.changed':
            scheduleInstances();
            break;
        case 'instances.selected':
            if (state.settings) state.settings.activeInstanceId = payload.id;
            renderAll();
            break;
        case 'mods.changed':
            if (state.mods.instanceId === payload.instanceId) loadInstalled();
            break;
        case 'settings.changed':
            refreshSettings();
            break;
        case 'java.changed':
            refreshJavas();
            break;
        case 'game.started':
            state.running.add(payload.instanceId);
            renderAll();
            toast('Игра запущена');
            break;
        case 'game.stopping':
            toast(payload.stopped ? 'Останавливаю игру' : 'Игра уже закрыта');
            break;
        case 'game.exit':
            state.running.delete(payload.instanceId);
            if (payload.crash?.found) {
                state.logs.crash = payload.crash;
                toast('Игра закрылась с ошибкой. Причина в логах.', 'error');
                if (state.view === 'logs') renderView();
            }
            refreshInstances();
            break;
        case 'game.log.batch':
            appendLogs(payload.lines || []);
            break;
        case 'app.hide':
            call('app.hide').catch(() => {});
            break;
        case 'app.quit':
            call('app.quit').catch(() => {});
            break;
        default:
            break;
    }
}

window.groveEvent = event => {
    handleEvent(event).catch(error => console.error('Grove event failed', error));
};

/* Inputs */

document.addEventListener('input', event => {
    const input = event.target;
    if (input instanceof HTMLInputElement && input.id === 'setAccent') {
        applyAccent(input.value, true);
        persistAppearance();
        return;
    }
    if (!(input instanceof HTMLInputElement) || input.type !== 'range' || !input.hasAttribute('data-gb')) return;
    const min = Number(input.min || 0);
    const max = Number(input.max || 100);
    const value = Number(input.value);
    input.style.setProperty('--ratio', (value - min) / (max - min));
    const valueLabel = input.id === 'setMemory'
        ? document.getElementById('setMemoryValue')
        : input.id === 'newMemory'
            ? document.getElementById('newMemoryValue')
            : input.id === 'instMemory'
                ? document.getElementById('instMemoryValue')
                : null;
    if (valueLabel) valueLabel.textContent = `${value} ГБ`;
});

document.addEventListener('change', event => {
    if (event.target?.id === 'setTheme') {
        applyTheme(event.target.value);
        updateThemeSelection();
    }
});

document.addEventListener('submit', event => {
    if (event.target?.id === 'settingsForm') {
        event.preventDefault();
        saveSettings();
    }
    if (event.target?.id === 'modSearchForm') {
        event.preventDefault();
        const query = event.target.querySelector('#modQuery')?.value.trim() || '';
        searchMods(query, true);
    }
});

document.addEventListener('click', async event => {
    if (event.target.closest('[data-close-modal]')) {
        closeModal();
        return;
    }
    const element = event.target.closest('[data-action]');
    if (!element) return;
    const action = element.dataset.action;
    const instance = activeInstance();
    try {
        switch (action) {
            case 'select-instance':
                await selectInstance(element.dataset.id);
                break;
            case 'go':
                go(element.dataset.view);
                break;
            case 'pick-theme':
                selectTheme(element.dataset.themeId);
                break;
            case 'pick-accent':
                applyAccent(element.dataset.accent, true);
                persistAppearance();
                break;
            case 'reset-accent':
                applyAccent(null, true);
                persistAppearance();
                break;
            case 'play':
                await playInstance(instance);
                break;
            case 'stop':
                if (instance) await call('game.stop', { id: instance.id });
                break;
            case 'new-instance':
                openCreateModal();
                break;
            case 'open-modpacks':
                openModpacks();
                break;
            case 'install-pack':
                await installModpack(element.dataset.version, element.dataset.name, element, element.dataset.instance);
                break;
            case 'edit-skin':
                openSkinEditor(element.dataset.uuid);
                break;
            case 'open-accounts':
                openAccounts();
                break;
            case 'instance-settings':
                openInstanceSettings();
                break;
            case 'open-folder':
                if (instance) await call('instances.openFolder', { id: instance.id });
                break;
            case 'open-root':
                await call('app.openFolder');
                break;
            case 'open-url':
                if (element.dataset.url) await call('app.openUrl', { url: element.dataset.url });
                break;
            case 'save-settings':
                await saveSettings();
                break;
            case 'toggle-flag': {
                const on = element.classList.toggle('on');
                element.setAttribute('aria-pressed', String(on));
                break;
            }
            case 'choose-java':
                await chooseJava(element.dataset.target || 'setJavaPath');
                break;
            case 'use-java': {
                const input = document.getElementById('setJavaPath');
                if (input) {
                    input.value = element.dataset.path || '';
                    input.focus();
                    toast('Путь к Java подставлен. Сохраните настройки.');
                }
                break;
            }
            case 'download-java':
                await downloadJava();
                break;
            case 'check-update':
                await checkUpdate(false);
                break;
            case 'download-update':
                await downloadUpdate();
                break;
            case 'install-update':
                await installUpdate();
                break;
            case 'refresh-logs':
                await loadLogs(true);
                break;
            case 'toggle-autoscroll':
                state.logs.autoScroll = !state.logs.autoScroll;
                element.classList.toggle('on', state.logs.autoScroll);
                element.setAttribute('aria-pressed', String(state.logs.autoScroll));
                break;
            case 'mods-tab':
                state.mods.tab = element.dataset.tab;
                renderView();
                break;
            case 'mods-kind':
                await switchContentKind(element.dataset.kind);
                break;
            case 'mods-more':
                await searchMods(state.mods.query, false);
                break;
            case 'mod-detail':
                await openModDetail(element.dataset.project);
                break;
            case 'install-version':
                await installMod(element.dataset.version, element.dataset.name, element);
                break;
            case 'mod-toggle':
                await toggleMod(element.dataset.location, element.dataset.enabled !== 'true');
                break;
            case 'mod-remove':
                removeMod(element.dataset.location);
                break;
            case 'use-account':
                await useAccount(element.dataset.uuid);
                break;
            case 'remove-account':
                removeAccount(element.dataset.uuid);
                break;
            case 'open-device-page':
                if (state.deviceCode?.verificationUri) {
                    await call('app.openUrl', { url: state.deviceCode.verificationUri });
                }
                break;
            default:
                break;
        }
    } catch (error) {
        toastError(error);
    }
});

document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && state.modal) closeModal();
});

document.addEventListener('error', event => {
    const image = event.target;
    if (!(image instanceof HTMLImageElement) || !image.classList.contains('mod-icon')) return;
    const fallback = document.createElement('div');
    fallback.className = 'mod-icon fallback';
    fallback.textContent = image.dataset.letter || '?';
    image.replaceWith(fallback);
}, true);

/* Skin stage */

function disposeSkin() {
    if (state.skin.raf) cancelAnimationFrame(state.skin.raf);
    try {
        state.skin.controls?.dispose?.();
    } catch (ignored) {
        // The controls are optional; the viewer can still be disposed.
    }
    try {
        state.skin.viewer?.dispose?.();
    } catch (ignored) {
        // A lost WebGL context can make dispose noisy; the canvas goes away.
    }
    state.skin = { viewer: null, controls: null, raf: 0, key: null, canvas: null };
}

function mountSkinStage() {
    const canvas = document.getElementById('skinCanvas');
    if (!canvas) return;
    if (!window.skinview3d) {
        return;
    }
    const account = activeAccount();
    const key = `${account?.uuid || 'guest'}|${account?.skinUrl || ''}|${account?.skinModel || ''}`;
    if (state.skin.viewer && state.skin.canvas === canvas && state.skin.key === key) {
        return;
    }
    disposeSkin();
    const stage = canvas.parentElement;
    const width = Math.max(260, stage.clientWidth || 408);
    const height = Math.max(320, stage.clientHeight || 396);
    const source = account ? skinSource(account) : 'assets/steve.png';
    const probe = new Image();
    probe.onload = () => buildSkinViewer(canvas, width, height, source, key, account);
    probe.onerror = () => buildSkinViewer(canvas, width, height, 'assets/steve.png', key, account);
    probe.src = source;
}

function buildSkinViewer(canvas, width, height, source, key, account) {
    if (!canvas.isConnected) return;
    try {
        const viewer = new skinview3d.SkinViewer({
            canvas,
            width,
            height,
            skin: source,
            model: account?.skinModel === 'slim' ? 'slim' : 'auto-detect'
        });
        viewer.background = null;
        const controls = skinview3d.createOrbitControls(viewer);
        controls.enableZoom = false;
        controls.enablePan = false;
        controls.autoRotate = true;
        controls.autoRotateSpeed = 0.7;
        const tick = () => {
            if (!state.skin.viewer || state.skin.viewer !== viewer) return;
            controls.update();
            state.skin.raf = requestAnimationFrame(tick);
        };
        state.skin = { viewer, controls, raf: 0, key, canvas };
        state.skin.raf = requestAnimationFrame(tick);
    } catch (error) {
        console.warn('Skin viewer could not start', error);
    }
}

/* Skin editor */

function disposeSkinEditor() {
    const editor = state.skinEditor;
    if (editor?.raf) cancelAnimationFrame(editor.raf);
    try {
        editor?.controls?.dispose?.();
    } catch (ignored) {
        // Orbit controls can already be gone with a lost WebGL context.
    }
    try {
        editor?.viewer?.dispose?.();
    } catch (ignored) {
        // Disposing is best effort; the canvas is removed with the modal.
    }
    state.skinEditor = { viewer: null, controls: null, raf: 0, modal: null, source: null, model: 'classic' };
}

function openSkinEditor(uuid) {
    const account = state.accounts.find(item => item.uuid === uuid) || activeAccount();
    if (!account) {
        openAccounts();
        return;
    }
    if (account.type !== 'MICROSOFT') {
        toast('Скин меняется только у аккаунта Microsoft', 'error', 'Ely.by и офлайн-аккаунты делают это на своём сервере.');
        return;
    }
    const draft = {
        path: null,
        name: null,
        dataUrl: null,
        variant: account.skinModel === 'slim' ? 'slim' : 'classic',
        source: skinSource(account),
        dirty: false
    };
    const modal = openModal({
        title: 'Скин',
        subtitle: `Профиль ${account.username}. Файл отправится прямо в Minecraft.`,
        wide: true,
        body: `<div class="skin-editor">
            <div class="skin-editor-preview"><canvas id="skinEditorCanvas"></canvas></div>
            <div class="skin-editor-form">
                <div class="field">
                    <label>Модель</label>
                    <div class="segmented" id="skinModelChoice">
                        <button type="button" class="${draft.variant === 'classic' ? 'active' : ''}" data-model="classic">Classic</button>
                        <button type="button" class="${draft.variant === 'slim' ? 'active' : ''}" data-model="slim">Slim</button>
                    </div>
                    <span class="help">Classic — широкие руки, Slim — тонкие, как у Alex.</span>
                </div>
                <div class="field">
                    <label>Файл скина</label>
                    <div class="skin-file" id="skinFileName">Текущий скин профиля</div>
                    <button class="btn small" type="button" id="skinChoose">${icon('folder')} Выбрать PNG</button>
                    <span class="help">PNG 64×64 или 64×32, не больше 64 КБ.</span>
                </div>
                <div class="notice">${icon('alert')}<span>Скин появится в игре после следующего входа. На серверах со своим скином может действовать их правило.</span></div>
            </div>
        </div>`,
        footer: `<button class="btn danger" type="button" id="skinReset">${icon('trash')} Сбросить</button>
            <span class="spacer"></span>
            <button class="btn ghost" type="button" data-close-modal>Отмена</button>
            <button class="btn primary" type="button" id="skinApply" disabled>${icon('check')} Применить</button>`
    });
    mountSkinEditorPreview(modal, draft.source, draft.variant);

    const apply = modal.querySelector('#skinApply');
    const choose = modal.querySelector('#skinChoose');
    const reset = modal.querySelector('#skinReset');
    const fileName = modal.querySelector('#skinFileName');

    modal.querySelector('#skinModelChoice').addEventListener('click', event => {
        const button = event.target.closest('[data-model]');
        if (!button || button.dataset.model === draft.variant) return;
        draft.variant = button.dataset.model;
        modal.querySelectorAll('#skinModelChoice button').forEach(item => {
            item.classList.toggle('active', item === button);
        });
        reloadSkinEditor(draft.source, draft.variant);
    });

    choose.addEventListener('click', async () => {
        choose.disabled = true;
        choose.innerHTML = '<span class="spinner"></span> Открываю';
        try {
            const picked = await call('skins.choose');
            if (!picked?.path) return;
            draft.path = picked.path;
            draft.name = picked.name;
            draft.dataUrl = picked.dataUrl;
            draft.source = picked.dataUrl;
            draft.dirty = true;
            fileName.textContent = `${picked.name} · ${picked.width}×${picked.height}`;
            apply.disabled = false;
            reloadSkinEditor(draft.source, draft.variant);
        } catch (error) {
            modalError(modal, error);
        } finally {
            choose.disabled = false;
            choose.innerHTML = `${icon('folder')} Выбрать PNG`;
        }
    });

    apply.addEventListener('click', async () => {
        if (!draft.path) return;
        apply.disabled = true;
        apply.innerHTML = '<span class="spinner"></span> Отправляю';
        try {
            await runTask('skins.upload', {
                uuid: account.uuid,
                path: draft.path,
                variant: draft.variant
            }, { label: 'Смена скина' });
            closeModal();
            await refreshAccounts();
            toast('Скин обновлён');
        } catch (error) {
            modalError(modal, error);
            apply.disabled = false;
            apply.innerHTML = `${icon('check')} Применить`;
        }
    });

    reset.addEventListener('click', async () => {
        reset.disabled = true;
        reset.innerHTML = '<span class="spinner"></span> Сбрасываю';
        try {
            await runTask('skins.reset', { uuid: account.uuid }, { label: 'Сброс скина' });
            closeModal();
            await refreshAccounts();
            toast('Скин сброшен');
        } catch (error) {
            modalError(modal, error);
            reset.disabled = false;
            reset.innerHTML = `${icon('trash')} Сбросить`;
        }
    });
}

function mountSkinEditorPreview(modal, source, model) {
    disposeSkinEditor();
    const canvas = modal.querySelector('#skinEditorCanvas');
    if (!canvas || !window.skinview3d) return;
    const stage = canvas.parentElement;
    const width = Math.max(220, stage.clientWidth || 280);
    const height = Math.max(280, stage.clientHeight || 320);
    const probe = new Image();
    probe.onload = () => {
        if (state.modal !== modal || !canvas.isConnected) return;
        try {
            const viewer = new skinview3d.SkinViewer({
                canvas,
                width,
                height,
                skin: source,
                model
            });
            viewer.background = null;
            const controls = skinview3d.createOrbitControls(viewer);
            controls.enableZoom = false;
            controls.enablePan = false;
            controls.autoRotate = true;
            controls.autoRotateSpeed = 0.8;
            const tick = () => {
                if (state.skinEditor.viewer !== viewer) return;
                controls.update();
                state.skinEditor.raf = requestAnimationFrame(tick);
            };
            state.skinEditor = { viewer, controls, raf: 0, modal, source, model };
            state.skinEditor.raf = requestAnimationFrame(tick);
        } catch (error) {
            console.warn('Skin editor could not start', error);
        }
    };
    probe.onerror = () => {
        if (state.modal === modal && source !== 'assets/steve.png') {
            mountSkinEditorPreview(modal, 'assets/steve.png', model);
        }
    };
    probe.src = source;
}

function reloadSkinEditor(source, model) {
    const viewer = state.skinEditor.viewer;
    if (!viewer) {
        const modal = state.modal;
        if (modal) mountSkinEditorPreview(modal, source, model);
        return;
    }
    state.skinEditor.source = source;
    state.skinEditor.model = model;
    try {
        const loading = viewer.loadSkin(source, model);
        if (loading?.catch) loading.catch(() => {});
    } catch (error) {
        console.warn('Skin preview could not load the file', error);
    }
}

window.addEventListener('resize', () => {
    const canvas = document.getElementById('skinCanvas');
    if (canvas && state.skin.viewer) {
        const stage = canvas.parentElement;
        try {
            state.skin.viewer.setSize(Math.max(260, stage.clientWidth), Math.max(320, stage.clientHeight));
        } catch (ignored) {
            // Resizing is cosmetic; the next render rebuilds the viewer.
        }
    }
    const editorCanvas = document.getElementById('skinEditorCanvas');
    if (editorCanvas && state.skinEditor.viewer) {
        const stage = editorCanvas.parentElement;
        try {
            state.skinEditor.viewer.setSize(Math.max(220, stage.clientWidth), Math.max(280, stage.clientHeight));
        } catch (ignored) {
            // The modal can be closing while the window resizes.
        }
    }
});

/* Boot */

function bootError(error) {
    const hint = $('#bootHint');
    if (hint) hint.textContent = error?.message || 'Не получилось связаться с лаунчером.';
    const overlay = $('#boot');
    if (overlay && !overlay.querySelector('.boot-retry')) {
        const button = document.createElement('button');
        button.className = 'btn small boot-retry';
        button.type = 'button';
        button.textContent = 'Попробовать снова';
        button.addEventListener('click', () => {
            button.remove();
            boot();
        });
        overlay.appendChild(button);
    }
}

async function boot() {
    let storedTheme = 'system';
    try {
        storedTheme = localStorage.getItem('grove.theme') || 'system';
    } catch (ignored) {
        // Storage can be unavailable; the default theme is fine.
    }
    applyTheme(storedTheme);
    const hint = $('#bootHint');
    if (hint) hint.textContent = 'Собираю вещи';
    try {
        const data = await call('app.bootstrap');
        state.app = data.app || {};
        state.repository = data.updateRepository || 'grove-launcher/grove';
        state.accounts = data.accounts || [];
        state.instances = data.instances || [];
        state.settings = data.settings || {
            memoryMb: 4096,
            width: 1280,
            height: 720,
            fullscreen: false,
            jvmArgs: [],
            theme: 'system',
            closeOnLaunch: false,
            activeInstanceId: null,
            autoUpdate: true,
            showSnapshots: false,
            javaPath: null,
            gpu: 'auto',
            accent: null
        };
        state.javas = data.javas || [];
        state.gpus = data.gpus || [];
        state.running = new Set(data.running || []);
        if (!state.instances.some(instance => instance.id === state.settings.activeInstanceId)) {
            state.settings.activeInstanceId = state.instances[0]?.id || null;
        }
        currentAccent = normalizeAccent(state.settings.accent);
        applyTheme(state.settings.theme);
        renderAll();
        $('#shell')?.classList.add('ready');
        $('#boot')?.classList.add('gone');
        if (state.settings.autoUpdate) {
            setTimeout(() => checkUpdate(true), 1800);
        }
    } catch (error) {
        bootError(error);
    }
}

boot();
