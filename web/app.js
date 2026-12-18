const API = "/api";

/* ===================== Логирование ===================== */
function log(step, ...args) {
    const ts = new Date().toISOString().substring(11, 23);
    console.log(
        `%c[${ts}] [${step}]`,
        "color:#4a9eff;font-weight:bold",
        ...args,
    );
}
function logOk(step, ...args) {
    const ts = new Date().toISOString().substring(11, 23);
    console.log(
        `%c[${ts}] [${step}] ✅`,
        "color:#2ecc71;font-weight:bold",
        ...args,
    );
}
function logErr(step, ...args) {
    const ts = new Date().toISOString().substring(11, 23);
    console.error(`[${ts}] [${step}] ❌`, ...args);
}

/* ===================== Утилиты ===================== */
function getToken() {
    return localStorage.getItem("token");
}
function setToken(t) {
    t ? localStorage.setItem("token", t) : localStorage.removeItem("token");
}

function authHeaders(extra = {}) {
    const t = getToken();
    return { ...extra, ...(t ? { Authorization: "Bearer " + t } : {}) };
}

function fmtSize(bytes) {
    if (!bytes) return "0 Б";
    const units = ["Б", "КБ", "МБ", "ГБ"];
    let i = 0,
        n = bytes;
    while (n >= 1024 && i < units.length - 1) {
        n /= 1024;
        i++;
    }
    return n.toFixed(1) + " " + units[i];
}

function fmtDate(iso) {
    if (!iso) return "";
    return new Date(iso).toLocaleDateString("ru-RU", {
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
    });
}

async function apiFetch(step, url, options = {}) {
    log(step, "→", options.method || "GET", url);
    const start = performance.now();
    try {
        const r = await fetch(url, options);
        const ms = Math.round(performance.now() - start);
        log(step, "←", r.status, `${ms}ms`, url);
        if (!r.ok) {
            let body = "";
            try {
                body = await r.text();
            } catch (_) {}
            logErr(step, `HTTP ${r.status}`, body.substring(0, 300));
        }
        return r;
    } catch (e) {
        logErr(step, "network error", e.message);
        throw e;
    }
}

/* ===================== Главная страница ===================== */
if (
    location.pathname.endsWith("/") ||
    location.pathname.endsWith("/index.html")
) {
    initIndexPage();
}

function initIndexPage() {
    log("init", "Главная страница загружена");

    const grid = document.getElementById("videoGrid");
    const empty = document.getElementById("empty");
    const uploadCard = document.getElementById("uploadCard");
    const loginBtn = document.getElementById("loginBtn");
    const logoutBtn = document.getElementById("logoutBtn");
    const userLabel = document.getElementById("userLabel");

    function updateAuthUI() {
        const token = getToken();
        loginBtn.hidden = !!token;
        logoutBtn.hidden = !token;
        userLabel.textContent = token ? "Вы вошли" : "Гость";
        uploadCard.hidden = !token;
        log(
            "auth",
            token ? "Токен найден в localStorage" : "Токена нет (гость)",
        );
    }

    loginBtn?.addEventListener("click", () => openAuthModal());
    logoutBtn?.addEventListener("click", () => {
        log("auth", "Выход — удаляем токен");
        setToken(null);
        updateAuthUI();
    });

    document
        .getElementById("refreshBtn")
        ?.addEventListener("click", loadVideos);
    document
        .getElementById("uploadForm")
        ?.addEventListener("submit", handleUpload);

    updateAuthUI();
    loadVideos();

    async function loadVideos() {
        grid.innerHTML = '<div class="muted">Загрузка...</div>';
        try {
            const r = await apiFetch("videos", `${API}/videos`, {
                headers: authHeaders(),
            });
            if (!r.ok) throw new Error("HTTP " + r.status);
            const videos = await r.json();
            logOk("videos", `получено ${videos.length} видео`);
            renderVideos(videos);
        } catch (e) {
            grid.innerHTML = "";
            empty.hidden = false;
            empty.textContent = "Не удалось загрузить список видео";
            logErr("videos", e.message);
        }
    }

    function renderVideos(videos) {
        grid.innerHTML = "";
        empty.hidden = videos.length > 0;
        for (const v of videos) {
            const card = document.createElement("div");
            card.className = "card";
            card.innerHTML = `
        <div class="card-thumb">▶</div>
        <div class="card-body">
          <div class="card-title">${escapeHtml(v.title || v.originalName)}</div>
          <div class="card-meta">${fmtSize(v.sizeBytes)} · ${fmtDate(v.createdAt)}</div>
        </div>`;
            card.addEventListener("click", () => {
                log("nav", `Открываем видео #${v.id}`);
                location.href = `watch.html?id=${v.id}`;
            });
            grid.appendChild(card);
        }
    }
}

