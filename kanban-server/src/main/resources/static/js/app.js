import { ApiClient, StompClient, loadCache, saveCache, loadQueue } from './api.js';
import {
    esc, renderBoardView, renderListView, renderCalendarView,
    renderTimelineView, renderWorkloadView, renderAnalyticsView,
} from './views.js';
import {
    openTaskModal, openNotificationsModal, openAccountModal, openProjectSettingsModal,
    openOrgAdminModal, openWorkspaceModal, openLabelsModal, openWorkflowsModal,
    openAutomationsModal, openSyncQueueModal,
} from './modals.js';

const THEME_KEY = 'ek_theme_v1';
const state = {
    view: 'board',
    orgs: [],
    workspaces: [],
    projects: [],
    orgId: null,
    wsId: null,
    projectId: null,
    boardId: null,
    showArchivedProjects: false,
    showArchivedBoards: false,
    undoStack: [],
    redoStack: [],
};

const api = new ApiClient(onSessionUpdated);
const stomp = new StompClient(handleLiveEvent, (msg) => toast(msg));

function toast(message, kind = 'info') {
    const container = document.getElementById('toast-container');
    const el = document.createElement('div');
    el.className = `toast ${kind}`;
    el.textContent = message;
    container.appendChild(el);
    setTimeout(() => el.remove(), 4000);
}

function applyTheme(theme) {
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem(THEME_KEY, theme);
}
applyTheme(localStorage.getItem(THEME_KEY) || 'dark');

function openModal(title, html) {
    document.getElementById('modal-title').textContent = title;
    document.getElementById('modal-body').innerHTML = html;
    document.getElementById('modal-backdrop').classList.remove('hidden');
}

function closeModal() {
    document.getElementById('modal-backdrop').classList.add('hidden');
    document.getElementById('modal-body').innerHTML = '';
}

document.getElementById('modal-close').onclick = closeModal;
document.getElementById('modal-backdrop').onclick = (e) => {
    if (e.target.id === 'modal-backdrop') closeModal();
};

function updateUndoButtons() {
    document.getElementById('btn-undo').disabled = state.undoStack.length === 0;
    document.getElementById('btn-redo').disabled = state.redoStack.length === 0;
}

function pushUndo(cmd) {
    state.undoStack.push(cmd);
    state.redoStack = [];
    updateUndoButtons();
}

function refreshSyncBadge() {
    document.getElementById('sync-count').textContent = String(loadQueue().length);
}

function getActiveProject() {
    return state.projects.find(p => p.id === state.projectId) || null;
}

function viewCtx() {
    return {
        stage: document.getElementById('view-stage'),
        project: getActiveProject(),
        api,
        state,
        toast,
        pushUndo,
        openModal,
        closeModal,
        refreshSyncBadge,
        refreshUnread: refreshUnreadCount,
        refreshView: renderActiveView,
        reloadProjects: () => loadProjects(state.wsId),
        reloadWorkspaces: (orgId, wsId) => loadWorkspaces(orgId, wsId),
        updateSessionUser: (user) => {
            api.setSession({ ...api.session, user });
            renderUserSummary();
        },
        openTaskModal: (id) => openTaskModal(viewCtx(), id),
    };
}

function renderUserSummary() {
    const u = api.session?.user;
    document.getElementById('user-summary').textContent = u
        ? `${u.fullName} (@${u.username}, ${u.systemRole})`
        : '';
}

function onSessionUpdated(session) {
    const authScreen = document.getElementById('auth-screen');
    const appShell = document.getElementById('app-shell');
    if (!session) {
        stomp.disconnect();
        authScreen.classList.remove('hidden');
        appShell.classList.add('hidden');
    } else {
        authScreen.classList.add('hidden');
        appShell.classList.remove('hidden');
        renderUserSummary();
    }
}

async function renderActiveView() {
    const proj = getActiveProject();
    document.getElementById('active-project-title').textContent = proj ? `[${proj.projectKey}] ${proj.name}` : 'Select a Project';
    document.getElementById('active-project-meta').textContent = proj
        ? `${proj.goal || proj.description || ''} ${proj.dueDate ? `| Due: ${proj.dueDate}` : ''}`.trim()
        : '';

    const ctx = viewCtx();
    if (state.view === 'board') await renderBoardView(ctx);
    else if (state.view === 'list') await renderListView(ctx);
    else if (state.view === 'calendar') await renderCalendarView(ctx);
    else if (state.view === 'timeline') await renderTimelineView(ctx);
    else if (state.view === 'workload') await renderWorkloadView(ctx);
    else if (state.view === 'analytics') await renderAnalyticsView(ctx);
}

