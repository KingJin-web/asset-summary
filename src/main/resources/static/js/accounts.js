/* 科目管理 */
(function () {
    App.mountNav('accounts');

    const state = {accounts: [], meta: null, editing: null};
    const $ = id => document.getElementById(id);

    async function loadMeta() {
        state.meta = await App.api('/api/meta');
        $('aCategory').innerHTML = state.meta.categories
            .map(c => `<option value="${c.code}">${c.label}</option>`).join('');
        $('aNature').innerHTML = state.meta.natures
            .map(n => `<option value="${n.code}">${n.label}</option>`).join('');
    }

    async function load() {
        try {
            if (!state.meta) await loadMeta();
            state.accounts = await App.api('/api/accounts');
            render();
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    /** nature 传枚举代码（ASSET/LIABILITY/VIRTUAL），label 传展示文案 */
    function natureTag(nature, label) {
        const cls = nature === 'LIABILITY' ? 'amber' : (nature === 'VIRTUAL' ? 'blue' : 'green');
        return `<span class="tag ${cls}">${App.esc(label || nature)}</span>`;
    }

    function render() {
        const body = $('accountBody');
        if (!state.accounts.length) {
            body.innerHTML = '<tr><td colspan="8"><div class="empty">暂无科目</div></td></tr>';
            return;
        }
        $('headSub').textContent = '共 ' + state.accounts.length + ' 个科目，' +
            state.accounts.filter(a => a.enabled).length + ' 个启用中';
        body.innerHTML = state.accounts.map(a => `
            <tr>
                <td><b>${App.esc(a.name)}</b></td>
                <td><span class="tag">${App.esc(a.categoryLabel)}</span></td>
                <td>${natureTag(a.nature, a.natureLabel)}</td>
                <td class="right">${a.sortNo}</td>
                <td class="right">${a.usedMonths || '—'}</td>
                <td class="center">${a.enabled
            ? '<span class="tag green">启用</span>'
            : '<span class="tag grey">停用</span>'}</td>
                <td style="color:var(--muted);font-size:12px;max-width:220px;overflow:hidden;text-overflow:ellipsis">
                    ${App.esc(a.remark || '')}</td>
                <td class="center">
                    <button class="btn ghost sm" data-edit="${a.id}">编辑</button>
                    <button class="btn ghost sm danger" data-del="${a.id}">删除</button>
                </td>
            </tr>`).join('');

        body.querySelectorAll('[data-edit]').forEach(btn =>
            btn.addEventListener('click', () => openEditor(Number(btn.dataset.edit))));
        body.querySelectorAll('[data-del]').forEach(btn =>
            btn.addEventListener('click', () => remove(Number(btn.dataset.del))));
    }

    function openEditor(id) {
        state.editing = id || null;
        const account = id ? state.accounts.find(a => a.id === id) : null;
        $('accountTitle').textContent = account ? '编辑科目 · ' + account.name : '新增科目';
        $('aName').value = account ? account.name : '';
        $('aCategory').value = account ? account.category : 'BANK';
        $('aNature').value = account ? account.nature : 'ASSET';
        $('aSort').value = account ? account.sortNo : 150;
        $('aEnabled').value = account ? String(account.enabled ? 1 : 0) : '1';
        $('aRemark').value = account && account.remark ? account.remark : '';
        $('accountMask').classList.add('show');
        setTimeout(() => $('aName').focus(), 60);
    }

    function closeEditor() {
        $('accountMask').classList.remove('show');
        state.editing = null;
    }

    async function save() {
        const payload = {
            name: $('aName').value.trim(),
            category: $('aCategory').value,
            nature: $('aNature').value,
            sortNo: Number($('aSort').value) || 0,
            enabled: $('aEnabled').value === '1',
            remark: $('aRemark').value.trim()
        };
        if (!payload.name) {
            App.toast('请填写科目名称', true);
            return;
        }
        $('btnSave').disabled = true;
        try {
            if (state.editing) {
                await App.api('/api/accounts/' + state.editing, {method: 'PUT', body: payload});
                App.toast('科目已更新');
            } else {
                await App.api('/api/accounts', {method: 'POST', body: payload});
                App.toast('科目已新增');
            }
            closeEditor();
            await load();
        } catch (e) {
            App.toast(e.message, true);
        } finally {
            $('btnSave').disabled = false;
        }
    }

    async function remove(id) {
        const account = state.accounts.find(a => a.id === id);
        if (!account) return;
        if (!confirm('确定删除科目「' + account.name + '」？')) return;
        try {
            await App.api('/api/accounts/' + id, {method: 'DELETE'});
            App.toast('已删除');
            await load();
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    $('btnNew').addEventListener('click', () => openEditor(null));
    $('btnClose').addEventListener('click', closeEditor);
    $('btnCancel').addEventListener('click', closeEditor);
    $('btnSave').addEventListener('click', save);
    $('accountMask').addEventListener('click', e => {
        if (e.target === $('accountMask')) closeEditor();
    });
    document.addEventListener('keydown', e => {
        if (e.key === 'Escape') closeEditor();
    });

    load();
})();
