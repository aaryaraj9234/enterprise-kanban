const STORAGE_SESSION = 'ek_session_v1';
const STORAGE_CACHE = 'ek_offline_cache_v1';
const STORAGE_QUEUE = 'ek_offline_queue_v1';

export function loadCache() {
    try {
        return JSON.parse(localStorage.getItem(STORAGE_CACHE) || '{"orgs":[],"workspaces":{},"projects":{},"boards":{},"tasks":{}}');
    } catch {
        return { orgs: [], workspaces: {}, projects: {}, boards: {}, tasks: {} };
    }
}

export function saveCache(cache) {
    localStorage.setItem(STORAGE_CACHE, JSON.stringify(cache));
}

export function loadQueue() {
    try {
        return JSON.parse(localStorage.getItem(STORAGE_QUEUE) || '[]');
    } catch {
        return [];
    }
}

export function saveQueue(queue) {
    localStorage.setItem(STORAGE_QUEUE, JSON.stringify(queue));
}

export class ApiClient {
    constructor(onSessionChange) {
        this.onSessionChange = onSessionChange;
        try {
            this.session = JSON.parse(localStorage.getItem(STORAGE_SESSION) || 'null');
        } catch {
            this.session = null;
        }
    }

    setSession(session) {
        this.session = session;
        if (session) {
            localStorage.setItem(STORAGE_SESSION, JSON.stringify(session));
        } else {
            localStorage.removeItem(STORAGE_SESSION);
        }
        if (this.onSessionChange) this.onSessionChange(session);
    }

    getAccessToken() {
        return this.session?.accessToken || null;
    }

    async request(method, path, body = null, { auth = true, retryRefresh = true } = {}) {
        const headers = { Accept: 'application/json' };
        if (body !== null && !(body instanceof FormData)) {
            headers['Content-Type'] = 'application/json';
        }
        if (auth && this.session?.accessToken) {
            headers.Authorization = `Bearer ${this.session.accessToken}`;
        }

        let res;
        try {
            res = await fetch(path, {
                method,
                headers,
                body: body === null ? undefined : (body instanceof FormData ? body : JSON.stringify(body)),
            });
        } catch (err) {
            const offlineErr = new Error('Network unreachable (offline)');
            offlineErr.status = 0;
            throw offlineErr;
        }

        if (res.status === 401 && auth && retryRefresh && this.session?.refreshToken) {
            const refreshed = await this.tryRefresh();
            if (refreshed) {
                return this.request(method, path, body, { auth, retryRefresh: false });
            }
        }

        const text = await res.text();
        let data = null;
        try {
            data = text ? JSON.parse(text) : null;
        } catch {
            data = text;
        }

        if (!res.ok) {
            const msg = data?.message || data?.error || `HTTP ${res.status}`;
            const err = new Error(msg);
            err.status = res.status;
            err.payload = data;
            throw err;
        }
        return data;
    }

    async tryRefresh() {
        try {
            const next = await this.request('POST', '/api/v1/auth/refresh', {
                refreshToken: this.session.refreshToken,
            }, { auth: false, retryRefresh: false });
            this.setSession(next);
            return true;
        } catch {
            this.setSession(null);
            return false;
        }
    }

    async downloadBlob(path) {
        const headers = {};
        if (this.session?.accessToken) {
            headers.Authorization = `Bearer ${this.session.accessToken}`;
        }
        const res = await fetch(path, { headers });
        if (!res.ok) throw new Error(`Download failed (HTTP ${res.status})`);
        return await res.blob();
    }

    enqueueOffline(operationType, entityId, baseVersion, payload) {
        const queue = loadQueue();
        const op = {
            operationId: crypto.randomUUID ? crypto.randomUUID() : `op-${Date.now()}-${Math.random()}`,
            operationType,
            entityId,
            baseVersion: baseVersion ?? null,
            payloadJson: JSON.stringify(payload),
            status: 'PENDING',
        };
        queue.push(op);
        saveQueue(queue);
        return op;
    }

    async flushQueue() {
        const queue = loadQueue();
        const pending = queue.filter(q => q.status === 'PENDING');
        if (!pending.length) return [];
        const results = await this.request('POST', '/api/v1/sync/operations', pending.map(p => ({
            operationId: p.operationId,
            operationType: p.operationType,
            entityId: p.entityId,
            baseVersion: p.baseVersion,
            payloadJson: p.payloadJson,
        })));
        const byId = new Map(results.map(r => [r.operationId, r]));
        const nextQueue = [];
        for (const item of queue) {
            const res = byId.get(item.operationId);
            if (!res) {
                nextQueue.push(item);
            } else if (res.status !== 'SYNCED') {
                nextQueue.push({
                    ...item,
                    status: res.status,
                    baseVersion: res.serverVersion ?? item.baseVersion,
                    lastError: res.message,
                });
            }
        }
        saveQueue(nextQueue);
        return results;
    }
}

export class StompClient {
    constructor(onEvent, onStatus) {
        this.onEvent = onEvent;
        this.onStatus = onStatus;
        this.ws = null;
        this.connected = false;
        this.desiredProjectId = null;
        this.subSeq = 1;
        this.activeSubs = [];
    }

    connect(token) {
        this.disconnect();
        if (!token) return;
        const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
        const url = `${proto}//${location.host}/ws?token=${encodeURIComponent(token)}`;
        try {
            this.ws = new WebSocket(url);
        } catch {
            return;
        }
        this.ws.onopen = () => {
            this.ws.send('CONNECT\naccept-version:1.2\nhost:localhost\n\n\u0000');
        };
        this.ws.onmessage = (evt) => {
            const frames = String(evt.data).split('\u0000');
            for (const raw of frames) {
                const frame = raw.trimStart();
                if (!frame) continue;
                if (frame.startsWith('CONNECTED')) {
                    this.connected = true;
                    if (this.onStatus) this.onStatus('Live sync connected');
                    if (this.desiredProjectId) this.subscribeProject(this.desiredProjectId);
                } else if (frame.startsWith('MESSAGE')) {
                    const idx = frame.indexOf('\n\n') >= 0 ? frame.indexOf('\n\n') + 2
                        : (frame.indexOf('\r\n\r\n') >= 0 ? frame.indexOf('\r\n\r\n') + 4 : -1);
                    if (idx >= 0) {
                        try {
                            const payload = JSON.parse(frame.slice(idx).trim());
                            if (this.onEvent) this.onEvent(payload);
                        } catch {
                            // Ignore malformed payload
                        }
                    }
                }
            }
        };
        this.ws.onclose = () => {
            this.connected = false;
        };
    }

    subscribeProject(projectId) {
        this.desiredProjectId = projectId;
        if (!this.ws || !this.connected) return;
        for (const subId of this.activeSubs) {
            this.ws.send(`UNSUBSCRIBE\nid:${subId}\n\n\u0000`);
        }
        this.activeSubs = [];
        if (projectId) {
            const s1 = `sub-${this.subSeq++}`;
            const s2 = `sub-${this.subSeq++}`;
            this.activeSubs = [s1, s2];
            this.ws.send(`SUBSCRIBE\nid:${s1}\ndestination:/topic/projects/${projectId}\n\n\u0000`);
            this.ws.send(`SUBSCRIBE\nid:${s2}\ndestination:/topic/projects/${projectId}/presence\n\n\u0000`);
        }
    }

    disconnect() {
        if (this.ws) {
            try {
                this.ws.send('DISCONNECT\n\n\u0000');
                this.ws.close();
            } catch {
                // Ignore
            }
        }
        this.ws = null;
        this.connected = false;
        this.activeSubs = [];
    }
}
