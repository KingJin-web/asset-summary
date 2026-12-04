/* 数据导入导出：预检 → 确认两步，全部状态在前端掌握 */
(function () {
    const App = window.App;
    const $ = id => document.getElementById(id);

    const state = {
        file: null,
        preview: null
    };

    const FORMAT_TEXT = {json: 'JSON', xlsx: 'Excel', csv: 'CSV'};

    document.addEventListener('DOMContentLoaded', init);

    function init() {
        App.mountNav('data');
        bindFile();
        bindActions();
        loadStat();
    }

    function loadStat() {
        Promise.all([App.api('/api/months'), App.api('/api/accounts')])
            .then(([months, accounts]) => {
                $('statMonths').textContent = months.length;
                $('statAccounts').textContent = accounts.length;
            })
            .catch(() => {
                $('statMonths').textContent = '—';
                $('statAccounts').textContent = '—';
            });
    }

    function bindFile() {
        const zone = $('dropZone');
        const input = $('fileInput');

        zone.addEventListener('click', () => input.click());
        input.addEventListener('change', () => {
            if (input.files && input.files[0]) {
                pick(input.files[0]);
            }
        });
        ['dragenter', 'dragover'].forEach(ev => zone.addEventListener(ev, e => {
            e.preventDefault();
            zone.classList.add('over');
        }));
        ['dragleave', 'drop'].forEach(ev => zone.addEventListener(ev, e => {
            e.preventDefault();
            zone.classList.remove('over');
        }));
        zone.addEventListener('drop', e => {
            const file = e.dataTransfer.files && e.dataTransfer.files[0];
            if (file) pick(file);
        });
        $('btnClear').addEventListener('click', e => {
            e.preventDefault();
            reset();
        });
        document.querySelectorAll('input[name="mode"]').forEach(radio => {
            radio.addEventListener('change', syncMode);
        });
    }

    function bindActions() {
        $('btnPreview').addEventListener('click', doPreview);
        $('btnApply').addEventListener('click', doApply);
        $('btnCancelApply').addEventListener('click', () => {
            $('applyRow').hidden = true;
            App.toast('已取消，未写入任何数据');
        });
    }

    function pick(file) {
        const ext = (file.name.split('.').pop() || '').toLowerCase();
        if (!['json', 'xlsx', 'csv'].includes(ext)) {
            App.toast('只支持 .json / .xlsx / .csv 文件', true);
            return;
        }
        if (file.size > 5 * 1024 * 1024) {
            App.toast('文件超过 5MB', true);
            return;
        }
        state.file = file;
        $('fileName').textContent = file.name;
        $('fileSize').textContent = formatSize(file.size);
        $('fileTag').textContent = FORMAT_TEXT[ext] || ext.toUpperCase();
        $('fileLine').hidden = false;
        $('btnPreview').disabled = false;
        $('modeField').hidden = ext !== 'json';
        if (ext !== 'json') {
            document.querySelector('input[name="mode"][value="MERGE"]').checked = true;
        }
        syncMode();
        hideResult();
    }

    function reset() {
        state.file = null;
        state.preview = null;
        $('fileInput').value = '';
        $('fileLine').hidden = true;
        $('btnPreview').disabled = true;
        hideResult();
    }

    function hideResult() {
        $('resultCard').hidden = true;
        $('applyRow').hidden = true;
    }

    function syncMode() {
        const mode = currentMode();
        $('replaceWarn').hidden = mode !== 'REPLACE';
        $('resultCard').hidden = true;
        $('applyRow').hidden = true;
    }

    function currentMode() {
        const picked = document.querySelector('input[name="mode"]:checked');
        return picked ? picked.value : 'MERGE';
    }

    function formData() {
        const fd = new FormData();
        fd.append('file', state.file, state.file.name);
        return fd;
    }

    async function doPreview() {
        if (!state.file) return;
        const btn = $('btnPreview');
        btn.disabled = true;
        btn.textContent = '预检中…';
        try {
            state.preview = await App.api('/api/data/import/preview', {
                method: 'POST',
                body: formData()
            });
            render(state.preview, false);
        } catch (e) {
            App.toast(e.message, true);
            hideResult();
        } finally {
            btn.disabled = false;
            btn.textContent = '预检';
        }
    }

    async function doApply() {
        if (!state.file) return;
        const btn = $('btnApply');
        btn.disabled = true;
        btn.textContent = '导入中…';
        try {
            const result = await App.api('/api/data/import?mode=' + currentMode(), {
                method: 'POST',
                body: formData()
            });
            render(result, true);
            loadStat();
            App.toast('导入完成：写入 ' + result.recordInsert + ' 条，更新 ' + result.recordUpdate + ' 条');
        } catch (e) {
            App.toast(e.message, true);
        } finally {
            btn.disabled = false;
            btn.textContent = '确认导入';
        }
    }

    function render(data, applied) {
        $('resultCard').hidden = false;
        $('resultTitle').textContent = applied ? '导入完成' : '预检结果';
        $('resultSub').textContent = (applied ? '已写入数据库 · ' : '尚未写入任何数据 · ')
            + (FORMAT_TEXT[data.format] || data.format)
            + (data.mode === 'REPLACE' ? ' · 覆盖恢复' : ' · 合并');

        $('sAccCreated').textContent = data.accountCreated;
        $('sAccMatched').textContent = data.accountMatched;
        $('sMonthCreated').textContent = data.monthCreated;
        $('sMonthExisting').textContent = data.monthExisting;
        $('sInsert').textContent = data.recordInsert;
        $('sUpdate').textContent = data.recordUpdate;
        $('sSame').textContent = data.recordUnchanged;
        $('sNet').textContent = data.netAsset === null ? '—' : App.fmtMoney(data.netAsset);

        const notices = [];
        (data.errors || []).forEach(text => notices.push({type: 'err', text}));
        (data.warnings || []).forEach(text => notices.push({type: 'warn', text}));
        const host = $('noticeList');
        host.hidden = notices.length === 0;
        host.innerHTML = notices.map(n =>
            `<div class="notice ${n.type}"><span class="ni">${n.type === 'err' ? '✕' : '!'}</span>${App.esc(n.text)}</div>`
        ).join('');

        const hasError = (data.errors || []).length > 0;
        const nothingToDo = !applied && data.recordInsert === 0 && data.recordUpdate === 0
            && data.accountCreated === 0 && data.monthCreated === 0;
        if (hasError) {
            $('applyRow').hidden = true;
            App.toast('预检未通过，请先修正上面标出的问题', true);
        } else if (nothingToDo && !applied) {
            $('applyRow').hidden = true;
            App.toast('文件内容与现有数据一致，无需导入');
        } else {
            $('applyRow').hidden = applied;
        }
    }

    function formatSize(bytes) {
        if (bytes < 1024) return bytes + ' B';
        if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
        return (bytes / 1024 / 1024).toFixed(2) + ' MB';
    }
})();
