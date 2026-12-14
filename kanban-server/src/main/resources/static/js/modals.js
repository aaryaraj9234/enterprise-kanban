import { esc } from './views.js';
import { loadQueue, saveQueue } from './api.js';

export async function openTaskModal(ctx, taskId) {
    const { api, openModal, closeModal, toast, refreshView, refreshSyncBadge } = ctx;
    let task = await api.request('GET', `/api/v1/tasks/${taskId}`);
    const [labels, members] = await Promise.all([
        api.request('GET', `/api/v1/projects/${task.projectId}/labels`).catch(() => []),
        api.request('GET', `/api/v1/projects/${task.projectId}/members`).catch(() => []),
    ]);
    let activeTab = 'details';

    const renderModal = async () => {
        const statusText = task.statusName || task.statusCode;
        openModal(`${task.taskKey} — ${task.title}`, `
            <div class="row-between">
                <span class="muted-text">Status: <strong>${esc(statusText)}</strong> | Progress: <strong>${task.completionPercent || 0}%</strong> ${task.blocked ? '| <span class="badge badge-blocked">BLOCKED</span>' : ''}</span>
                <div class="inline-actions">
                    <button class="btn btn-secondary btn-sm" id="td-dup">Duplicate</button>
                    <button class="btn btn-danger-outline btn-sm" id="td-arch">${task.archived ? 'Restore' : 'Archive'}</button>
                </div>
            </div>
            <div class="modal-tabs" id="td-tabs">
                ${[
                    ['details', 'Details'],
                    ['subtasks', 'Subtasks'],
                    ['checklists', 'Checklists'],
                    ['comments', 'Comments'],
                    ['deps', 'Dependencies'],
                    ['attachments', 'Attachments'],
                    ['time', 'Time Tracking'],
                ].map(([k, l]) => `<button type="button" class="view-tab ${activeTab === k ? 'active' : ''}" data-tab="${k}">${l}</button>`).join('')}
            </div>
            <div id="td-content"></div>
        `);

        document.querySelectorAll('#td-tabs button').forEach(b => {
            b.onclick = () => { activeTab = b.dataset.tab; renderTabContent(); };
        });
        document.getElementById('td-dup').onclick = async () => {
            try {
                const dup = await api.request('POST', `/api/v1/tasks/${task.id}/duplicate`);
                toast(`Duplicated as ${dup.taskKey}`, 'success');
                refreshView();
            } catch (err) { toast(err.message, 'error'); }
        };
        document.getElementById('td-arch').onclick = async () => {
            try {
                const action = task.archived ? 'restore' : 'archive';
                task = await api.request('POST', `/api/v1/tasks/${task.id}/${action}`);
                toast(`Task ${action}d`, 'success');
                refreshView();
                closeModal();
            } catch (err) { toast(err.message, 'error'); }
        };
        await renderTabContent();
    };

    const renderTabContent = async () => {
        document.querySelectorAll('#td-tabs button').forEach(b => b.classList.toggle('active', b.dataset.tab === activeTab));
        const box = document.getElementById('td-content');
        if (!box) return;

        if (activeTab === 'details') {
            const labelSet = new Set((task.labels || []).map(l => l.id));
            const assigneeSet = new Set(task.assigneeIds || []);
            const watcherSet = new Set(task.watcherIds || []);
            box.innerHTML = `
                <form id="td-frm-details" class="stack-sm">
                    <label>Title <input type="text" id="td-title" required value="${esc(task.title)}"></label>
                    <div class="grid-2">
                        <label>Priority
                            <select id="td-prio">
                                ${['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'].map(p => `<option ${task.priority === p ? 'selected' : ''}>${p}</option>`).join('')}
                            </select>
                        </label>
                        <label>Type
                            <select id="td-type">
                                ${['STANDARD', 'BUG', 'FEATURE', 'MILESTONE', 'EPIC'].map(t => `<option ${task.taskType === t ? 'selected' : ''}>${t}</option>`).join('')}
                            </select>
                        </label>
                        <label>Start Date <input type="date" id="td-start" value="${esc(task.startDate || '')}"></label>
                        <label>Due Date <input type="date" id="td-due" value="${esc(task.dueDate || '')}"></label>
                        <label>Estimated Hours <input type="number" step="0.5" min="0" id="td-est" value="${esc(task.estimatedHours ?? '')}"></label>
                        <label>Recurrence Cron <input type="text" id="td-cron" value="${esc(task.recurrenceCron || '')}" placeholder="0 0 9 * * MON"></label>
                    </div>
                    <div class="grid-2">
                        <label>Assignees
                            <select id="td-assignees" multiple size="3">
                                ${members.map(m => `<option value="${m.userId}" ${assigneeSet.has(m.userId) ? 'selected' : ''}>${esc(m.fullName)} (@${esc(m.username)})</option>`).join('')}
                            </select>
                        </label>
                        <label>Watchers
                            <select id="td-watchers" multiple size="3">
                                ${members.map(m => `<option value="${m.userId}" ${watcherSet.has(m.userId) ? 'selected' : ''}>${esc(m.fullName)} (@${esc(m.username)})</option>`).join('')}
                            </select>
                        </label>
                    </div>
                    <label>Labels
                        <select id="td-labels" multiple size="2">
                            ${labels.map(l => `<option value="${l.id}" ${labelSet.has(l.id) ? 'selected' : ''}>${esc(l.name)}</option>`).join('')}
                        </select>
                    </label>
                    <label>Custom Fields (JSON) <textarea id="td-custom" placeholder='{"sprint":"S12"}'>${esc(task.customFieldsJson || '')}</textarea></label>
                    <label>Description <textarea id="td-desc">${esc(task.description || '')}</textarea></label>
                    <button type="submit" class="btn btn-primary">Save Changes</button>
                </form>
            `;
            document.getElementById('td-frm-details').onsubmit = async (e) => {
                e.preventDefault();
                const customRaw = document.getElementById('td-custom').value.trim();
                if (customRaw) {
                    try { JSON.parse(customRaw); } catch (err) { toast(`Invalid Custom Fields JSON: ${err.message}`, 'error'); return; }
                }
                const selVals = (id) => [...document.getElementById(id).selectedOptions].map(o => Number(o.value));
                const payload = {
                    title: document.getElementById('td-title').value.trim(),
                    description: document.getElementById('td-desc').value,
                    taskType: document.getElementById('td-type').value,
                    priority: document.getElementById('td-prio').value,
                    startDate: document.getElementById('td-start').value || null,
                    dueDate: document.getElementById('td-due').value || null,
                    estimatedHours: document.getElementById('td-est').value ? Number(document.getElementById('td-est').value) : null,
                    recurrenceCron: document.getElementById('td-cron').value.trim() || null,
                    customFieldsJson: customRaw || null,
                    assigneeIds: members.length ? selVals('td-assignees') : task.assigneeIds,
                    watcherIds: members.length ? selVals('td-watchers') : task.watcherIds,
                    labelIds: labels.length ? selVals('td-labels') : (task.labels || []).map(l => l.id),
                    version: task.version,
                };
                try {
                    task = await api.request('PUT', `/api/v1/tasks/${task.id}`, payload);
                    toast('Saved task changes', 'success');
                    refreshView();
                    renderModal();
                } catch (err) {
                    if (err.status === 0) {
                        api.enqueueOffline('UPDATE_TASK', task.id, task.version, payload);
                        refreshSyncBadge();
                        toast('Offline — queued task edit for sync');
                    } else {
                        toast(err.message, 'error');
                    }
                }
            };
        } else if (activeTab === 'subtasks') {
            const subs = await api.request('GET', `/api/v1/tasks/${task.id}/subtasks`);
            box.innerHTML = `
                <form id="td-frm-sub" class="toolbar-group">
                    <input type="text" id="sub-title" required placeholder="Subtask title..." style="flex:1;">
                    <button type="submit" class="btn btn-primary btn-sm">Add Subtask</button>
                </form>
                <div class="stack-sm">
                    ${subs.map(s => `
                        <div class="card-panel row-between" style="margin:0;padding:0.55rem 0.75rem;">
                            <label class="checkbox-inline"><input type="checkbox" class="sub-toggle" data-id="${s.id}" data-ver="${s.version}" data-title="${esc(s.title)}" ${s.completed ? 'checked' : ''}> ${esc(s.title)}</label>
                            <button class="btn btn-danger-outline btn-sm sub-del" data-id="${s.id}">Delete</button>
                        </div>
                    `).join('') || '<div class="muted-text">No subtasks yet.</div>'}
                </div>
            `;
            document.getElementById('td-frm-sub').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('POST', `/api/v1/tasks/${task.id}/subtasks`, { title: document.getElementById('sub-title').value.trim() });
                    task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                    refreshView();
                    renderTabContent();
                } catch (err) { toast(err.message, 'error'); }
            };
            box.querySelectorAll('.sub-toggle').forEach(chk => {
                chk.onchange = async () => {
                    try {
                        await api.request('PUT', `/api/v1/tasks/${task.id}/subtasks/${chk.dataset.id}`, {
                            title: chk.dataset.title, completed: chk.checked, version: Number(chk.dataset.ver),
                        });
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
            box.querySelectorAll('.sub-del').forEach(btn => {
                btn.onclick = async () => {
                    try {
                        await api.request('DELETE', `/api/v1/tasks/${task.id}/subtasks/${btn.dataset.id}`);
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (activeTab === 'checklists') {
            const checklists = await api.request('GET', `/api/v1/tasks/${task.id}/checklists`);
            box.innerHTML = `
                <form id="td-frm-chklist" class="toolbar-group">
                    <input type="text" id="cl-title" required placeholder="New checklist title..." style="flex:1;">
                    <button type="submit" class="btn btn-primary btn-sm">Add Checklist</button>
                </form>
                <div class="stack-sm">
                    ${checklists.map(cl => `
                        <div class="card-panel" style="margin:0;">
                            <strong>${esc(cl.title)}</strong>
                            <div class="stack-sm" style="margin:0.5rem 0;">
                                ${(cl.items || []).map(it => `
                                    <label class="checkbox-inline">
                                        <input type="checkbox" class="cl-item-toggle" data-cl="${cl.id}" data-id="${it.id}" ${it.completed ? 'checked' : ''}> ${esc(it.content)}
                                    </label>
                                `).join('')}
                            </div>
                            <form class="toolbar-group frm-cl-item" data-cl="${cl.id}">
                                <input type="text" required placeholder="Add item..." style="flex:1;">
                                <button type="submit" class="btn btn-secondary btn-sm">Add Item</button>
                            </form>
                        </div>
                    `).join('') || '<div class="muted-text">No checklists yet.</div>'}
                </div>
            `;
            document.getElementById('td-frm-chklist').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('POST', `/api/v1/tasks/${task.id}/checklists`, { title: document.getElementById('cl-title').value.trim() });
                    renderTabContent();
                } catch (err) { toast(err.message, 'error'); }
            };
            box.querySelectorAll('.frm-cl-item').forEach(frm => {
                frm.onsubmit = async (e) => {
                    e.preventDefault();
                    const content = frm.querySelector('input').value.trim();
                    try {
                        await api.request('POST', `/api/v1/tasks/${task.id}/checklists/${frm.dataset.cl}/items`, { content });
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
            box.querySelectorAll('.cl-item-toggle').forEach(chk => {
                chk.onchange = async () => {
                    try {
                        await api.request('POST', `/api/v1/tasks/${task.id}/checklists/${chk.dataset.cl}/items/${chk.dataset.id}/toggle`);
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (activeTab === 'comments') {
            const comments = await api.request('GET', `/api/v1/tasks/${task.id}/comments`);
            box.innerHTML = `
                <form id="td-frm-comment" class="stack-sm">
                    <input type="hidden" id="cm-parent-id" value="">
                    <div id="cm-reply-banner" class="muted-text hidden"></div>
                    <textarea id="cm-body" required placeholder="Write a comment (supports @username mentions)..."></textarea>
                    <button type="submit" class="btn btn-primary btn-sm">Post Comment</button>
                </form>
                <div class="stack-sm">
                    ${comments.map(c => `
                        <div class="card-panel" style="margin:0;${c.parentCommentId ? 'margin-left:1.5rem;' : ''}">
                            <div class="row-between">
                                <span><strong>@${esc(c.authorUsername)}</strong> ${c.edited ? '<span class="muted-text">(edited)</span>' : ''}</span>
                                <div class="inline-actions">
                                    <button class="btn-xs cm-reply" data-id="${c.id}" data-user="${esc(c.authorUsername)}">Reply</button>
                                    <button class="btn-xs cm-edit" data-id="${c.id}" data-ver="${c.version}" data-body="${esc(c.body)}">Edit</button>
                                    <button class="btn-xs cm-del" data-id="${c.id}">Delete</button>
                                </div>
                            </div>
                            <div style="margin-top:0.35rem;">${c.deleted ? '<em class="muted-text">[deleted]</em>' : esc(c.body)}</div>
                        </div>
                    `).join('') || '<div class="muted-text">No comments yet.</div>'}
                </div>
            `;
            document.getElementById('td-frm-comment').onsubmit = async (e) => {
                e.preventDefault();
                const parentCommentId = document.getElementById('cm-parent-id').value ? Number(document.getElementById('cm-parent-id').value) : null;
                const payload = { parentCommentId, body: document.getElementById('cm-body').value.trim() };
                try {
                    await api.request('POST', `/api/v1/tasks/${task.id}/comments`, payload);
                    renderTabContent();
                } catch (err) {
                    if (err.status === 0) {
                        api.enqueueOffline('ADD_COMMENT', task.id, null, payload);
                        refreshSyncBadge();
                        toast('Offline — queued comment for sync');
                    } else { toast(err.message, 'error'); }
                }
            };
            box.querySelectorAll('.cm-reply').forEach(b => {
                b.onclick = () => {
                    document.getElementById('cm-parent-id').value = b.dataset.id;
                    const banner = document.getElementById('cm-reply-banner');
                    banner.textContent = `Replying to @${b.dataset.user} (#${b.dataset.id})`;
                    banner.classList.remove('hidden');
                };
            });
            box.querySelectorAll('.cm-edit').forEach(b => {
                b.onclick = async () => {
                    const next = prompt('Edit comment:', b.dataset.body);
                    if (!next?.trim()) return;
                    try {
                        await api.request('PUT', `/api/v1/comments/${b.dataset.id}`, { body: next.trim(), version: Number(b.dataset.ver) });
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
            box.querySelectorAll('.cm-del').forEach(b => {
                b.onclick = async () => {
                    try {
                        await api.request('DELETE', `/api/v1/comments/${b.dataset.id}`);
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (activeTab === 'deps') {
            const deps = await api.request('GET', `/api/v1/tasks/${task.id}/dependencies`);
            box.innerHTML = `
                <form id="td-frm-dep" class="toolbar-group">
                    <input type="number" id="dep-pred-id" required placeholder="Predecessor Task ID" style="width:180px;">
                    <select id="dep-type" style="width:auto;">
                        <option>FINISH_TO_START</option><option>START_TO_START</option><option>FINISH_TO_FINISH</option><option>START_TO_FINISH</option>
                    </select>
                    <button type="submit" class="btn btn-primary btn-sm">Add Predecessor</button>
                </form>
                <div class="stack-sm">
                    ${deps.map(d => `
                        <div class="card-panel row-between" style="margin:0;">
                            <span><strong>${esc(d.predecessorTaskKey)}</strong> (${esc(d.dependencyType)}) -&gt; <strong>${esc(d.successorTaskKey)}</strong>
                                ${d.currentlyBlocking ? '<span class="badge badge-blocked">BLOCKING</span>' : ''}
                                ${d.overrideReason ? `<span class="muted-text">[Override: ${esc(d.overrideReason)}]</span>` : ''}
                            </span>
                            <div class="inline-actions">
                                <button class="btn-xs dep-ovr" data-id="${d.id}">Override</button>
                                <button class="btn-xs dep-del" data-id="${d.id}">Remove</button>
                            </div>
                        </div>
                    `).join('') || '<div class="muted-text">No dependencies configured.</div>'}
                </div>
            `;
            document.getElementById('td-frm-dep').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('POST', '/api/v1/dependencies', {
                        predecessorTaskId: Number(document.getElementById('dep-pred-id').value),
                        successorTaskId: task.id,
                        dependencyType: document.getElementById('dep-type').value,
                    });
                    task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                    refreshView();
                    renderTabContent();
                } catch (err) { toast(err.message, 'error'); }
            };
            box.querySelectorAll('.dep-ovr').forEach(b => {
                b.onclick = async () => {
                    const reason = prompt('Manager override reason:');
                    if (!reason?.trim()) return;
                    try {
                        await api.request('POST', `/api/v1/dependencies/${b.dataset.id}/override`, { reason: reason.trim() });
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
            box.querySelectorAll('.dep-del').forEach(b => {
                b.onclick = async () => {
                    try {
                        await api.request('DELETE', `/api/v1/dependencies/${b.dataset.id}`);
                        task = await api.request('GET', `/api/v1/tasks/${task.id}`);
                        refreshView();
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (activeTab === 'attachments') {
            const atts = await api.request('GET', `/api/v1/tasks/${task.id}/attachments`);
            box.innerHTML = `
                <form id="td-frm-att" class="toolbar-group">
                    <input type="file" id="att-file" required style="width:auto;">
                    <button type="submit" class="btn btn-primary btn-sm">Upload Attachment</button>
                </form>
                <div class="stack-sm">
                    ${atts.map(a => `
                        <div class="card-panel row-between" style="margin:0;">
                            <span><strong>${esc(a.originalFilename)}</strong> (${a.sizeBytes} bytes, @${esc(a.uploadedByUsername)})</span>
                            <div class="inline-actions">
                                <button class="btn-xs att-dl" data-id="${a.id}" data-name="${esc(a.originalFilename)}">Download</button>
                                <button class="btn-xs att-del" data-id="${a.id}">Delete</button>
                            </div>
                        </div>
                    `).join('') || '<div class="muted-text">No attachments uploaded.</div>'}
                </div>
            `;
            document.getElementById('td-frm-att').onsubmit = async (e) => {
                e.preventDefault();
                const file = document.getElementById('att-file').files?.[0];
                if (!file) return;
                const fd = new FormData();
                fd.append('file', file);
                try {
                    await api.request('POST', `/api/v1/tasks/${task.id}/attachments`, fd);
                    toast('Attachment uploaded', 'success');
                    renderTabContent();
                } catch (err) { toast(err.message, 'error'); }
            };
            box.querySelectorAll('.att-dl').forEach(b => {
                b.onclick = async () => {
                    try {
                        const blob = await api.downloadBlob(`/api/v1/attachments/${b.dataset.id}/download`);
                        const url = URL.createObjectURL(blob);
                        const a = document.createElement('a');
                        a.href = url; a.download = b.dataset.name;
                        document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
            box.querySelectorAll('.att-del').forEach(b => {
                b.onclick = async () => {
                    try {
                        await api.request('DELETE', `/api/v1/attachments/${b.dataset.id}`);
                        renderTabContent();
                    } catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (activeTab === 'time') {
            const entries = await api.request('GET', `/api/v1/tasks/${task.id}/time-entries`);
            box.innerHTML = `
                <div class="toolbar-row">
                    <div class="toolbar-group">
                        <button class="btn btn-primary btn-sm" id="tm-start">Start Timer</button>
                        <button class="btn btn-secondary btn-sm" id="tm-stop">Stop Timer</button>
                    </div>
                    <form id="tm-frm-manual" class="toolbar-group">
                        <input type="number" id="tm-mins" value="30" min="1" style="width:80px;">
                        <input type="text" id="tm-note" placeholder="Work note..." style="width:180px;">
                        <button type="submit" class="btn btn-secondary btn-sm">Log Manual</button>
                    </form>
                </div>
                <div class="stack-sm">
                    ${entries.map(e => `
                        <div class="card-panel row-between" style="margin:0;">
                            <span><strong>@${esc(e.username)}</strong> | ${esc(e.entryType)} | ${e.durationMinutes} min ${e.running ? '<strong>[RUNNING]</strong>' : ''}</span>
                            <span class="muted-text">${esc(e.note || e.startedAt)}</span>
                        </div>
                    `).join('') || '<div class="muted-text">No time logged yet.</div>'}
                </div>
            `;
            document.getElementById('tm-start').onclick = async () => {
                try { await api.request('POST', `/api/v1/tasks/${task.id}/timer/start`); renderTabContent(); } catch (err) { toast(err.message, 'error'); }
            };
            document.getElementById('tm-stop').onclick = async () => {
                try { await api.request('POST', `/api/v1/tasks/${task.id}/timer/stop`); refreshView(); renderTabContent(); } catch (err) { toast(err.message, 'error'); }
            };
            document.getElementById('tm-frm-manual').onsubmit = async (e) => {
                e.preventDefault();
                const payload = {
                    startedAt: new Date().toISOString(),
                    durationMinutes: Number(document.getElementById('tm-mins').value),
                    note: document.getElementById('tm-note').value.trim() || null,
                };
                try {
                    await api.request('POST', `/api/v1/tasks/${task.id}/time-entries`, payload);
                    refreshView();
                    renderTabContent();
                } catch (err) {
                    if (err.status === 0) {
                        api.enqueueOffline('LOG_TIME', task.id, null, payload);
                        refreshSyncBadge();
                        toast('Offline — queued manual time log');
                    } else { toast(err.message, 'error'); }
                }
            };
        }
    };

    await renderModal();
}

export async function openNotificationsModal(ctx) {
    const { api, openModal, toast, refreshUnread } = ctx;
    let tab = 'inbox';
    let unreadOnly = false;

    const render = async () => {
        openModal('Notifications', `
            <div class="modal-tabs">
                <button class="view-tab ${tab === 'inbox' ? 'active' : ''}" id="ntf-t-inbox">Inbox</button>
                <button class="view-tab ${tab === 'prefs' ? 'active' : ''}" id="ntf-t-prefs">Delivery Preferences</button>
            </div>
            <div id="ntf-body"></div>
        `);
        document.getElementById('ntf-t-inbox').onclick = () => { tab = 'inbox'; render(); };
        document.getElementById('ntf-t-prefs').onclick = () => { tab = 'prefs'; render(); };
        const body = document.getElementById('ntf-body');

        if (tab === 'inbox') {
            const list = await api.request('GET', `/api/v1/notifications?unreadOnly=${unreadOnly}&page=0&size=50`);
            body.innerHTML = `
                <div class="toolbar-row">
                    <label class="checkbox-inline"><input type="checkbox" id="ntf-unread" ${unreadOnly ? 'checked' : ''}> Unread only</label>
                    <button class="btn btn-secondary btn-sm" id="ntf-read-all">Mark All Read</button>
                </div>
                <div class="stack-sm">
                    ${list.map(n => `
                        <div class="card-panel row-between" style="margin:0;">
                            <div>
                                <div><strong>${n.read ? '[READ]' : '[UNREAD]'} ${esc(n.title)}</strong> <span class="muted-text">(${esc(n.type)})</span></div>
                                <div class="muted-text">${esc(n.message)}</div>
                            </div>
                            ${n.read ? '' : `<button class="btn btn-ghost btn-sm ntf-mark" data-id="${n.id}">Mark Read</button>`}
                        </div>
                    `).join('') || '<div class="muted-text">Inbox is empty.</div>'}
                </div>
            `;
            document.getElementById('ntf-unread').onchange = (e) => { unreadOnly = e.target.checked; render(); };
            document.getElementById('ntf-read-all').onclick = async () => {
                await api.request('POST', '/api/v1/notifications/read-all');
                refreshUnread();
                render();
            };
            body.querySelectorAll('.ntf-mark').forEach(b => {
                b.onclick = async () => {
                    await api.request('POST', `/api/v1/notifications/${b.dataset.id}/read`);
                    refreshUnread();
                    render();
                };
            });
        } else {
            const prefs = await api.request('GET', '/api/v1/notifications/preferences');
            body.innerHTML = `
                <form id="frm-ntf-prefs" class="stack-sm">
                    <label class="checkbox-inline"><input type="checkbox" id="np-assign" ${prefs.onAssign ? 'checked' : ''}> Task assignments</label>
                    <label class="checkbox-inline"><input type="checkbox" id="np-comment" ${prefs.onComment ? 'checked' : ''}> New comments &amp; replies</label>
                    <label class="checkbox-inline"><input type="checkbox" id="np-mention" ${prefs.onMention ? 'checked' : ''}> @Mentions</label>
                    <label class="checkbox-inline"><input type="checkbox" id="np-deadline" ${prefs.onDeadline ? 'checked' : ''}> Approaching deadlines</label>
                    <label class="checkbox-inline"><input type="checkbox" id="np-overdue" ${prefs.onOverdue ? 'checked' : ''}> Overdue tasks</label>
                    <button type="submit" class="btn btn-primary btn-sm" style="width:fit-content;">Save Preferences</button>
                </form>
            `;
            document.getElementById('frm-ntf-prefs').onsubmit = async (e) => {
                e.preventDefault();
                await api.request('PUT', '/api/v1/notifications/preferences', {
                    onAssign: document.getElementById('np-assign').checked,
                    onComment: document.getElementById('np-comment').checked,
                    onMention: document.getElementById('np-mention').checked,
                    onDeadline: document.getElementById('np-deadline').checked,
                    onOverdue: document.getElementById('np-overdue').checked,
                });
                toast('Saved notification preferences', 'success');
            };
        }
    };
    await render();
}

export async function openAccountModal(ctx) {
    const { api, openModal, toast, updateSessionUser } = ctx;
    const user = await api.request('GET', '/api/v1/users/me');
    openModal('Account & Profile Settings', `
        <form id="frm-prof" class="stack-sm">
            <div class="grid-2">
                <label>Full Name <input type="text" id="pr-name" required value="${esc(user.fullName)}"></label>
                <label>Username <input type="text" value="${esc(user.username)}" disabled></label>
            </div>
            <button type="submit" class="btn btn-primary btn-sm" style="width:fit-content;">Update Profile</button>
        </form>
        <form id="frm-avatar" class="toolbar-group">
            <input type="file" id="pr-avatar" accept="image/*" required style="width:auto;">
            <button type="submit" class="btn btn-secondary btn-sm">Upload Avatar</button>
        </form>
        <form id="frm-pw" class="stack-sm">
            <h4>Change Password</h4>
            <div class="grid-2">
                <label>Current Password <input type="password" id="pw-cur" required></label>
                <label>New Password <input type="password" id="pw-new" required></label>
            </div>
            <button type="submit" class="btn btn-secondary btn-sm" style="width:fit-content;">Change Password</button>
        </form>
    `);
    document.getElementById('frm-prof').onsubmit = async (e) => {
        e.preventDefault();
        try {
            const updated = await api.request('PUT', '/api/v1/users/me', {
                fullName: document.getElementById('pr-name').value.trim(), version: user.version,
            });
            updateSessionUser(updated);
            toast('Profile updated', 'success');
        } catch (err) { toast(err.message, 'error'); }
    };
    document.getElementById('frm-avatar').onsubmit = async (e) => {
        e.preventDefault();
        const file = document.getElementById('pr-avatar').files?.[0];
        if (!file) return;
        const fd = new FormData();
        fd.append('file', file);
        try {
            const updated = await api.request('POST', '/api/v1/users/me/avatar', fd);
            updateSessionUser(updated);
            toast('Avatar uploaded', 'success');
        } catch (err) { toast(err.message, 'error'); }
    };
    document.getElementById('frm-pw').onsubmit = async (e) => {
        e.preventDefault();
        try {
            await api.request('PUT', '/api/v1/users/me/password', {
                currentPassword: document.getElementById('pw-cur').value,
                newPassword: document.getElementById('pw-new').value,
            });
            document.getElementById('frm-pw').reset();
            toast('Password changed', 'success');
        } catch (err) { toast(err.message, 'error'); }
    };
}

export async function openProjectSettingsModal(ctx, project) {
    const { api, openModal, toast, reloadProjects } = ctx;
    let tab = 'general';
    const render = async () => {
        openModal(`[${project.projectKey}] Project Settings`, `
            <div class="row-between">
                <div class="modal-tabs" style="border:none;padding:0;">
                    <button class="view-tab ${tab === 'general' ? 'active' : ''}" id="ps-t-gen">General</button>
                    <button class="view-tab ${tab === 'members' ? 'active' : ''}" id="ps-t-mem">Members</button>
                    <button class="view-tab ${tab === 'activity' ? 'active' : ''}" id="ps-t-act">Activity Log</button>
                </div>
                <button class="btn btn-secondary btn-sm" id="ps-export-json">Export JSON Backup</button>
            </div>
            <div id="ps-body"></div>
        `);
        document.getElementById('ps-t-gen').onclick = () => { tab = 'general'; render(); };
        document.getElementById('ps-t-mem').onclick = () => { tab = 'members'; render(); };
        document.getElementById('ps-t-act').onclick = () => { tab = 'activity'; render(); };
        document.getElementById('ps-export-json').onclick = async () => {
            try {
                const blob = await api.downloadBlob(`/api/v1/projects/${project.id}/export/json`);
                const url = URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url; a.download = `${project.projectKey.toLowerCase()}-backup.json`;
                document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
                toast('Exported project JSON backup', 'success');
            } catch (err) { toast(err.message, 'error'); }
        };
        const body = document.getElementById('ps-body');
        if (tab === 'general') {
            body.innerHTML = `
                <form id="frm-ps-gen" class="stack-sm">
                    <div class="grid-2">
                        <label>Name <input type="text" id="ps-name" required value="${esc(project.name)}"></label>
                        <label>Goal <input type="text" id="ps-goal" value="${esc(project.goal || '')}"></label>
                        <label>Start Date <input type="date" id="ps-start" value="${esc(project.startDate || '')}"></label>
                        <label>Due Date <input type="date" id="ps-due" value="${esc(project.dueDate || '')}"></label>
                        <label>Progress % <input type="number" step="1" min="0" max="100" id="ps-prog" value="${esc(project.progressPercent ?? 0)}"></label>
                        <label class="checkbox-inline" style="align-self:end;"><input type="checkbox" id="ps-tpl" ${project.template ? 'checked' : ''}> Project Template</label>
                    </div>
                    <label>Description <textarea id="ps-desc">${esc(project.description || '')}</textarea></label>
                    <button type="submit" class="btn btn-primary btn-sm" style="width:fit-content;">Save Project</button>
                </form>
            `;
            document.getElementById('frm-ps-gen').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    project = await api.request('PUT', `/api/v1/projects/${project.id}`, {
                        name: document.getElementById('ps-name').value.trim(),
                        description: document.getElementById('ps-desc').value,
                        goal: document.getElementById('ps-goal').value,
                        startDate: document.getElementById('ps-start').value || null,
                        dueDate: document.getElementById('ps-due').value || null,
                        progressPercent: Number(document.getElementById('ps-prog').value || 0),
                        template: document.getElementById('ps-tpl').checked,
                        version: project.version,
                    });
                    toast('Saved project settings', 'success');
                    reloadProjects();
                } catch (err) { toast(err.message, 'error'); }
            };
        } else if (tab === 'members') {
            const members = await api.request('GET', `/api/v1/projects/${project.id}/members`);
            body.innerHTML = `
                <form id="frm-ps-mem" class="toolbar-group">
                    <input type="number" id="pm-uid" required placeholder="User ID" style="width:110px;">
                    <select id="pm-role" style="width:auto;">
                        <option>DEVELOPER</option><option>TEAM_LEADER</option><option>PROJECT_MANAGER</option><option>VIEWER</option>
                    </select>
                    <button type="submit" class="btn btn-primary btn-sm">Assign Role</button>
                </form>
                <table class="data-table">
                    <thead><tr><th>ID</th><th>User</th><th>Role</th><th></th></tr></thead>
                    <tbody>
                        ${members.map(m => `
                            <tr>
                                <td>${m.userId}</td>
                                <td>${esc(m.fullName)} (@${esc(m.username)})</td>
                                <td>${esc(m.role)}</td>
                                <td><button class="btn-xs pm-rem" data-uid="${m.userId}">Remove</button></td>
                            </tr>
                        `).join('')}
                    </tbody>
                </table>
            `;
            document.getElementById('frm-ps-mem').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('PUT', `/api/v1/projects/${project.id}/members`, {
                        userId: Number(document.getElementById('pm-uid').value),
                        role: document.getElementById('pm-role').value,
                    });
                    render();
                } catch (err) { toast(err.message, 'error'); }
            };
            body.querySelectorAll('.pm-rem').forEach(b => {
                b.onclick = async () => {
                    try { await api.request('DELETE', `/api/v1/projects/${project.id}/members/${b.dataset.uid}`); render(); }
                    catch (err) { toast(err.message, 'error'); }
                };
            });
        } else {
            const logs = await api.request('GET', `/api/v1/projects/${project.id}/activity?page=0&size=50`);
            body.innerHTML = `
                <div class="stack-sm">
                    ${logs.map(l => `<div class="card-panel" style="margin:0;padding:0.5rem 0.75rem;"><strong>${esc(l.action)}</strong> on ${esc(l.entityType)} #${l.entityId} by @${esc(l.actorUsername)} <span class="muted-text">${esc(l.createdAt)}</span></div>`).join('') || '<div class="muted-text">No activity recorded.</div>'}
                </div>
            `;
        }
    };
    await render();
}

export async function openOrgAdminModal(ctx, org) {
    const { api, openModal, toast } = ctx;
    let tab = 'members';
    const render = async () => {
        openModal(`${org.name} — Organization Admin`, `
            <div class="modal-tabs">
                <button class="view-tab ${tab === 'members' ? 'active' : ''}" id="oa-t-mem">Members</button>
                <button class="view-tab ${tab === 'teams' ? 'active' : ''}" id="oa-t-tm">Teams</button>
                <button class="view-tab ${tab === 'invites' ? 'active' : ''}" id="oa-t-inv">Invitations</button>
                <button class="view-tab ${tab === 'audit' ? 'active' : ''}" id="oa-t-aud">Audit Log</button>
            </div>
            <div id="oa-body"></div>
        `);
        document.getElementById('oa-t-mem').onclick = () => { tab = 'members'; render(); };
        document.getElementById('oa-t-tm').onclick = () => { tab = 'teams'; render(); };
        document.getElementById('oa-t-inv').onclick = () => { tab = 'invites'; render(); };
        document.getElementById('oa-t-aud').onclick = () => { tab = 'audit'; render(); };
        const body = document.getElementById('oa-body');

        if (tab === 'members') {
            const members = await api.request('GET', `/api/v1/organizations/${org.id}/members`);
            body.innerHTML = `
                <form id="frm-oa-mem" class="toolbar-group">
                    <input type="number" id="oa-uid" required placeholder="User ID" style="width:110px;">
                    <select id="oa-role" style="width:auto;">
                        <option>DEVELOPER</option><option>TEAM_LEADER</option><option>PROJECT_MANAGER</option><option>ORG_ADMIN</option><option>VIEWER</option>
                    </select>
                    <button type="submit" class="btn btn-primary btn-sm">Assign Role</button>
                </form>
                <table class="data-table">
                    <thead><tr><th>ID</th><th>User</th><th>Role</th><th></th></tr></thead>
                    <tbody>
                        ${members.map(m => `<tr><td>${m.userId}</td><td>${esc(m.fullName)} (@${esc(m.username)})</td><td>${esc(m.role)}</td><td><button class="btn-xs oa-rem" data-uid="${m.userId}">Remove</button></td></tr>`).join('')}
                    </tbody>
                </table>
            `;
            document.getElementById('frm-oa-mem').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('PUT', `/api/v1/organizations/${org.id}/members`, {
                        userId: Number(document.getElementById('oa-uid').value), role: document.getElementById('oa-role').value,
                    });
                    render();
                } catch (err) { toast(err.message, 'error'); }
            };
            body.querySelectorAll('.oa-rem').forEach(b => {
                b.onclick = async () => {
                    try { await api.request('DELETE', `/api/v1/organizations/${org.id}/members/${b.dataset.uid}`); render(); }
                    catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (tab === 'teams') {
            const teams = await api.request('GET', `/api/v1/organizations/${org.id}/teams`);
            body.innerHTML = `
                <form id="frm-oa-tm" class="toolbar-group">
                    <input type="text" id="tm-name" required placeholder="Team Name">
                    <button type="submit" class="btn btn-primary btn-sm">Create Team</button>
                </form>
                <div class="stack-sm">
                    ${teams.map(t => `
                        <div class="card-panel row-between" style="margin:0;">
                            <span><strong>${esc(t.name)}</strong> (${(t.members || []).length} members)</span>
                            <button class="btn btn-secondary btn-sm tm-add-mem" data-id="${t.id}">+ Member</button>
                        </div>
                    `).join('') || '<div class="muted-text">No teams yet.</div>'}
                </div>
            `;
            document.getElementById('frm-oa-tm').onsubmit = async (e) => {
                e.preventDefault();
                try { await api.request('POST', `/api/v1/organizations/${org.id}/teams`, { name: document.getElementById('tm-name').value.trim() }); render(); }
                catch (err) { toast(err.message, 'error'); }
            };
            body.querySelectorAll('.tm-add-mem').forEach(b => {
                b.onclick = async () => {
                    const uid = prompt('User ID to add:');
                    if (!uid) return;
                    try { await api.request('POST', `/api/v1/organizations/${org.id}/teams/${b.dataset.id}/members/${Number(uid)}`); render(); }
                    catch (err) { toast(err.message, 'error'); }
                };
            });
        } else if (tab === 'invites') {
            const invs = await api.request('GET', `/api/v1/organizations/${org.id}/invitations`);
            body.innerHTML = `
                <form id="frm-oa-inv" class="toolbar-group">
                    <input type="email" id="inv-email" required placeholder="colleague@company.com">
                    <select id="inv-role" style="width:auto;"><option>DEVELOPER</option><option>TEAM_LEADER</option><option>PROJECT_MANAGER</option><option>VIEWER</option></select>
                    <button type="submit" class="btn btn-primary btn-sm">Send Invite</button>
                </form>
                <div id="inv-token-msg" class="info-banner hidden"></div>
                <div class="stack-sm">
                    ${invs.map(i => `
                        <div class="card-panel row-between" style="margin:0;">
                            <span><strong>${esc(i.email)}</strong> (${esc(i.role)}) — ${esc(i.status)}</span>
                            <button class="btn-xs inv-del" data-id="${i.id}">Revoke</button>
                        </div>
                    `).join('') || '<div class="muted-text">No invitations.</div>'}
                </div>
            `;
            document.getElementById('frm-oa-inv').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    const created = await api.request('POST', `/api/v1/organizations/${org.id}/invitations`, {
                        email: document.getElementById('inv-email').value.trim(), role: document.getElementById('inv-role').value,
                    });
                    if (created.devInvitationToken) {
                        const msg = document.getElementById('inv-token-msg');
                        msg.textContent = `Dev Invitation Token: ${created.devInvitationToken}`;
                        msg.classList.remove('hidden');
                    }
                    toast('Invitation sent', 'success');
                    render();
                } catch (err) { toast(err.message, 'error'); }
            };
            body.querySelectorAll('.inv-del').forEach(b => {
                b.onclick = async () => {
                    await api.request('DELETE', `/api/v1/organizations/${org.id}/invitations/${b.dataset.id}`);
                    render();
                };
            });
        } else {
            const logs = await api.request('GET', `/api/v1/organizations/${org.id}/activity?page=0&size=50`);
            body.innerHTML = `<div class="stack-sm">${logs.map(l => `<div class="card-panel" style="margin:0;"><strong>${esc(l.action)}</strong> ${esc(l.entityType)} #${l.entityId} by @${esc(l.actorUsername)} <span class="muted-text">${esc(l.createdAt)}</span></div>`).join('') || '<div class="muted-text">No audit events.</div>'}</div>`;
        }
    };
    await render();
}

export async function openWorkspaceModal(ctx, ws, orgId) {
    const { api, openModal, closeModal, toast, reloadWorkspaces } = ctx;
    const members = await api.request('GET', `/api/v1/workspaces/${ws.id}/members`);
    openModal(`${ws.name} — Workspace Settings`, `
        <form id="frm-ws-gen" class="stack-sm">
            <label>Workspace Name <input type="text" id="ws-name" required value="${esc(ws.name)}"></label>
            <label>Description <textarea id="ws-desc">${esc(ws.description || '')}</textarea></label>
            <div class="inline-actions">
                <button type="submit" class="btn btn-primary btn-sm">Save Workspace</button>
                <button type="button" class="btn btn-danger-outline btn-sm" id="ws-arch">${ws.archived ? 'Restore Workspace' : 'Archive Workspace'}</button>
            </div>
        </form>
        <h4>Workspace Members</h4>
        <table class="data-table">
            <thead><tr><th>ID</th><th>User</th><th>Role</th></tr></thead>
            <tbody>${members.map(m => `<tr><td>${m.userId}</td><td>${esc(m.fullName)} (@${esc(m.username)})</td><td>${esc(m.role)}</td></tr>`).join('')}</tbody>
        </table>
    `);
    document.getElementById('frm-ws-gen').onsubmit = async (e) => {
        e.preventDefault();
        try {
            await api.request('PUT', `/api/v1/workspaces/${ws.id}`, {
                name: document.getElementById('ws-name').value.trim(),
                description: document.getElementById('ws-desc').value,
                version: ws.version,
            });
            toast('Workspace saved', 'success');
            closeModal();
            reloadWorkspaces(orgId, ws.id);
        } catch (err) { toast(err.message, 'error'); }
    };
    document.getElementById('ws-arch').onclick = async () => {
        try {
            await api.request('POST', `/api/v1/workspaces/${ws.id}/${ws.archived ? 'restore' : 'archive'}`);
            toast('Workspace lifecycle updated', 'success');
            closeModal();
            reloadWorkspaces(orgId, null);
        } catch (err) { toast(err.message, 'error'); }
    };
}

export async function openLabelsModal(ctx, project) {
    const { api, openModal, toast } = ctx;
    const render = async () => {
        const labels = await api.request('GET', `/api/v1/projects/${project.id}/labels`);
        openModal(`[${project.projectKey}] Labels`, `
            <form id="frm-lbl" class="toolbar-group">
                <input type="text" id="lbl-name" required placeholder="Label name (e.g. backend)">
                <input type="text" id="lbl-hex" value="#3B82F6" style="width:100px;">
                <button type="submit" class="btn btn-primary btn-sm">Create Label</button>
            </form>
            <div class="stack-sm">
                ${labels.map(l => `
                    <div class="card-panel row-between" style="margin:0;">
                        <span class="label-chip" style="background:${esc(l.colorHex)}">${esc(l.name)}</span>
                        <button class="btn-xs lbl-del" data-id="${l.id}">Delete</button>
                    </div>
                `).join('') || '<div class="muted-text">No project labels yet.</div>'}
            </div>
        `);
        document.getElementById('frm-lbl').onsubmit = async (e) => {
            e.preventDefault();
            try {
                await api.request('POST', `/api/v1/projects/${project.id}/labels`, {
                    name: document.getElementById('lbl-name').value.trim(),
                    colorHex: document.getElementById('lbl-hex').value.trim(),
                });
                render();
            } catch (err) { toast(err.message, 'error'); }
        };
        document.querySelectorAll('.lbl-del').forEach(b => {
            b.onclick = async () => {
                await api.request('DELETE', `/api/v1/projects/${project.id}/labels/${b.dataset.id}`);
                render();
            };
        });
    };
    await render();
}

export async function openWorkflowsModal(ctx, project) {
    const { api, openModal, toast, refreshView } = ctx;
    let selectedWfId = null;
    const render = async () => {
        const workflows = await api.request('GET', `/api/v1/projects/${project.id}/workflows`);
        const wf = workflows.find(w => w.id === selectedWfId) || workflows[0] || null;
        selectedWfId = wf?.id || null;
        openModal(`[${project.projectKey}] Workflow Builder`, `
            <div class="toolbar-row">
                <select id="wf-sel" style="width:auto;min-width:220px;">
                    ${workflows.map(w => `<option value="${w.id}" ${w.id === selectedWfId ? 'selected' : ''}>${esc(w.name)} (${w.statuses.length} statuses)</option>`).join('') || '<option value="">No workflows</option>'}
                </select>
                <div class="inline-actions">
                    <button class="btn btn-secondary btn-sm" id="wf-new">+ Custom Workflow</button>
                    <button class="btn btn-primary btn-sm" id="wf-default">+ Default 6-Stage</button>
                </div>
            </div>
            ${wf ? `
                <div class="grid-2">
                    <div class="card-panel" style="margin:0;">
                        <h4>Statuses</h4>
                        <div class="stack-sm" style="margin-bottom:0.65rem;">
                            ${wf.statuses.map(s => `<div class="row-between"><span><strong>${esc(s.code)}</strong> — ${esc(s.name)} (${esc(s.category)})</span><button class="btn-xs wf-del-st" data-id="${s.id}">Del</button></div>`).join('')}
                        </div>
                        <form id="frm-wf-st" class="stack-sm">
                            <div class="grid-2">
                                <input type="text" id="st-code" required placeholder="CODE (e.g. QA)">
                                <input type="text" id="st-name" required placeholder="Name (e.g. QA Review)">
                                <select id="st-cat"><option>TODO</option><option>IN_PROGRESS</option><option>DONE</option></select>
                                <input type="text" id="st-col" value="#3B82F6">
                            </div>
                            <label class="checkbox-inline"><input type="checkbox" id="st-term"> Terminal Status</label>
                            <button type="submit" class="btn btn-secondary btn-sm">Add Status</button>
                        </form>
                    </div>
                    <div class="card-panel" style="margin:0;">
                        <h4>Allowed Transitions</h4>
                        <div class="stack-sm" style="margin-bottom:0.65rem;">
                            ${wf.transitions.map(t => `<div class="row-between"><span>${esc(t.fromStatusCode)} -&gt; ${esc(t.toStatusCode)} ${t.requiresApproval ? '[APPROVAL]' : ''} ${t.conditionExpr ? `[${esc(t.conditionExpr)}]` : ''}</span><button class="btn-xs wf-del-tr" data-id="${t.id}">Del</button></div>`).join('')}
                        </div>
                        <form id="frm-wf-tr" class="stack-sm">
                            <div class="grid-2">
                                <select id="tr-from">${wf.statuses.map(s => `<option value="${s.id}">${esc(s.code)}</option>`).join('')}</select>
                                <select id="tr-to">${wf.statuses.map(s => `<option value="${s.id}">${esc(s.code)}</option>`).join('')}</select>
                            </div>
                            <div class="toolbar-group">
                                <label class="checkbox-inline"><input type="checkbox" id="tr-appr"> Requires Approval</label>
                                <label class="checkbox-inline"><input type="checkbox" id="tr-c1"> Require Assignee</label>
                                <label class="checkbox-inline"><input type="checkbox" id="tr-c2"> Require Due Date</label>
                                <label class="checkbox-inline"><input type="checkbox" id="tr-c3"> Require Description</label>
                            </div>
                            <button type="submit" class="btn btn-secondary btn-sm">Add Transition</button>
                        </form>
                    </div>
                </div>
            ` : '<div class="muted-text">Create a workflow to configure statuses and transition gates.</div>'}
        `);
        document.getElementById('wf-sel').onchange = (e) => { selectedWfId = Number(e.target.value); render(); };
        document.getElementById('wf-default').onclick = async () => {
            const c = await api.request('POST', `/api/v1/projects/${project.id}/workflows/default`);
            selectedWfId = c.id;
            render();
        };
        document.getElementById('wf-new').onclick = async () => {
            const name = prompt('Workflow Name:');
            if (!name?.trim()) return;
            const c = await api.request('POST', `/api/v1/projects/${project.id}/workflows`, { name: name.trim(), template: false });
            selectedWfId = c.id;
            render();
        };
        if (wf) {
            document.getElementById('frm-wf-st').onsubmit = async (e) => {
                e.preventDefault();
                try {
                    await api.request('POST', `/api/v1/workflows/${wf.id}/statuses`, {
                        code: document.getElementById('st-code').value.trim().toUpperCase(),
                        name: document.getElementById('st-name').value.trim(),
                        category: document.getElementById('st-cat').value,
                        colorHex: document.getElementById('st-col').value.trim(),
                        sortOrder: wf.statuses.length,
                        terminal: document.getElementById('st-term').checked,
                    });
                    refreshView();
                    render();
                } catch (err) { toast(err.message, 'error'); }
            };
            document.getElementById('frm-wf-tr').onsubmit = async (e) => {
                e.preventDefault();
                const conds = [];
                if (document.getElementById('tr-c1').checked) conds.push('REQUIRE_ASSIGNEE');
                if (document.getElementById('tr-c2').checked) conds.push('REQUIRE_DUE_DATE');
                if (document.getElementById('tr-c3').checked) conds.push('REQUIRE_DESCRIPTION');
                try {
                    await api.request('POST', `/api/v1/workflows/${wf.id}/transitions`, {
                        fromStatusId: Number(document.getElementById('tr-from').value),
                        toStatusId: Number(document.getElementById('tr-to').value),
                        requiresApproval: document.getElementById('tr-appr').checked,
                        conditionExpr: conds.length ? conds.join(', ') : null,
                    });
                    render();
                } catch (err) { toast(err.message, 'error'); }
            };
            document.querySelectorAll('.wf-del-st').forEach(b => {
                b.onclick = async () => {
                    try { await api.request('DELETE', `/api/v1/workflows/${wf.id}/statuses/${b.dataset.id}`); render(); }
                    catch (err) { toast(err.message, 'error'); }
                };
            });
            document.querySelectorAll('.wf-del-tr').forEach(b => {
                b.onclick = async () => {
                    try { await api.request('DELETE', `/api/v1/workflows/${wf.id}/transitions/${b.dataset.id}`); render(); }
                    catch (err) { toast(err.message, 'error'); }
                };
            });
        }
    };
    await render();
}

export async function openAutomationsModal(ctx, project) {
    const { api, openModal, toast } = ctx;
    let selectedRule = null;
    const render = async () => {
        const rules = await api.request('GET', `/api/v1/projects/${project.id}/automations`);
        const execs = selectedRule ? await api.request('GET', `/api/v1/automations/${selectedRule.id}/executions`).catch(() => []) : [];
        openModal(`[${project.projectKey}] Automation Rules`, `
            <form id="frm-auto" class="card-panel stack-sm" style="margin:0;">
                <div class="grid-2">
                    <label>Preset
                        <select id="au-preset">
                            <option value="0">(Custom JSON)</option>
                            <option value="1">Critical Bug -&gt; Notify Assignees</option>
                            <option value="2">Moved to DONE -&gt; Notify Assignees</option>
                            <option value="3">Code Review -&gt; Escalate to HIGH Priority</option>
                        </select>
                    </label>
                    <label>Trigger
                        <select id="au-trig"><option>TASK_CREATED</option><option>TASK_MOVED</option><option>PRIORITY_CHANGED</option></select>
                    </label>
                    <label>Rule Name <input type="text" id="au-name" required placeholder="Auto-notify critical"></label>
                    <label>Conditions JSON <input type="text" id="au-cond" required value='{"priority":"CRITICAL"}'></label>
                    <label>Actions JSON <input type="text" id="au-act" required value='{"setPriority":"HIGH"}'></label>
                    <label class="checkbox-inline" style="align-self:end;"><input type="checkbox" id="au-en" checked> Enabled</label>
                </div>
                <button type="submit" class="btn btn-primary btn-sm" style="width:fit-content;">Create Rule</button>
            </form>
            <div class="grid-2">
                <div class="card-panel" style="margin:0;">
                    <h4>Configured Rules</h4>
                    <div class="stack-sm">
                        ${rules.map(r => `
                            <div class="row-between">
                                <span class="au-sel" data-id="${r.id}" style="cursor:pointer;"><strong>${r.enabled ? '[ON]' : '[OFF]'}</strong> ${esc(r.name)} (${esc(r.triggerType)})</span>
                                <button class="btn-xs au-tog" data-id="${r.id}" data-en="${!r.enabled}">${r.enabled ? 'Disable' : 'Enable'}</button>
                            </div>
                        `).join('') || '<div class="muted-text">No automation rules yet.</div>'}
                    </div>
                </div>
                <div class="card-panel" style="margin:0;">
                    <h4>Execution History</h4>
                    ${selectedRule ? `<div class="muted-text" style="margin-bottom:0.4rem;">IF ${esc(selectedRule.conditionsJson)} THEN ${esc(selectedRule.actionsJson)}</div>` : ''}
                    <div class="stack-sm">
                        ${execs.map(ex => `<div><strong>${esc(ex.status)}</strong> Task #${ex.taskId} <span class="muted-text">${esc(ex.executedAt)}</span></div>`).join('') || '<div class="muted-text">Click a rule to view executions.</div>'}
                    </div>
                </div>
            </div>
        `);
        document.getElementById('au-preset').onchange = (e) => {
            const p = e.target.value;
            if (p === '1') {
                document.getElementById('au-name').value = 'Notify on Critical Bug';
                document.getElementById('au-trig').value = 'TASK_CREATED';
                document.getElementById('au-cond').value = '{"priority":"CRITICAL","taskType":"BUG"}';
                document.getElementById('au-act').value = '{"notifyMessage":"Critical bug triage required"}';
            } else if (p === '2') {
                document.getElementById('au-name').value = 'Notify on DONE';
                document.getElementById('au-trig').value = 'TASK_MOVED';
                document.getElementById('au-cond').value = '{"statusCode":"DONE"}';
                document.getElementById('au-act').value = '{"notifyMessage":"Task reached DONE"}';
            } else if (p === '3') {
                document.getElementById('au-name').value = 'Escalate Code Review';
                document.getElementById('au-trig').value = 'TASK_MOVED';
                document.getElementById('au-cond').value = '{"statusCode":"CODE_REVIEW"}';
                document.getElementById('au-act').value = '{"setPriority":"HIGH"}';
            }
        };
        document.getElementById('frm-auto').onsubmit = async (e) => {
            e.preventDefault();
            const cond = document.getElementById('au-cond').value.trim();
            const act = document.getElementById('au-act').value.trim();
            try { JSON.parse(cond); JSON.parse(act); } catch (err) { toast(`Invalid JSON: ${err.message}`, 'error'); return; }
            try {
                await api.request('POST', `/api/v1/projects/${project.id}/automations`, {
                    name: document.getElementById('au-name').value.trim(),
                    triggerType: document.getElementById('au-trig').value,
                    triggerConfigJson: '{}',
                    conditionsJson: cond,
                    actionsJson: act,
                    enabled: document.getElementById('au-en').checked,
                });
                toast('Created automation rule', 'success');
                render();
            } catch (err) { toast(err.message, 'error'); }
        };
        document.querySelectorAll('.au-sel').forEach(el => {
            el.onclick = () => { selectedRule = rules.find(r => r.id === Number(el.dataset.id)); render(); };
        });
        document.querySelectorAll('.au-tog').forEach(b => {
            b.onclick = async () => {
                await api.request('POST', `/api/v1/automations/${b.dataset.id}/toggle?enabled=${b.dataset.en}`);
                render();
            };
        });
    };
    await render();
}

export function openSyncQueueModal(ctx) {
    const { api, openModal, toast, refreshView, refreshSyncBadge } = ctx;
    const render = () => {
        const queue = loadQueue();
        openModal('Offline Sync Queue & Conflicts', `
            <div class="toolbar-row">
                <span class="muted-text">${queue.length} queued operation(s)</span>
                <button class="btn btn-primary btn-sm" id="sq-flush">Flush Sync Queue Now</button>
            </div>
            <div class="stack-sm">
                ${queue.map(q => `
                    <div class="card-panel row-between" style="margin:0;">
                        <div>
                            <div><strong>${esc(q.operationType)}</strong> Task #${q.entityId} — <span class="badge">${esc(q.status)}</span></div>
                            ${q.lastError ? `<div class="muted-text">${esc(q.lastError)}</div>` : ''}
                        </div>
                        <div class="inline-actions">
                            <button class="btn-xs sq-retry" data-id="${esc(q.operationId)}">Retry</button>
                            <button class="btn-xs sq-disc" data-id="${esc(q.operationId)}">Discard</button>
                        </div>
                    </div>
                `).join('') || '<div class="muted-text">Offline queue is empty.</div>'}
            </div>
        `);
        document.getElementById('sq-flush').onclick = async () => {
            try {
                const results = await api.flushQueue();
                refreshSyncBadge();
                refreshView();
                toast(`Sync replay processed ${results.length} operation(s)`, 'success');
                render();
            } catch (err) { toast(err.message, 'error'); }
        };
        document.querySelectorAll('.sq-retry').forEach(b => {
            b.onclick = () => {
                const q = loadQueue().map(item => item.operationId === b.dataset.id ? { ...item, status: 'PENDING' } : item);
                saveQueue(q);
                render();
            };
        });
        document.querySelectorAll('.sq-disc').forEach(b => {
            b.onclick = () => {
                saveQueue(loadQueue().filter(item => item.operationId !== b.dataset.id));
                refreshSyncBadge();
                render();
            };
        });
    };
    render();
}