async function loadOrganizations(preferredOrgId = null) {
    try {
        state.orgs = await api.request('GET', '/api/v1/organizations');
        const cache = loadCache();
        cache.orgs = state.orgs;
        saveCache(cache);
    } catch (err) {
        if (err.status === 0) {
            state.orgs = loadCache().orgs || [];
        } else {
            toast(err.message, 'error');
            return;
        }
    }
    const sel = document.getElementById('org-select');
    sel.innerHTML = state.orgs.map(o => `<option value="${o.id}">${esc(o.name)} (${esc(o.slug)})</option>`).join('') || '<option value="">No organizations</option>';
    if (preferredOrgId && state.orgs.some(o => o.id === preferredOrgId)) state.orgId = preferredOrgId;
    else if (!state.orgs.some(o => o.id === state.orgId)) state.orgId = state.orgs[0]?.id || null;
    if (state.orgId) sel.value = String(state.orgId);
    await loadWorkspaces(state.orgId);
}

async function loadWorkspaces(orgId, preferredWsId = null) {
    const sel = document.getElementById('ws-select');
    if (!orgId) {
        state.workspaces = [];
        sel.innerHTML = '';
        await loadProjects(null);
        return;
    }
    try {
        state.workspaces = await api.request('GET', `/api/v1/organizations/${orgId}/workspaces`);
        const cache = loadCache();
        cache.workspaces[orgId] = state.workspaces;
        saveCache(cache);
    } catch (err) {
        if (err.status === 0) state.workspaces = loadCache().workspaces[orgId] || [];
        else { toast(err.message, 'error'); return; }
    }
    sel.innerHTML = state.workspaces.map(w => `<option value="${w.id}">${esc(w.name)}</option>`).join('') || '<option value="">No workspaces</option>';
    if (preferredWsId && state.workspaces.some(w => w.id === preferredWsId)) state.wsId = preferredWsId;
    else if (!state.workspaces.some(w => w.id === state.wsId)) state.wsId = state.workspaces[0]?.id || null;
    if (state.wsId) sel.value = String(state.wsId);
    await loadProjects(state.wsId);
}

async function loadProjects(wsId) {
    const ul = document.getElementById('project-list');
    if (!wsId) {
        state.projects = [];
        state.projectId = null;
        ul.innerHTML = '';
        await renderActiveView();
        return;
    }
    try {
        state.projects = await api.request('GET', `/api/v1/workspaces/${wsId}/projects?includeArchived=${state.showArchivedProjects}`);
        const cache = loadCache();
        cache.projects[wsId] = state.projects;
        saveCache(cache);
    } catch (err) {
        if (err.status === 0) state.projects = loadCache().projects[wsId] || [];
        else { toast(err.message, 'error'); return; }
    }
    if (!state.projects.some(p => p.id === state.projectId)) {
        state.projectId = state.projects[0]?.id || null;
        state.boardId = null;
    }
    ul.innerHTML = state.projects.map(p => `
        <li class="project-item ${p.id === state.projectId ? 'active' : ''}" data-id="${p.id}">
            <span><strong>[${esc(p.projectKey)}]</strong> ${esc(p.name)}</span>
            <span class="muted-text">${p.archived ? 'ARCH' : (p.template ? 'TPL' : '')}</span>
        </li>
    `).join('') || '<li class="muted-text" style="padding:0.5rem;">No projects yet.</li>';

    ul.querySelectorAll('.project-item').forEach(li => {
        li.onclick = () => {
            state.projectId = Number(li.dataset.id);
            state.boardId = null;
            document.getElementById('presence-pill').textContent = 'Active: -';
            stomp.subscribeProject(state.projectId);
            loadProjects(wsId);
        };
    });
    stomp.subscribeProject(state.projectId);
    await renderActiveView();
}

async function refreshHealthAndSync() {
    const pill = document.getElementById('health-pill');
    try {
        const h = await api.request('GET', '/api/v1/health', null, { auth: false });
        pill.textContent = `ONLINE (${h.status})`;
        pill.className = 'pill pill-online';
        if (loadQueue().some(q => q.status === 'PENDING')) {
            const results = await api.flushQueue();
            refreshSyncBadge();
            if (results.length) {
                toast(`Auto-synced ${results.length} offline mutation(s)`, 'success');
                renderActiveView();
            }
        }
    } catch {
        pill.textContent = 'OFFLINE (Cached)';
        pill.className = 'pill pill-offline';
    }
}