/* ===================== Чанковая загрузка ===================== */
const CHUNK_SIZE = 5 * 1024 * 1024; // 5 МБ
const PARALLEL = 4;

async function handleUpload(e) {
    e.preventDefault();
    const file = document.getElementById("file").files[0];
    const title = document.getElementById("title").value.trim();
    if (!file) return;

    const progress = document.getElementById("progress");
    const status = document.getElementById("uploadStatus");
    progress.hidden = false;
    progress.value = 0;
    status.textContent = "Инициализация...";

    const totalChunks = Math.ceil(file.size / CHUNK_SIZE);
    log(
        "upload",
        `Старт загрузки: ${file.name}, ${fmtSize(file.size)}, чанков: ${totalChunks}`,
    );

    let uploadId;
    try {
        const initResp = await apiFetch("upload.init", `${API}/upload/init`, {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify({
                originalName: file.name,
                mimeType: file.type || "application/octet-stream",
                totalSize: file.size,
                chunkSize: CHUNK_SIZE,
            }),
        });
        if (!initResp.ok) throw new Error("init " + initResp.status);
        const data = await initResp.json();
        uploadId = data.uploadId;
        logOk(
            "upload.init",
            `uploadId=${uploadId}, totalChunks=${data.totalChunks}`,
        );
        status.textContent = `ID: ${uploadId.substring(0, 8)}…`;
    } catch (err) {
        logErr("upload.init", err.message);
        status.textContent = "Ошибка инициализации: " + err.message;
        return;
    }

    let uploaded = 0;
    let next = 0;
    let failed = false;

    async function worker(workerId) {
        while (!failed) {
            const i = next++;
            if (i >= totalChunks) return;

            const start = i * CHUNK_SIZE;
            const end = Math.min(start + CHUNK_SIZE, file.size);
            const blob = file.slice(start, end);

            let ok = false;
            for (let attempt = 1; attempt <= 3 && !ok; attempt++) {
                try {
                    const fd = new FormData();
                    fd.append("file", blob, "chunk");
                    log(
                        `chunk.${workerId}`,
                        `#${i} (${fmtSize(blob.size)}) попытка ${attempt}`,
                    );
                    const r = await fetch(
                        `${API}/upload/${uploadId}/chunk/${i}`,
                        {
                            method: "POST",
                            headers: authHeaders(),
                            body: fd,
                        },
                    );
                    ok = r.ok;
                    if (!ok)
                        logErr(`chunk.${workerId}`, `#${i} HTTP ${r.status}`);
                } catch (err) {
                    logErr(`chunk.${workerId}`, `#${i} сеть: ${err.message}`);
                }
            }
            if (!ok) {
                failed = true;
                throw new Error("chunk " + i);
            }

            uploaded++;
            progress.value = Math.round((uploaded / totalChunks) * 100);
            status.textContent = `${uploaded} / ${totalChunks} чанков`;
            logOk(
                `chunk.${workerId}`,
                `#${i} готово (${uploaded}/${totalChunks})`,
            );
        }
    }

    try {
        log("upload", `Запуск ${PARALLEL} воркеров`);
        await Promise.all(
            Array.from({ length: PARALLEL }, (_, k) => worker(k + 1)),
        );

        status.textContent = "Сборка файла...";
        log("upload.complete", "Все чанки отправлены, вызываем complete");
        const done = await apiFetch(
            "upload.complete",
            `${API}/upload/${uploadId}/complete`,
            {
                method: "POST",
                headers: authHeaders({ "Content-Type": "application/json" }),
                body: JSON.stringify({ title }),
            },
        );
        if (!done.ok) throw new Error("complete " + done.status);
        const result = await done.json();
        logOk("upload.complete", "Видео создано", result);
        status.textContent = "Готово!";
        progress.hidden = true;
        document.getElementById("uploadForm").reset();
        setTimeout(() => location.reload(), 700);
    } catch (err) {
        logErr("upload", "Ошибка загрузки: " + err.message);
        status.textContent = "Ошибка: " + err.message;
    }
}

/* ===================== Страница просмотра ===================== */
if (location.pathname.endsWith("/watch.html")) {
    initWatchPage();
}

