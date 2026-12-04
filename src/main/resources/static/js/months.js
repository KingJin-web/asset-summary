/* 月度盘点：列表 + 录入弹窗 */
(function () {
    App.mountNav('months');

    const state = {
        months: [],
        accounts: [],
        editing: null,          // 正在编辑的月份 key，null 表示新增
        values: new Map()       // accountId -> 输入框元素
    };

    const $ = id => document.getElementById(id);

    /* ---------------- 列表 ---------------- */

    async function loadList() {
        try {
            state.months = await App.api('/api/months');
            renderList();
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    function renderList() {
        const body = $('monthBody');
        if (!state.months.length) {
            body.innerHTML = '<tr><td colspan="11"><div class="empty">还没有盘点记录，点击右上角「新增盘点」开始</div></td></tr>';
            return;
        }
        body.innerHTML = state.months.slice().reverse().map(m => `
            <tr>
                <td><b>${m.monthKey}</b></td>
                <td>${m.snapshotDate || '—'}</td>
                <td class="right">${App.fmtMoney(m.totalAsset)}</td>
                <td class="right" style="color:#c47d00">${App.fmtMoney(m.totalLiability)}</td>
                <td class="right"><b>${App.fmtMoney(m.netAsset)}</b></td>
                <td class="right ${App.toneClass(m.momDelta)}">${m.momDelta === null ? '—' : App.fmtSigned(m.momDelta)}</td>
                <td class="right ${App.toneClass(m.momDelta)}">${m.momRate === null ? '—' : App.fmtPct(m.momRate)}</td>
                <td class="right" style="color:#7a6cf0">${App.fmtMoney(m.totalVirtual)}</td>
                <td class="center">${m.recordCount}</td>
                <td title="${App.esc(m.remark || '')}" style="max-width:240px;overflow:hidden;text-overflow:ellipsis;color:var(--muted);font-size:12px">
                    ${App.esc(m.remark || '')}</td>
                <td class="center">
                    <button class="btn ghost sm" data-edit="${m.monthKey}">编辑</button>
                    <button class="btn ghost sm danger" data-del="${m.monthKey}">删除</button>
                </td>
            </tr>`).join('');

        body.querySelectorAll('[data-edit]').forEach(btn =>
            btn.addEventListener('click', () => openEditor(btn.dataset.edit)));
        body.querySelectorAll('[data-del]').forEach(btn =>
            btn.addEventListener('click', () => removeMonth(btn.dataset.del)));
    }

    async function removeMonth(monthKey) {
        if (!confirm('确定删除 ' + monthKey + ' 的盘点记录？该月全部科目余额会一并删除。')) return;
        try {
            await App.api('/api/months/' + monthKey, {method: 'DELETE'});
            App.toast('已删除 ' + monthKey);
            await loadList();
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    /* ---------------- 编辑弹窗 ---------------- */

    /** 全量科目（含停用），是否渲染由 buildForm 决定：停用但仍有余额的科目要保留 */
    async function ensureAccounts() {
        if (!state.accounts.length) {
            state.accounts = await App.api('/api/accounts');
        }
        return state.accounts;
    }

    /** 月份列表里紧邻 monthKey 之前的一期 */
    function prevMonthKey(monthKey) {
        let prev = null;
        state.months.forEach(m => {
            if (m.monthKey < monthKey) prev = m.monthKey;
        });
        return prev;
    }

    async function openEditor(monthKey) {
        try {
            const accounts = await ensureAccounts();
            state.editing = monthKey;
            let detail = null;
            let prevDetail = null;
            if (monthKey) {
                detail = await App.api('/api/months/' + monthKey);
                $('editorTitle').textContent = '编辑 ' + monthKey + ' 盘点';
                const prevKey = prevMonthKey(monthKey);
                if (prevKey) prevDetail = await App.api('/api/months/' + prevKey);
            } else {
                const target = App.currentMonth();
                $('editorTitle').textContent = '新增盘点';
                detail = await App.api('/api/months/template?before=' + target);
                // 沿用的那一期就是"上一期"，用于行内提示
                prevDetail = detail;
            }
            buildForm(accounts, detail, monthKey, prevDetail);
            $('editorMask').classList.add('show');
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    function buildForm(accounts, detail, monthKey, prevDetail) {
        const amountMap = new Map();
        if (detail && detail.records) {
            detail.records.forEach(r => amountMap.set(r.accountId, Number(r.amount)));
        }
        const prevMap = new Map();
        if (prevDetail && prevDetail.records) {
            prevDetail.records.forEach(r => prevMap.set(r.accountId, Number(r.amount)));
        }

        let month = monthKey || App.currentMonth();
        $('fMonth').value = month;
        $('fMonth').disabled = !!monthKey;
        $('fDate').value = monthKey && detail ? detail.snapshotDate : month + '-01';
        $('fRemark').value = monthKey && detail ? (detail.remark || '') : '';
        if (!monthKey && detail && detail.monthKey) {
            $('entryHint').textContent = '已沿用 ' + detail.monthKey + ' 的余额作为初值，可直接修改';
        } else {
            $('entryHint').textContent = '按科目填写当月余额，留空按 0 处理';
        }

        // 渲染范围：启用科目 + 已有余额的停用科目。
        // 停用科目若被直接隐藏，保存时会连同历史余额一起被清掉（净资产会凭空变化），
        // 因此保留为可编辑行并打上「停用」标记，不再使用时请把余额改为 0。
        const visible = accounts.filter(a =>
            a.enabled || (amountMap.has(a.id) && Number(amountMap.get(a.id) || 0) !== 0));

        const groups = new Map();
        visible.forEach(a => {
            if (!groups.has(a.categoryLabel)) groups.set(a.categoryLabel, []);
            groups.get(a.categoryLabel).push(a);
        });

        state.values = new Map();
        const order = ['银行卡', '第三方支付', '投资理财', '应收待收', '其他资产', '负债', '虚拟资产'];
        const keys = Array.from(groups.keys()).sort((a, b) => order.indexOf(a) - order.indexOf(b));

        $('entryHost').innerHTML = keys.map(cat => {
            const items = groups.get(cat);
            return `<div class="entry-group">
                <div class="eg-head"><span>${App.esc(cat)}</span>
                    <span style="font-weight:400;color:var(--muted)">${items.length} 个科目</span></div>
                <div class="eg-body">
                    ${items.map(a => {
                        const pv = prevMap.has(a.id) ? prevMap.get(a.id) : null;
                        const tag = a.enabled ? '' : ' <span class="tag grey">停用</span>';
                        return `<div class="entry-line">
                            <label title="${App.esc(a.name)}">${App.esc(a.name)}${tag}</label>
                            <div class="entry-right">
                                ${pv !== null ? `<span class="prev-hint" title="上一期（${App.esc(prevDetail.monthKey || '')}）余额">上期 ${App.fmtMoney(pv)}</span>` : ''}
                                <input type="number" step="0.01" data-account="${a.id}"
                                       data-nature="${a.nature}"
                                       value="${amountMap.has(a.id) ? amountMap.get(a.id) : ''}"
                                       placeholder="0.00">
                            </div>
                        </div>`;
                    }).join('')}
                </div>
            </div>`;
        }).join('');

        $('entryHost').querySelectorAll('input[data-account]').forEach(inp => {
            state.values.set(Number(inp.dataset.account), inp);
            inp.addEventListener('input', recalc);
        });
        recalc();
    }

    function recalc() {
        let asset = 0, liability = 0, virtual = 0;
        state.values.forEach((inp, id) => {
            const v = Number(inp.value) || 0;
            const nature = inp.dataset.nature;
            if (nature === 'LIABILITY') liability += Math.abs(v);
            else if (nature === 'VIRTUAL') virtual += v;
            else asset += v;
        });
        $('tAsset').textContent = App.fmtMoney(asset);
        $('tLiab').textContent = App.fmtMoney(liability);
        $('tNet').textContent = App.fmtMoney(asset - liability);
        $('tVirtual').textContent = App.fmtMoney(virtual);
        return {asset, liability, virtual};
    }

    async function save() {
        const month = $('fMonth').value;
        if (!month) {
            App.toast('请选择所属月份', true);
            return;
        }
        const records = [];
        state.values.forEach((inp, accountId) => {
            const raw = inp.value.trim();
            records.push({accountId: accountId, amount: raw === '' ? 0 : Number(raw)});
        });
        const payload = {
            monthKey: month,
            snapshotDate: $('fDate').value || (month + '-01'),
            remark: $('fRemark').value.trim(),
            records: records
        };
        const btn = $('btnSave');
        btn.disabled = true;
        try {
            if (state.editing) {
                await App.api('/api/months/' + state.editing, {method: 'PUT', body: payload});
                App.toast('已更新 ' + month + ' 盘点');
            } else {
                await App.api('/api/months', {method: 'POST', body: payload});
                App.toast('已保存 ' + month + ' 盘点');
            }
            closeEditor();
            await loadList();
        } catch (e) {
            App.toast(e.message, true);
        } finally {
            btn.disabled = false;
        }
    }

    function closeEditor() {
        $('editorMask').classList.remove('show');
        state.editing = null;
    }

    /* ---------------- 事件 ---------------- */

    $('btnNew').addEventListener('click', () => openEditor(null));
    $('btnClose').addEventListener('click', closeEditor);
    $('btnCancel').addEventListener('click', closeEditor);
    $('btnSave').addEventListener('click', save);
    $('editorMask').addEventListener('click', e => {
        if (e.target === $('editorMask')) closeEditor();
    });
    document.addEventListener('keydown', e => {
        if (e.key === 'Escape' && $('editorMask').classList.contains('show')) closeEditor();
    });

    $('fMonth').addEventListener('change', () => {
        const month = $('fMonth').value;
        if (month) $('fDate').value = month + '-01';
    });

    $('btnCopyPrev').addEventListener('click', async () => {
        try {
            const month = $('fMonth').value || App.currentMonth();
            const detail = await App.api('/api/months/template?before=' + month);
            if (!detail || !detail.records || !detail.records.length) {
                App.toast('没有可沿用的历史盘点', true);
                return;
            }
            const map = new Map(detail.records.map(r => [r.accountId, Number(r.amount)]));
            state.values.forEach((inp, id) => {
                if (map.has(id)) inp.value = map.get(id);
            });
            recalc();
            App.toast('已沿用 ' + detail.monthKey + ' 的余额');
        } catch (e) {
            App.toast(e.message, true);
        }
    });

    $('btnExportMatrix').addEventListener('click', () => {
        window.location.href = '/api/report/export/matrix';
    });

    loadList().then(() => {
        if (new URLSearchParams(location.search).get('new')) {
            openEditor(null);
        }
    });
})();