async function refreshUnreadCount() {
    try {
        const res = await api.request('GET', '/api/v1/notifications/unread-count');
        document.getElementById('unread-count').textContent = String(res?.unreadCount ?? 0);
    } catch {
        // Ignore when offline
    }
}

function handleLiveEvent(event) {
    if (!event) return;
    if (event.eventType === 'PRESENCE_UPDATE') {
        if (event.projectId === state.projectId) {
            document.getElementById('presence-pill').textContent = `Active: ${event.summary || '-'}`;
        }
        return;
    }
    toast(`Live [${event.eventType}] by @${event.actorUsername}: ${event.summary || ''}`);
    if (event.projectId === state.projectId) {
        renderActiveView();
        refreshUnreadCount();
    }
}

async function bootstrapWorkspace() {
    refreshSyncBadge();
    await loadOrganizations();
    await refreshHealthAndSync();
    await refreshUnreadCount();
    stomp.connect(api.getAccessToken());
}

// Auth tab switching
document.querySelectorAll('.auth-tab').forEach(btn => {
    btn.onclick = () => {
        document.querySelectorAll('.auth-tab').forEach(b => b.classList.toggle('active', b === btn));
        const t = btn.dataset.authTab;
        document.getElementById('login-form').classList.toggle('hidden', t !== 'login');
        document.getElementById('register-form').classList.toggle('hidden', t !== 'register');
        document.getElementById('forgot-panel').classList.toggle('hidden', t !== 'forgot');
        document.getElementById('auth-error').classList.add('hidden');
    };
});

const showAuthErr = (msg) => {
    const el = document.getElementById('auth-error');
    el.textContent = msg;
    el.classList.remove('hidden');
};

document.getElementById('login-form').onsubmit = async (e) => {
    e.preventDefault();
    try {
        const session = await api.request('POST', '/api/v1/auth/login', {
            usernameOrEmail: document.getElementById('login-identifier').value.trim(),
            password: document.getElementById('login-password').value,
        }, { auth: false });
        api.setSession(session);
        bootstrapWorkspace();
    } catch (err) { showAuthErr(err.message); }
};

document.getElementById('register-form').onsubmit = async (e) => {
    e.preventDefault();
    try {
        const session = await api.request('POST', '/api/v1/auth/register', {
            fullName: document.getElementById('reg-fullname').value.trim(),
            username: document.getElementById('reg-username').value.trim(),
            email: document.getElementById('reg-email').value.trim(),
            password: document.getElementById('reg-password').value,
        }, { auth: false });
        api.setSession(session);
        bootstrapWorkspace();
    } catch (err) { showAuthErr(err.message); }
};

document.getElementById('forgot-form').onsubmit = async (e) => {
    e.preventDefault();
    try {
        const res = await api.request('POST', '/api/v1/auth/forgot-password', {
            email: document.getElementById('forgot-email').value.trim(),
        }, { auth: false });
        const banner = document.getElementById('dev-reset-banner');
        banner.textContent = res.devResetToken ? `Dev Reset Token: ${res.devResetToken}` : res.message;
        banner.classList.remove('hidden');
        if (res.devResetToken) document.getElementById('reset-token').value = res.devResetToken;
    } catch (err) { showAuthErr(err.message); }
};

document.getElementById('reset-form').onsubmit = async (e) => {
    e.preventDefault();
    try {
        await api.request('POST', '/api/v1/auth/reset-password', {
            token: document.getElementById('reset-token').value.trim(),
            newPassword: document.getElementById('reset-password').value,
        }, { auth: false });
        toast('Password reset complete! Please sign in.', 'success');
        document.querySelector('[data-auth-tab="login"]').click();
    } catch (err) { showAuthErr(err.message); }
};

// Navigation & Topbar Actions
document.querySelectorAll('#view-tabs .view-tab').forEach(btn => {
    btn.onclick = () => {
        document.querySelectorAll('#view-tabs .view-tab').forEach(b => b.classList.toggle('active', b === btn));
        state.view = btn.dataset.view;
        renderActiveView();
    };
});

document.getElementById('org-select').onchange = (e) => {
    state.orgId = Number(e.target.value) || null;
    loadWorkspaces(state.orgId);
};
document.getElementById('ws-select').onchange = (e) => {
    state.wsId = Number(e.target.value) || null;
    loadProjects(state.wsId);
};
document.getElementById('chk-archived-projects').onchange = (e) => {
    state.showArchivedProjects = e.target.checked;
    loadProjects(state.wsId);
};