async function initWatchPage() {
    const id = new URLSearchParams(location.search).get("id");
    log("watch", `Страница просмотра, id=${id}`);

    const title = document.getElementById("title");
    const meta = document.getElementById("meta");
    const player = document.getElementById("player");
    const delBtn = document.getElementById("deleteBtn");

    try {
        const r = await apiFetch("video", `${API}/videos/${id}`, {
            headers: authHeaders(),
        });
        if (!r.ok) throw new Error("HTTP " + r.status);
        const v = await r.json();
        logOk("video", "метаданные получены", v);

        title.textContent = v.title || v.originalName;
        meta.textContent = `${fmtSize(v.sizeBytes)} · ${fmtDate(v.createdAt)}`;
        player.src = v.streamUrl || `${API}/videos/${id}/stream`;

        player.addEventListener("error", (e) =>
            logErr("player", "ошибка воспроизведения", e),
        );
        player.addEventListener("loadedmetadata", () =>
            logOk("player", "метаданные видео загружены"),
        );

        if (getToken()) {
            delBtn.hidden = false;
            delBtn.addEventListener("click", async () => {
                if (!confirm("Удалить видео?")) return;
                log("video.delete", `Удаляем #${id}`);
                const d = await apiFetch(
                    "video.delete",
                    `${API}/videos/${id}`,
                    {
                        method: "DELETE",
                        headers: authHeaders(),
                    },
                );
                if (d.ok) {
                    logOk("video.delete", "удалено");
                    location.href = "index.html";
                } else {
                    logErr("video.delete", "не удалось", d.status);
                    alert("Не удалось удалить (" + d.status + ")");
                }
            });
        }
    } catch (e) {
        logErr("video", e.message);
        title.textContent = "Видео не найдено";
        meta.textContent = "Возможно, видео удалено";
    }
}

/* ===================== Авторизация ===================== */
let isRegister = false;

function openAuthModal() {
    document.getElementById("authModal").hidden = false;
    log("auth", "Открыто окно авторизации");
}

document.addEventListener("DOMContentLoaded", () => {
    const modal = document.getElementById("authModal");
    if (!modal) return;

    const closeBtn = document.getElementById("closeModal");
    const toggle = document.getElementById("toggleAuth");
    const title = document.getElementById("authTitle");
    const submit = document.getElementById("authSubmit");
    const email = document.getElementById("authEmail");
    const form = document.getElementById("authForm");

    closeBtn?.addEventListener("click", () => (modal.hidden = true));

    toggle?.addEventListener("click", (e) => {
        e.preventDefault();
        isRegister = !isRegister;
        title.textContent = isRegister ? "Регистрация" : "Вход";
        submit.textContent = isRegister ? "Зарегистрироваться" : "Войти";
        email.hidden = !isRegister;
        email.required = isRegister;
        log("auth", isRegister ? "Режим регистрации" : "Режим входа");
    });

    form?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const username = document.getElementById("authUsername").value.trim();
        const password = document.getElementById("authPassword").value;

        log(
            "auth",
            `${isRegister ? "Регистрация" : "Вход"} для username="${username}"`,
        );

        try {
            if (isRegister) {
                const emailVal = email.value.trim();
                const r = await apiFetch(
                    "auth.register",
                    `${API}/auth/register`,
                    {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({
                            username,
                            email: emailVal,
                            password,
                        }),
                    },
                );
                if (!r.ok) {
                    const err = await r.text().catch(() => "");
                    throw new Error(
                        `register ${r.status} ${err.substring(0, 120)}`,
                    );
                }
                logOk("auth.register", "пользователь создан");
            }

            const r = await apiFetch("auth.login", `${API}/auth/login`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ username, password }),
            });
            if (!r.ok) throw new Error("login " + r.status);
            const data = await r.json();
            setToken(data.token);
            logOk(
                "auth.login",
                `токен получен, роль=${data.user?.role}, срок=${data.expiresInMs}мс`,
            );
            modal.hidden = true;
            location.reload();
        } catch (err) {
            logErr("auth", err.message);
            alert("Ошибка авторизации: " + err.message);
        }
    });
});

function escapeHtml(s) {
    return (s ?? "").replace(
        /[&<>"']/g,
        (c) =>
            ({
                "&": "&amp;",
                "<": "&lt;",
                ">": "&gt;",
                '"': "&quot;",
                "'": "&#39;",
            })[c],
    );
}
