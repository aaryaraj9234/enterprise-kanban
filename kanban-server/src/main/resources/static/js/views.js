import { loadCache, saveCache } from './api.js';

export function esc(value) {
    return String(value ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function triggerDownload(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
}

export async function renderBoardView(ctx) {
    const { stage, project, api, state, toast, pushUndo, openModal, closeModal, openTaskModal, refreshSyncBadge } = ctx;
    if (!project) {
        stage.innerHTML = '<div class="card-panel muted-text">Select or create a project in the left sidebar to open its Kanban board.</div>';
        return;
    }

    let boards = [];
    try {
        boards = await api.request('GET', `/api/v1/projects/${project.id}/boards?includeArchived=${!!state.showArchivedBoards}`);
        const cache = loadCache();
        cache.boards[project.id] = boards;
        saveCache(cache);
    } catch (err) {
        if (err.status === 0) {
            boards = loadCache().boards[project.id] || [];
            toast('Loaded boards from offline browser cache');
        } else {
            stage.innerHTML = `<div class="form-error">${esc(err.message)}</div>`;
            return;
        }
    }

    let activeBoard = boards.find(b => b.id === state.boardId) || boards[0] || null;
    state.boardId = activeBoard?.id || null;

    let tasks = [];
    if (activeBoard) {
        try {
            tasks = await api.request('GET', `/api/v1/boards/${activeBoard.id}/tasks?includeArchived=false`);
            const cache = loadCache();
            cache.tasks[activeBoard.id] = tasks;
            saveCache(cache);
        } catch (err) {
            if (err.status === 0) {
                tasks = loadCache().tasks[activeBoard.id] || [];
            } else {
                toast(err.message, 'error');
            }
        }
    }

    stage.innerHTML = `
        <div class="toolbar-row">
            <div class="toolbar-group">
                <select id="board-select" style="width:auto;min-width:210px;">
                    ${boards.length ? boards.map(b => `<option value="${b.id}" ${b.id === state.boardId ? 'selected' : ''}>${esc(b.name)}${b.archived ? ' [ARCHIVED]' : (b.template ? ' [TEMPLATE]' : '')}</option>`).join('') : '<option value="">No boards</option>'}
                </select>
                <label class="checkbox-inline"><input type="checkbox" id="chk-archived-boards" ${state.showArchivedBoards ? 'checked' : ''}> Archived</label>
            </div>
            <div class="toolbar-group">
                <button class="btn btn-primary btn-sm" id="btn-new-board">+ Board</button>
                <button class="btn btn-secondary btn-sm" id="btn-add-col" ${activeBoard ? '' : 'disabled'}>+ Column</button>
                <button class="btn btn-ghost btn-sm" id="btn-dup-board" ${activeBoard ? '' : 'disabled'}>Duplicate</button>
                <button class="btn btn-ghost btn-sm" id="btn-arch-board" ${activeBoard ? '' : 'disabled'}>${activeBoard?.archived ? 'Restore Board' : 'Archive Board'}</button>
            </div>
        </div>
        <div id="board-columns-wrap" class="board-columns"></div>
    `;

    stage.querySelector('#board-select').onchange = (e) => {
        state.boardId = Number(e.target.value) || null;
        renderBoardView(ctx);
    };
    stage.querySelector('#chk-archived-boards').onchange = (e) => {
        state.showArchivedBoards = e.target.checked;
        renderBoardView(ctx);
    };

    stage.querySelector('#btn-new-board').onclick = async () => {
        const workflows = await api.request('GET', `/api/v1/projects/${project.id}/workflows`).catch(() => []);
        const templates = boards.filter(b => b.template && !b.archived);
        openModal('New Board', `
            <form id="frm-new-board" class="stack-sm">
                <label>Source Template
                    <select id="nb-template">
                        <option value="">(Blank Board)</option>
                        ${templates.map(t => `<option value="${t.id}">[TEMPLATE] ${esc(t.name)}</option>`).join('')}
                    </select>
                </label>
                <label>Workflow
                    <select id="nb-wf">
                        ${workflows.map(w => `<option value="${w.id}">${esc(w.name)}${w.template ? ' (Template)' : ''}</option>`).join('')}
                    </select>
                </label>
                <label>Board Name <input type="text" id="nb-name" required placeholder="Sprint 1"></label>
                <label class="checkbox-inline"><input type="checkbox" id="nb-mark-tpl"> Mark as board template</label>
                <button type="submit" class="btn btn-primary">Create Board</button>
            </form>
        `);
        document.getElementById('frm-new-board').onsubmit = async (ev) => {
            ev.preventDefault();
            const tplId = document.getElementById('nb-template').value;
            const name = document.getElementById('nb-name').value.trim();
            try {
                const created = tplId
                    ? await api.request('POST', `/api/v1/boards/${tplId}/duplicate`, { name })
                    : await api.request('POST', `/api/v1/projects/${project.id}/boards`, {
                        name,
                        workflowId: Number(document.getElementById('nb-wf').value) || null,
                        template: document.getElementById('nb-mark-tpl').checked,
                    });
                state.boardId = created.id;
                closeModal();
                toast(`Created board "${created.name}"`, 'success');
                renderBoardView(ctx);
            } catch (err) {
                toast(err.message, 'error');
            }
        };
    };

    if (!activeBoard) {
        stage.querySelector('#board-columns-wrap').innerHTML = '<div class="card-panel muted-text">No boards in this project yet. Click "+ Board" to create one.</div>';
        return;
    }

    stage.querySelector('#btn-add-col').onclick = async () => {
        const workflows = await api.request('GET', `/api/v1/projects/${project.id}/workflows`).catch(() => []);
        const wf = workflows.find(w => w.id === activeBoard.workflowId) || workflows[0];
        const statuses = wf?.statuses || [];
        openModal(`Add Column to ${activeBoard.name}`, `
            <form id="frm-add-col" class="stack-sm">
                <label>Workflow Status
                    <select id="ac-status">
                        ${statuses.map(s => `<option value="${s.id}">${esc(s.name)} (${esc(s.code)})</option>`).join('')}
                    </select>
                </label>
                <label>Column Name <input type="text" id="ac-name" required placeholder="QA Review"></label>
                <label>WIP Limit (optional) <input type="number" min="1" id="ac-wip" placeholder="Unlimited"></label>
                <button type="submit" class="btn btn-primary">Add Column</button>
            </form>
        `);
        document.getElementById('frm-add-col').onsubmit = async (ev) => {
            ev.preventDefault();
            const wipRaw = document.getElementById('ac-wip').value;
            try {
                await api.request('POST', `/api/v1/boards/${activeBoard.id}/columns`, {
                    statusId: Number(document.getElementById('ac-status').value),
                    name: document.getElementById('ac-name').value.trim(),
                    wipLimit: wipRaw ? Number(wipRaw) : null,
                });
                closeModal();
                toast('Added column', 'success');
                renderBoardView(ctx);
            } catch (err) {
                toast(err.message, 'error');
            }
        };
    };

    stage.querySelector('#btn-dup-board').onclick = async () => {
        const name = prompt('New Board Name:', `${activeBoard.name} Copy`);
        if (!name || !name.trim()) return;
        try {
            const dup = await api.request('POST', `/api/v1/boards/${activeBoard.id}/duplicate`, { name: name.trim() });
            state.boardId = dup.id;
            toast('Duplicated board', 'success');
            renderBoardView(ctx);
        } catch (err) {
            toast(err.message, 'error');
        }
    };

    stage.querySelector('#btn-arch-board').onclick = async () => {
        const action = activeBoard.archived ? 'restore' : 'archive';
        try {
            await api.request('POST', `/api/v1/boards/${activeBoard.id}/${action}`);
            toast(`Board ${action}d`, 'success');
            state.boardId = null;
            renderBoardView(ctx);
        } catch (err) {
            toast(err.message, 'error');
        }
    };

    const colsWrap = stage.querySelector('#board-columns-wrap');
    const tasksByCol = new Map();
    for (const t of tasks) {
        if (!tasksByCol.has(t.columnId)) tasksByCol.set(t.columnId, []);
        tasksByCol.get(t.columnId).push(t);
    }

    const moveTaskToColumn = async (task, targetColumnId) => {
        if (!task || task.columnId === targetColumnId) return;
        const originalColId = task.columnId;
        const payload = { targetColumnId, targetPositionIndex: 0, version: task.version };
        try {
            const moved = await api.request('POST', `/api/v1/tasks/${task.id}/move`, payload);
            pushUndo({
                description: `Move ${task.taskKey}`,
                undo: async () => api.request('POST', `/api/v1/tasks/${moved.id}/move`, {
                    targetColumnId: originalColId, targetPositionIndex: null, version: moved.version,
                }),
                redo: async () => {
                    const latest = await api.request('GET', `/api/v1/tasks/${moved.id}`);
                    return api.request('POST', `/api/v1/tasks/${moved.id}/move`, {
                        targetColumnId, targetPositionIndex: 0, version: latest.version,
                    });
                },
            });
            toast(`Moved ${task.taskKey}`, 'success');
            renderBoardView(ctx);
        } catch (err) {
            if (err.status === 0) {
                api.enqueueOffline('MOVE_TASK', task.id, task.version, payload);
                refreshSyncBadge();
                toast(`Offline — queued move for ${task.taskKey}`);
            } else {
                toast(err.message, 'error');
            }
        }
    };

    for (let idx = 0; idx < activeBoard.columns.length; idx++) {
        const col = activeBoard.columns[idx];
        const colTasks = tasksByCol.get(col.id) || [];
        const saturated = col.wipLimit !== null && col.wipLimit !== undefined && colTasks.length >= col.wipLimit;
        const colEl = document.createElement('div');
        colEl.className = 'kanban-col';
        colEl.style.borderTopColor = col.colorHex || '#6366f1';
        colEl.innerHTML = `
            <div class="col-header">
                <div>
                    <div class="col-title">${esc(col.name)}</div>
                    <div class="col-wip ${saturated ? 'saturated' : ''}">${col.wipLimit != null ? `${colTasks.length} / ${col.wipLimit} WIP` : `${colTasks.length} tasks`}</div>
                </div>
                <div class="inline-actions">
                    <button type="button" class="btn-xs btn-col-edit" title="Rename / WIP">Edit</button>
                    <button type="button" class="btn-xs btn-col-left" ${idx === 0 ? 'disabled' : ''}>&lt;</button>
                    <button type="button" class="btn-xs btn-col-right" ${idx === activeBoard.columns.length - 1 ? 'disabled' : ''}>&gt;</button>
                </div>
            </div>
            <div class="col-cards"></div>
            <div class="col-footer">
                <button type="button" class="btn btn-primary btn-sm btn-full btn-add-task">+ Task</button>
            </div>
        `;

        const cardsBox = colEl.querySelector('.col-cards');
        colEl.ondragover = (e) => {
            e.preventDefault();
            colEl.classList.add('drag-over');
        };
        colEl.ondragleave = () => colEl.classList.remove('drag-over');
        colEl.ondrop = (e) => {
            e.preventDefault();
            colEl.classList.remove('drag-over');
            const taskId = Number(e.dataTransfer.getData('text/plain'));
            const dragged = tasks.find(t => t.id === taskId);
            moveTaskToColumn(dragged, col.id);
        };

        for (const t of colTasks) {
            const card = document.createElement('div');
            card.className = `task-card ${t.blocked ? 'blocked' : ''}`;
            card.draggable = true;
            card.ondragstart = (e) => e.dataTransfer.setData('text/plain', String(t.id));
            card.onclick = () => openTaskModal(t.id);
            card.innerHTML = `
                <div class="task-card-top">
                    <span class="task-key">${esc(t.taskKey)}</span>
                    <span class="badge prio-${esc(t.priority)}">${esc(t.priority)}</span>
                </div>
                <div class="task-title">${esc(t.title)}</div>
                <div class="task-meta">
                    ${t.blocked ? '<span class="badge badge-blocked">BLOCKED</span>' : ''}
                    ${t.dueDate ? `<span>Due ${esc(t.dueDate)}</span>` : ''}
                    <span>${t.completionPercent || 0}%</span>
                    ${(t.labels || []).map(l => `<span class="label-chip" style="background:${esc(l.colorHex || '#475569')}">${esc(l.name)}</span>`).join('')}
                </div>
            `;
            cardsBox.appendChild(card);
        }

        colEl.querySelector('.btn-add-task').onclick = () => {
            openModal(`New Task in ${col.name}`, `
                <form id="frm-new-task" class="stack-sm">
                    <label>Title <input type="text" id="nt-title" required placeholder="Implement OAuth refresh"></label>
                    <div class="grid-2">
                        <label>Type
                            <select id="nt-type">
                                <option>STANDARD</option><option>BUG</option><option>FEATURE</option><option>MILESTONE</option><option>EPIC</option>
                            </select>
                        </label>
                        <label>Priority
                            <select id="nt-prio">
                                <option>MEDIUM</option><option>CRITICAL</option><option>HIGH</option><option>LOW</option>
                            </select>
                        </label>
                        <label>Start Date <input type="date" id="nt-start"></label>
                        <label>Due Date <input type="date" id="nt-due"></label>
                        <label>Estimated Hours <input type="number" step="0.5" min="0" id="nt-hours"></label>
                    </div>
                    <label>Description <textarea id="nt-desc"></textarea></label>
                    <button type="submit" class="btn btn-primary">Create Task</button>
                </form>
            `);
            document.getElementById('frm-new-task').onsubmit = async (ev) => {
                ev.preventDefault();
                try {
                    const created = await api.request('POST', `/api/v1/boards/${activeBoard.id}/tasks`, {
                        columnId: col.id,
                        title: document.getElementById('nt-title').value.trim(),
                        description: document.getElementById('nt-desc').value || null,
                        taskType: document.getElementById('nt-type').value,
                        priority: document.getElementById('nt-prio').value,
                        startDate: document.getElementById('nt-start').value || null,
                        dueDate: document.getElementById('nt-due').value || null,
                        estimatedHours: document.getElementById('nt-hours').value ? Number(document.getElementById('nt-hours').value) : null,
                    });
                    pushUndo({
                        description: `Create ${created.taskKey}`,
                        undo: async () => api.request('POST', `/api/v1/tasks/${created.id}/archive`),
                        redo: async () => api.request('POST', `/api/v1/tasks/${created.id}/restore`),
                    });
                    closeModal();
                    toast(`Created ${created.taskKey}`, 'success');
                    renderBoardView(ctx);
                } catch (err) {
                    toast(err.message, 'error');
                }
            };
        };

        colEl.querySelector('.btn-col-edit').onclick = () => {
            openModal(`Edit Column: ${col.name}`, `
                <form id="frm-edit-col" class="stack-sm">
                    <label>Column Name <input type="text" id="ec-name" required value="${esc(col.name)}"></label>
                    <label>WIP Limit (blank = unlimited) <input type="number" min="1" id="ec-wip" value="${col.wipLimit ?? ''}"></label>
                    <button type="submit" class="btn btn-primary">Save Column</button>
                </form>
            `);
            document.getElementById('frm-edit-col').onsubmit = async (ev) => {
                ev.preventDefault();
                const wip = document.getElementById('ec-wip').value;
                try {
                    await api.request('PUT', `/api/v1/boards/${activeBoard.id}/columns/${col.id}`, {
                        name: document.getElementById('ec-name').value.trim(),
                        wipLimit: wip ? Number(wip) : null,
                        version: col.version,
                    });
                    closeModal();
                    toast('Column updated', 'success');
                    renderBoardView(ctx);
                } catch (err) {
                    toast(err.message, 'error');
                }
            };
        };

        const reorder = async (delta) => {
            const ids = activeBoard.columns.map(c => c.id);
            const target = idx + delta;
            [ids[idx], ids[target]] = [ids[target], ids[idx]];
            try {
                await api.request('PUT', `/api/v1/boards/${activeBoard.id}/columns/reorder`, { orderedColumnIds: ids });
                renderBoardView(ctx);
            } catch (err) {
                toast(err.message, 'error');
            }
        };
        colEl.querySelector('.btn-col-left').onclick = () => reorder(-1);
        colEl.querySelector('.btn-col-right').onclick = () => reorder(1);

        colsWrap.appendChild(colEl);
    }
}

export async function renderListView(ctx) {
    const { stage, project, api, state, toast, openTaskModal } = ctx;
    if (!project) {
        stage.innerHTML = '<div class="card-panel muted-text">Select a project first.</div>';
        return;
    }

    const lf = state.listFilters || (state.listFilters = { query: '', priority: '', dueBefore: '', includeArchived: false, page: 0 });
    const params = new URLSearchParams({ page: String(lf.page), size: '50', includeArchived: String(!!lf.includeArchived) });
    if (lf.query) params.set('query', lf.query);
    if (lf.priority) params.set('priority', lf.priority);
    if (lf.dueBefore) params.set('dueBefore', lf.dueBefore);

    const [searchRes, savedFilters, boards] = await Promise.all([
        api.request('GET', `/api/v1/projects/${project.id}/tasks/search?${params}`).catch(err => ({ _err: err.message, content: [] })),
        api.request('GET', '/api/v1/filters').catch(() => []),
        api.request('GET', `/api/v1/projects/${project.id}/boards?includeArchived=false`).catch(() => []),
    ]);

    if (searchRes._err) {
        stage.innerHTML = `<div class="form-error">${esc(searchRes._err)}</div>`;
        return;
    }
    const rows = searchRes.content || [];
    const allColumns = boards.flatMap(b => (b.columns || []).map(c => ({ id: c.id, label: `${b.name} -> ${c.name}` })));

    stage.innerHTML = `
        <div class="card-panel">
            <div class="toolbar-row">
                <div class="toolbar-group">
                    <input type="text" id="lv-query" value="${esc(lf.query)}" placeholder="Search title, key, description..." style="width:220px;">
                    <select id="lv-prio" style="width:auto;">
                        <option value="">All Priorities</option>
                        ${['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'].map(p => `<option ${lf.priority === p ? 'selected' : ''}>${p}</option>`).join('')}
                    </select>
                    <input type="date" id="lv-due" value="${esc(lf.dueBefore)}" title="Due on or before" style="width:auto;">
                    <label class="checkbox-inline"><input type="checkbox" id="lv-arch" ${lf.includeArchived ? 'checked' : ''}> Archived</label>
                    <button class="btn btn-primary btn-sm" id="lv-search-btn">Search</button>
                </div>
                <div class="toolbar-group">
                    <input type="file" id="lv-csv-file" accept=".csv" class="hidden">
                    <button class="btn btn-secondary btn-sm" id="lv-import-csv">Import CSV</button>
                    <button class="btn btn-secondary btn-sm" id="lv-export-csv">Export CSV</button>
                    <button class="btn btn-secondary btn-sm" id="lv-export-pdf">Export PDF</button>
                </div>
            </div>
            <div class="toolbar-row" style="margin-bottom:0;">
                <div class="toolbar-group">
                    <select id="lv-saved-filter" style="width:auto;">
                        <option value="">Saved Filters (${savedFilters.length})</option>
                        ${savedFilters.filter(f => !f.projectId || f.projectId === project.id).map(f => `<option value="${f.id}" data-json="${esc(f.filterJson)}">${esc(f.name)}</option>`).join('')}
                    </select>
                    <button class="btn btn-ghost btn-sm" id="lv-apply-filter">Apply</button>
                    <button class="btn btn-ghost btn-sm" id="lv-save-filter">Save Current</button>
                    <button class="btn btn-ghost btn-sm" id="lv-del-filter">Delete</button>
                </div>
                <div class="toolbar-group">
                    <select id="lv-bulk-prio" style="width:auto;">
                        <option value="">Bulk Priority...</option>
                        <option>CRITICAL</option><option>HIGH</option><option>MEDIUM</option><option>LOW</option>
                    </select>
                    <button class="btn btn-ghost btn-sm" id="lv-bulk-prio-btn">Apply Priority</button>
                    <select id="lv-bulk-col" style="width:auto;">
                        <option value="">Bulk Move Column...</option>
                        ${allColumns.map(c => `<option value="${c.id}">${esc(c.label)}</option>`).join('')}
                    </select>
                    <button class="btn btn-ghost btn-sm" id="lv-bulk-move-btn">Move</button>
                    <button class="btn btn-danger-outline btn-sm" id="lv-bulk-arch-btn">Archive Selected</button>
                </div>
            </div>
        </div>
        <div class="card-panel" style="padding:0;overflow:auto;">
            <table class="data-table">
                <thead>
                    <tr>
                        <th><input type="checkbox" id="lv-select-all"></th>
                        <th>Key</th><th>Title</th><th>Status</th><th>Priority</th><th>Due Date</th><th>Progress</th><th>Blocked</th>
                    </tr>
                </thead>
                <tbody>
                    ${rows.length ? rows.map(t => `
                        <tr class="lv-row" data-id="${t.id}" style="cursor:pointer;">
                            <td onclick="event.stopPropagation()"><input type="checkbox" class="lv-chk" value="${t.id}"></td>
                            <td><strong>${esc(t.taskKey)}</strong></td>
                            <td>${esc(t.title)}</td>
                            <td>${esc(t.statusName || t.statusCode)}</td>
                            <td><span class="badge prio-${esc(t.priority)}">${esc(t.priority)}</span></td>
                            <td>${esc(t.dueDate || '-')}</td>
                            <td>${t.completionPercent || 0}%</td>
                            <td>${t.blocked ? '<span class="badge badge-blocked">BLOCKED</span>' : '-'}</td>
                        </tr>
                    `).join('') : '<tr><td colspan="8" class="muted-text" style="text-align:center;padding:1.5rem;">No matching tasks found.</td></tr>'}
                </tbody>
            </table>
        </div>
    `;

    stage.querySelectorAll('.lv-row').forEach(tr => {
        tr.onclick = () => openTaskModal(Number(tr.dataset.id));
    });
    stage.querySelector('#lv-select-all').onchange = (e) => {
        stage.querySelectorAll('.lv-chk').forEach(c => { c.checked = e.target.checked; });
    };
    const runSearch = () => {
        lf.query = stage.querySelector('#lv-query').value.trim();
        lf.priority = stage.querySelector('#lv-prio').value;
        lf.dueBefore = stage.querySelector('#lv-due').value;
        lf.includeArchived = stage.querySelector('#lv-arch').checked;
        lf.page = 0;
        renderListView(ctx);
    };
    stage.querySelector('#lv-search-btn').onclick = runSearch;
    stage.querySelector('#lv-query').onkeydown = (e) => { if (e.key === 'Enter') runSearch(); };

    stage.querySelector('#lv-export-csv').onclick = async () => {
        try {
            triggerDownload(await api.downloadBlob(`/api/v1/projects/${project.id}/export/csv`), `${project.projectKey.toLowerCase()}-tasks.csv`);
        } catch (err) { toast(err.message, 'error'); }
    };
    stage.querySelector('#lv-export-pdf').onclick = async () => {
        try {
            triggerDownload(await api.downloadBlob(`/api/v1/projects/${project.id}/export/pdf`), `${project.projectKey.toLowerCase()}-report.pdf`);
        } catch (err) { toast(err.message, 'error'); }
    };
    stage.querySelector('#lv-import-csv').onclick = () => {
        if (!boards.length) { toast('Create a board in this project before importing CSV', 'error'); return; }
        stage.querySelector('#lv-csv-file').click();
    };
    stage.querySelector('#lv-csv-file').onchange = async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        const targetBoardId = state.boardId || boards[0].id;
        const fd = new FormData();
        fd.append('file', file);
        try {
            const imported = await api.request('POST', `/api/v1/projects/${project.id}/boards/${targetBoardId}/import/csv`, fd);
            toast(`Imported ${imported.length} task(s) from CSV`, 'success');
            renderListView(ctx);
        } catch (err) { toast(err.message, 'error'); }
    };

    const getSelectedIds = () => [...stage.querySelectorAll('.lv-chk:checked')].map(c => Number(c.value));
    const bulkRun = async (payload) => {
        const taskIds = getSelectedIds();
        if (!taskIds.length) { toast('Select at least one task', 'error'); return; }
        try {
            const res = await api.request('POST', `/api/v1/projects/${project.id}/tasks/bulk`, { taskIds, ...payload });
            toast(`Updated ${res.length} task(s)`, 'success');
            renderListView(ctx);
        } catch (err) { toast(err.message, 'error'); }
    };
    stage.querySelector('#lv-bulk-prio-btn').onclick = () => {
        const priority = stage.querySelector('#lv-bulk-prio').value;
        if (priority) bulkRun({ actionType: 'UPDATE_PRIORITY', priority });
    };
    stage.querySelector('#lv-bulk-move-btn').onclick = () => {
        const targetColumnId = Number(stage.querySelector('#lv-bulk-col').value);
        if (targetColumnId) bulkRun({ actionType: 'MOVE', targetColumnId });
    };
    stage.querySelector('#lv-bulk-arch-btn').onclick = () => bulkRun({ actionType: 'ARCHIVE' });

    stage.querySelector('#lv-apply-filter').onclick = () => {
        const sel = stage.querySelector('#lv-saved-filter');
        const opt = sel.selectedOptions[0];
        if (!opt?.value) return;
        try {
            const parsed = JSON.parse(opt.dataset.json || '{}');
            lf.query = parsed.query || '';
            lf.priority = parsed.priority || '';
            lf.dueBefore = parsed.dueBefore || '';
            lf.includeArchived = !!parsed.includeArchived;
            renderListView(ctx);
        } catch { toast('Invalid saved filter JSON', 'error'); }
    };
    stage.querySelector('#lv-save-filter').onclick = async () => {
        const name = prompt('Filter Name:');
        if (!name?.trim()) return;
        try {
            await api.request('POST', '/api/v1/filters', {
                projectId: project.id,
                name: name.trim(),
                filterJson: JSON.stringify({
                    query: stage.querySelector('#lv-query').value.trim(),
                    priority: stage.querySelector('#lv-prio').value,
                    dueBefore: stage.querySelector('#lv-due').value,
                    includeArchived: stage.querySelector('#lv-arch').checked,
                }),
            });
            toast('Saved filter', 'success');
            renderListView(ctx);
        } catch (err) { toast(err.message, 'error'); }
    };
    stage.querySelector('#lv-del-filter').onclick = async () => {
        const id = stage.querySelector('#lv-saved-filter').value;
        if (!id) return;
        try {
            await api.request('DELETE', `/api/v1/filters/${id}`);
            toast('Deleted filter', 'success');
            renderListView(ctx);
        } catch (err) { toast(err.message, 'error'); }
    };
}

export async function renderCalendarView(ctx) {
    const { stage, project, api, state, openTaskModal } = ctx;
    if (!project) {
        stage.innerHTML = '<div class="card-panel muted-text">Select a project first.</div>';
        return;
    }
    if (!state.calMode) state.calMode = 'MONTH';
    if (!state.calDate) state.calDate = new Date().toISOString().slice(0, 10);

    const res = await api.request('GET', `/api/v1/projects/${project.id}/tasks/search?page=0&size=200`).catch(() => ({ content: [] }));
    const tasks = (res.content || []).filter(t => t.dueDate || t.startDate);
    const focus = new Date(`${state.calDate}T00:00:00`);
    const todayStr = new Date().toISOString().slice(0, 10);

    let days = [];
    let label = '';
    if (state.calMode === 'DAY') {
        days = [new Date(focus)];
        label = focus.toDateString();
    } else if (state.calMode === 'WEEK') {
        const start = new Date(focus);
        start.setDate(start.getDate() - start.getDay());
        for (let i = 0; i < 7; i++) {
            const d = new Date(start);
            d.setDate(start.getDate() + i);
            days.push(d);
        }
        label = `Week of ${days[0].toISOString().slice(0, 10)}`;
    } else {
        const first = new Date(focus.getFullYear(), focus.getMonth(), 1);
        const last = new Date(focus.getFullYear(), focus.getMonth() + 1, 0);
        for (let i = 1; i <= last.getDate(); i++) {
            days.push(new Date(focus.getFullYear(), focus.getMonth(), i));
        }
        label = first.toLocaleDateString(undefined, { month: 'long', year: 'numeric' });
    }

    stage.innerHTML = `
        <div class="toolbar-row">
            <div class="toolbar-group">
                <button class="btn btn-secondary btn-sm" id="cal-prev">&lt;</button>
                <button class="btn btn-secondary btn-sm" id="cal-today">Today</button>
                <button class="btn btn-secondary btn-sm" id="cal-next">&gt;</button>
                <strong>${esc(label)}</strong>
            </div>
            <div class="toolbar-group">
                <select id="cal-mode" style="width:auto;">
                    <option value="MONTH" ${state.calMode === 'MONTH' ? 'selected' : ''}>Month</option>
                    <option value="WEEK" ${state.calMode === 'WEEK' ? 'selected' : ''}>Week</option>
                    <option value="DAY" ${state.calMode === 'DAY' ? 'selected' : ''}>Day</option>
                </select>
            </div>
        </div>
        <div class="calendar-grid ${state.calMode === 'DAY' ? 'day-mode' : ''}">
            ${days.map(d => {
                const iso = d.toISOString().slice(0, 10);
                const dayTasks = tasks.filter(t => (t.dueDate || t.startDate) === iso);
                return `
                    <div class="cal-cell ${iso === todayStr ? 'today' : ''}">
                        <div class="cal-date">${d.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}</div>
                        ${dayTasks.map(t => `<div class="cal-pill" data-id="${t.id}"><strong>${esc(t.taskKey)}</strong> ${esc(t.title)}</div>`).join('')}
                    </div>
                `;
            }).join('')}
        </div>
    `;

    stage.querySelectorAll('.cal-pill').forEach(el => { el.onclick = () => openTaskModal(Number(el.dataset.id)); });
    stage.querySelector('#cal-mode').onchange = (e) => { state.calMode = e.target.value; renderCalendarView(ctx); };
    const shift = (dir) => {
        const d = new Date(`${state.calDate}T00:00:00`);
        if (state.calMode === 'DAY') d.setDate(d.getDate() + dir);
        else if (state.calMode === 'WEEK') d.setDate(d.getDate() + dir * 7);
        else d.setMonth(d.getMonth() + dir);
        state.calDate = d.toISOString().slice(0, 10);
        renderCalendarView(ctx);
    };
    stage.querySelector('#cal-prev').onclick = () => shift(-1);
    stage.querySelector('#cal-next').onclick = () => shift(1);
    stage.querySelector('#cal-today').onclick = () => { state.calDate = todayStr; renderCalendarView(ctx); };
}

export async function renderTimelineView(ctx) {
    const { stage, project, api, openTaskModal } = ctx;
    if (!project) {
        stage.innerHTML = '<div class="card-panel muted-text">Select a project first.</div>';
        return;
    }

    const [searchRes, deps] = await Promise.all([
        api.request('GET', `/api/v1/projects/${project.id}/tasks/search?page=0&size=200`).catch(() => ({ content: [] })),
        api.request('GET', `/api/v1/projects/${project.id}/dependencies`).catch(() => []),
    ]);
    const tasks = (searchRes.content || []).filter(t => t.startDate || t.dueDate);
    if (!tasks.length) {
        stage.innerHTML = '<div class="card-panel muted-text">No tasks with Start Date or Due Date in this project.</div>';
        return;
    }

    const parseDay = (iso) => new Date(`${iso}T00:00:00`);
    const effStart = (t) => t.startDate ? parseDay(t.startDate) : new Date(parseDay(t.dueDate).getTime() - 2 * 86400000);
    const effEnd = (t) => t.dueDate ? parseDay(t.dueDate) : new Date(effStart(t).getTime() + 2 * 86400000);

    let minDate = new Date();
    let maxDate = new Date(minDate.getTime() + 14 * 86400000);
    for (const t of tasks) {
        const s = effStart(t);
        const e = effEnd(t);
        if (s < minDate) minDate = s;
        if (e > maxDate) maxDate = e;
    }
    const rangeStart = new Date(minDate.getTime() - 86400000);
    const totalDays = Math.max(14, Math.ceil((maxDate - rangeStart) / 86400000) + 3);
    const dayW = 36;
    const leftW = 240;
    const headH = 36;
    const rowH = 36;
    const svgW = leftW + totalDays * dayW + 24;
    const svgH = headH + tasks.length * rowH + 16;

    const prioColor = (t) => t.blocked ? '#dc2626' : ({ CRITICAL: '#dc2626', HIGH: '#ea580c', MEDIUM: '#2563eb', LOW: '#10b981' }[t.priority] || '#3b82f6');
    const barRects = new Map();

    let svgContent = '';
    for (let d = 0; d < totalDays; d++) {
        const day = new Date(rangeStart.getTime() + d * 86400000);
        const x = leftW + d * dayW;
        svgContent += `<line x1="${x}" y1="0" x2="${x}" y2="${svgH}" stroke="rgba(148,163,184,0.2)"/>`;
        svgContent += `<text x="${x + 4}" y="22" fill="#94a3b8" font-size="10">${day.getMonth() + 1}/${day.getDate()}</text>`;
    }

    tasks.forEach((t, i) => {
        const y = headH + i * rowH;
        svgContent += `<line x1="0" y1="${y + rowH}" x2="${svgW}" y2="${y + rowH}" stroke="rgba(148,163,184,0.2)"/>`;
        const label = `${t.taskType === 'MILESTONE' ? '[M] ' : ''}${t.taskKey} ${t.title}`.slice(0, 31);
        svgContent += `<text x="12" y="${y + 22}" fill="currentColor" font-size="12" class="gantt-click" data-id="${t.id}" style="cursor:pointer;">${esc(label)}</text>`;

        const s = effStart(t);
        const e = effEnd(t) < s ? s : effEnd(t);
        const sOff = Math.max(0, Math.round((s - rangeStart) / 86400000));
        const span = Math.max(1, Math.round((e - s) / 86400000) + 1);
        const barX = leftW + sOff * dayW + 2;
        const barW = Math.max(dayW - 4, span * dayW - 4);
        const barY = y + 7;
        const barH = rowH - 14;

        if (t.taskType === 'MILESTONE') {
            const eOff = Math.max(0, Math.round((e - rangeStart) / 86400000));
            const cx = leftW + eOff * dayW + dayW / 2;
            const cy = y + rowH / 2;
            const r = 10;
            svgContent += `<polygon points="${cx},${cy - r} ${cx + r},${cy} ${cx},${cy + r} ${cx - r},${cy}" fill="${t.blocked ? '#dc2626' : '#d97706'}" stroke="#fff" class="gantt-click" data-id="${t.id}" style="cursor:pointer;"/>`;
            barRects.set(t.id, { x: cx - r, y: cy - r, w: r * 2, h: r * 2 });
        } else {
            svgContent += `<rect x="${barX}" y="${barY}" width="${barW}" height="${barH}" rx="6" fill="${prioColor(t)}" class="gantt-click" data-id="${t.id}" style="cursor:pointer;"/>`;
            svgContent += `<text x="${barX + 6}" y="${barY + 15}" fill="#fff" font-size="10" font-weight="bold" pointer-events="none">${t.blocked ? '[BLOCKED] ' : ''}${t.completionPercent || 0}%</text>`;
            barRects.set(t.id, { x: barX, y: barY, w: barW, h: barH });
        }
    });

    for (const dep of deps) {
        const from = barRects.get(dep.predecessorTaskId);
        const to = barRects.get(dep.successorTaskId);
        if (!from || !to) continue;
        const x1 = from.x + from.w;
        const y1 = from.y + from.h / 2;
        const x2 = to.x;
        const y2 = to.y + to.h / 2;
        const mx = (x1 + x2) / 2;
        const color = dep.currentlyBlocking ? '#ef4444' : '#94a3b8';
        svgContent += `<polyline points="${x1},${y1} ${mx},${y1} ${mx},${y2} ${x2},${y2}" fill="none" stroke="${color}" stroke-width="1.6"/>`;
        const dir = x2 >= mx ? -5 : 5;
        svgContent += `<polygon points="${x2},${y2} ${x2 + dir},${y2 - 4} ${x2 + dir},${y2 + 4}" fill="${color}"/>`;
    }

    stage.innerHTML = `
        <div class="muted-text" style="margin-bottom:0.5rem;">${tasks.length} scheduled task(s), ${deps.length} dependency link(s). Click any task bar to open workspace.</div>
        <div class="gantt-wrap">
            <svg class="gantt-svg" width="${svgW}" height="${svgH}">${svgContent}</svg>
        </div>
    `;
    stage.querySelectorAll('.gantt-click').forEach(el => {
        el.onclick = () => openTaskModal(Number(el.dataset.id));
    });
}

export async function renderWorkloadView(ctx) {
    const { stage, project, api } = ctx;
    const [overview, timesheet] = await Promise.all([
        project ? api.request('GET', `/api/v1/projects/${project.id}/analytics`).catch(() => null) : Promise.resolve(null),
        api.request('GET', '/api/v1/timesheets/me').catch(() => []),
    ]);

    const members = Object.entries(overview?.workloadByMember || {});
    const maxTasks = Math.max(1, ...members.map(([, c]) => c));

    stage.innerHTML = `
        <div class="card-panel">
            <h3>Team Workload Distribution</h3>
            ${members.length ? members.map(([user, count]) => `
                <div class="bar-row">
                    <span>@${esc(user)}</span>
                    <div class="bar-track"><div class="bar-fill" style="width:${Math.round((count / maxTasks) * 100)}%"></div></div>
                    <strong>${count}</strong>
                </div>
            `).join('') : '<div class="muted-text">No assigned tasks in active project.</div>'}
        </div>
        <div class="card-panel" style="overflow:auto;">
            <h3>My Timesheet Entries</h3>
            <table class="data-table">
                <thead><tr><th>Task Key</th><th>Type</th><th>Minutes</th><th>Running</th><th>Started At</th><th>Note</th></tr></thead>
                <tbody>
                    ${timesheet.length ? timesheet.map(e => `
                        <tr>
                            <td><strong>${esc(e.taskKey)}</strong></td>
                            <td>${esc(e.entryType)}</td>
                            <td>${e.durationMinutes}</td>
                            <td>${e.running ? 'RUNNING' : 'Completed'}</td>
                            <td>${esc(e.startedAt)}</td>
                            <td>${esc(e.note || '-')}</td>
                        </tr>
                    `).join('') : '<tr><td colspan="6" class="muted-text">No logged time entries yet.</td></tr>'}
                </tbody>
            </table>
        </div>
    `;
}

export async function renderAnalyticsView(ctx) {
    const { stage, project, api, state } = ctx;
    if (!project) {
        stage.innerHTML = '<div class="card-panel muted-text">Select a project first.</div>';
        return;
    }
    const ar = state.analyticsRange || (state.analyticsRange = { from: '', to: '' });
    const params = new URLSearchParams();
    if (ar.from) params.set('fromDate', ar.from);
    if (ar.to) params.set('toDate', ar.to);
    const q = params.toString() ? `?${params}` : '';
    const ov = await api.request('GET', `/api/v1/projects/${project.id}/analytics${q}`).catch(() => null);
    if (!ov) {
        stage.innerHTML = '<div class="form-error">Unable to load analytics.</div>';
        return;
    }

    const statusRows = Object.entries(ov.tasksByStatus || {});
    const prioRows = Object.entries(ov.tasksByPriority || {});
    const maxS = Math.max(1, ...statusRows.map(([, v]) => v));
    const maxP = Math.max(1, ...prioRows.map(([, v]) => v));

    stage.innerHTML = `
        <div class="toolbar-row">
            <div class="toolbar-group">
                <label class="checkbox-inline">From <input type="date" id="an-from" value="${esc(ar.from)}" style="width:auto;"></label>
                <label class="checkbox-inline">To <input type="date" id="an-to" value="${esc(ar.to)}" style="width:auto;"></label>
                <button class="btn btn-primary btn-sm" id="an-apply">Apply Range</button>
                <button class="btn btn-ghost btn-sm" id="an-clear">Clear</button>
            </div>
        </div>
        <div class="kpi-grid">
            <div class="kpi-card"><div class="muted-text">Total Tasks</div><div class="kpi-value">${ov.totalTasks}</div></div>
            <div class="kpi-card"><div class="muted-text">Completed</div><div class="kpi-value">${ov.completedTasks} (${ov.completionRatePercent.toFixed(1)}%)</div></div>
            <div class="kpi-card"><div class="muted-text">Overdue</div><div class="kpi-value" style="color:var(--warning)">${ov.overdueTasks}</div></div>
            <div class="kpi-card"><div class="muted-text">Blocked</div><div class="kpi-value" style="color:var(--danger)">${ov.blockedTasks}</div></div>
            <div class="kpi-card"><div class="muted-text">Hours (Est / Act)</div><div class="kpi-value">${ov.totalEstimatedHours} / ${ov.totalActualHours}</div></div>
        </div>
        <div class="charts-grid">
            <div class="card-panel">
                <h3>Tasks by Status</h3>
                ${statusRows.map(([k, v]) => `
                    <div class="bar-row"><span>${esc(k)}</span><div class="bar-track"><div class="bar-fill" style="width:${Math.round((v / maxS) * 100)}%"></div></div><strong>${v}</strong></div>
                `).join('') || '<div class="muted-text">No tasks.</div>'}
            </div>
            <div class="card-panel">
                <h3>Tasks by Priority</h3>
                ${prioRows.map(([k, v]) => `
                    <div class="bar-row"><span>${esc(k)}</span><div class="bar-track"><div class="bar-fill" style="width:${Math.round((v / maxP) * 100)}%"></div></div><strong>${v}</strong></div>
                `).join('') || '<div class="muted-text">No tasks.</div>'}
            </div>
        </div>
    `;
    stage.querySelector('#an-apply').onclick = () => {
        ar.from = stage.querySelector('#an-from').value;
        ar.to = stage.querySelector('#an-to').value;
        renderAnalyticsView(ctx);
    };
    stage.querySelector('#an-clear').onclick = () => {
        ar.from = ''; ar.to = '';
        renderAnalyticsView(ctx);
    };
}