document.getElementById('btn-theme').onclick = () => {
    const next = document.documentElement.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
    applyTheme(next);
};
document.getElementById('btn-refresh').onclick = () => {
    loadOrganizations(state.orgId);
    refreshHealthAndSync();
    refreshUnreadCount();
};
document.getElementById('btn-logout').onclick = async () => {
    try {
        if (api.session?.refreshToken) {
            await api.request('POST', '/api/v1/auth/logout', { refreshToken: api.session.refreshToken });
        }
    } catch { /* ignore */ }
    api.setSession(null);
};

const runUndo = async () => {
    const cmd = state.undoStack.pop();
    if (!cmd) return;
    try {
        await cmd.undo();
        state.redoStack.push(cmd);
        updateUndoButtons();
        toast(`Undid: ${cmd.description}`);
        renderActiveView();
    } catch (err) { toast(err.message, 'error'); updateUndoButtons(); }
};
const runRedo = async () => {
    const cmd = state.redoStack.pop();
    if (!cmd) return;
    try {
        await cmd.redo();
        state.undoStack.push(cmd);
        updateUndoButtons();
        toast(`Redid: ${cmd.description}`);
        renderActiveView();
    } catch (err) { toast(err.message, 'error'); updateUndoButtons(); }
};
document.getElementById('btn-undo').onclick = runUndo;
document.getElementById('btn-redo').onclick = runRedo;

document.getElementById('btn-notifications').onclick = () => openNotificationsModal(viewCtx());
document.getElementById('btn-profile').onclick = () => openAccountModal(viewCtx());
document.getElementById('btn-sync-queue').onclick = () => openSyncQueueModal(viewCtx());

document.getElementById('btn-join-invite').onclick = async () => {
    const token = prompt('Paste invitation token:');
    if (!token?.trim()) return;
    try {
        const res = await api.request('POST', '/api/v1/invitations/accept', { token: token.trim() });
        toast('Joined organization!', 'success');
        loadOrganizations(res.organizationId);
    } catch (err) { toast(err.message, 'error'); }
};

document.getElementById('btn-new-org').onclick = async () => {
    const name = prompt('Organization Name:');
    if (!name?.trim()) return;
    try {
        const o = await api.request('POST', '/api/v1/organizations', { name: name.trim() });
        loadOrganizations(o.id);
    } catch (err) { toast(err.message, 'error'); }
};
document.getElementById('btn-org-admin').onclick = () => {
    const org = state.orgs.find(o => o.id === state.orgId);
    if (!org) toast('Select an organization first', 'error');
    else openOrgAdminModal(viewCtx(), org);
};

document.getElementById('btn-new-ws').onclick = async () => {
    if (!state.orgId) { toast('Select an organization first', 'error'); return; }
    const name = prompt('Workspace Name:');
    if (!name?.trim()) return;
    try {
        const ws = await api.request('POST', `/api/v1/organizations/${state.orgId}/workspaces`, { name: name.trim() });
        loadWorkspaces(state.orgId, ws.id);
    } catch (err) { toast(err.message, 'error'); }
};
document.getElementById('btn-ws-settings').onclick = () => {
    const ws = state.workspaces.find(w => w.id === state.wsId);
    if (!ws) toast('Select a workspace first', 'error');
    else openWorkspaceModal(viewCtx(), ws, state.orgId);
};

document.getElementById('btn-new-project').onclick = () => {
    if (!state.wsId) { toast('Select a workspace first', 'error'); return; }
    const templates = state.projects.filter(p => p.template && !p.archived);
    openModal('New Project', `
        <form id="frm-new-proj" class="stack-sm">
            <label>Source Template
                <select id="np-tpl">
                    <option value="">(Blank Project)</option>
                    ${templates.map(t => `<option value="${t.id}">[${esc(t.projectKey)}] ${esc(t.name)}</option>`).join('')}
                </select>
            </label>
            <label>Project Key (e.g. KAN) <input type="text" id="np-key" required placeholder="KAN"></label>
            <label>Project Name <input type="text" id="np-name" required placeholder="Enterprise Web"></label>
            <label class="checkbox-inline"><input type="checkbox" id="np-mark-tpl"> Mark as project template</label>
            <button type="submit" class="btn btn-primary">Create Project</button>
        </form>
    `);
    document.getElementById('frm-new-proj').onsubmit = async (e) => {
        e.preventDefault();
        const key = document.getElementById('np-key').value.trim().toUpperCase();
        const name = document.getElementById('np-name').value.trim();
        const tplId = document.getElementById('np-tpl').value;
        try {
            const created = tplId
                ? await api.request('POST', `/api/v1/projects/${tplId}/duplicate`, { projectKey: key, name })
                : await api.request('POST', `/api/v1/workspaces/${state.wsId}/projects`, {
                    projectKey: key, name, template: document.getElementById('np-mark-tpl').checked,
                });
            state.projectId = created.id;
            closeModal();
            toast(`Created project [${created.projectKey}]`, 'success');
            loadProjects(state.wsId);
        } catch (err) { toast(err.message, 'error'); }
    };
};

document.getElementById('btn-import-backup').onclick = () => {
    if (!state.wsId) { toast('Select a workspace first', 'error'); return; }
    openModal('Import Project JSON Backup', `
        <form id="frm-imp-json" class="stack-sm">
            <label>Backup JSON File <input type="file" id="ij-file" accept=".json" required></label>
            <label>Target Project Key (optional override) <input type="text" id="ij-key" placeholder="RST"></label>
            <button type="submit" class="btn btn-primary">Restore Project</button>
        </form>
    `);
    document.getElementById('frm-imp-json').onsubmit = async (e) => {
        e.preventDefault();
        const file = document.getElementById('ij-file').files?.[0];
        if (!file) return;
        const fd = new FormData();
        fd.append('file', file);
        const key = document.getElementById('ij-key').value.trim().toUpperCase();
        const q = key ? `?projectKey=${encodeURIComponent(key)}` : '';
        try {
            const restored = await api.request('POST', `/api/v1/workspaces/${state.wsId}/projects/import/json${q}`, fd);
            state.projectId = restored.id;
            closeModal();
            toast(`Restored [${restored.projectKey}]`, 'success');
            loadProjects(state.wsId);
        } catch (err) { toast(err.message, 'error'); }
    };
};

document.getElementById('btn-dup-project').onclick = async () => {
    const p = getActiveProject();
    if (!p) { toast('Select a project first', 'error'); return; }
    const key = prompt('New Project Key:');
    if (!key?.trim()) return;
    const name = prompt('New Project Name:', `${p.name} Copy`);
    if (!name?.trim()) return;
    try {
        const dup = await api.request('POST', `/api/v1/projects/${p.id}/duplicate`, { projectKey: key.trim().toUpperCase(), name: name.trim() });
        state.projectId = dup.id;
        toast(`Duplicated [${dup.projectKey}]`, 'success');
        loadProjects(state.wsId);
    } catch (err) { toast(err.message, 'error'); }
};

document.getElementById('btn-archive-project').onclick = async () => {
    const p = getActiveProject();
    if (!p) { toast('Select a project first', 'error'); return; }
    try {
        const action = p.archived ? 'restore' : 'archive';
        await api.request('POST', `/api/v1/projects/${p.id}/${action}`);
        toast(`Project ${action}d`, 'success');
        loadProjects(state.wsId);
    } catch (err) { toast(err.message, 'error'); }
};

document.getElementById('btn-proj-settings').onclick = () => {
    const p = getActiveProject();
    if (!p) toast('Select a project first', 'error');
    else openProjectSettingsModal(viewCtx(), p);
};
document.getElementById('btn-proj-labels').onclick = () => {
    const p = getActiveProject();
    if (!p) toast('Select a project first', 'error');
    else openLabelsModal(viewCtx(), p);
};
document.getElementById('btn-proj-workflows').onclick = () => {
    const p = getActiveProject();
    if (!p) toast('Select a project first', 'error');
    else openWorkflowsModal(viewCtx(), p);
};
document.getElementById('btn-proj-automations').onclick = () => {
    const p = getActiveProject();
    if (!p) toast('Select a project first', 'error');
    else openAutomationsModal(viewCtx(), p);
};

// Global Keyboard Shortcuts
window.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') closeModal();
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z' && !e.shiftKey) {
        if (!['INPUT', 'TEXTAREA'].includes(document.activeElement?.tagName)) { e.preventDefault(); runUndo(); }
    } else if ((e.ctrlKey || e.metaKey) && (e.key.toLowerCase() === 'y' || (e.shiftKey && e.key.toLowerCase() === 'z'))) {
        if (!['INPUT', 'TEXTAREA'].includes(document.activeElement?.tagName)) { e.preventDefault(); runRedo(); }
    } else if (e.key === 'F5') {
        e.preventDefault();
        loadOrganizations(state.orgId);
        refreshHealthAndSync();
    }
});

if (api.session?.accessToken) {
    onSessionUpdated(api.session);
    bootstrapWorkspace();
} else {
    onSessionUpdated(null);
}
