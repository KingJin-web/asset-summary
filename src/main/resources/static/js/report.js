/* 明细报表：科目 × 月份矩阵 */
(function () {
    App.mountNav('report');

    const state = {data: null, hideZero: false};

    const NATURE_ORDER = ['资产', '负债', '虚拟资产'];

    async function load() {
        try {
            state.data = await App.api('/api/report/matrix');
            render();
        } catch (e) {
            App.toast(e.message, true);
        }
    }

    function render() {
        const d = state.data;
        const months = d.months || [];
        document.getElementById('matrixHint').textContent =
            months.length ? months.length + ' 个月份 · ' + d.rows.length + ' 个科目' : '';
        if (!months.length) {
            document.getElementById('matrixBody').innerHTML =
                '<tr><td><div class="empty">暂无数据</div></td></tr>';
            return;
        }

        document.getElementById('matrixHead').innerHTML = `
            <tr>
                <th style="min-width:130px">科目</th>
                ${months.map(m => `<th class="right">${m.slice(2)}</th>`).join('')}
                <th class="right">最新</th>
                <th class="right">较上次</th>
                <th class="right">区间最高</th>
            </tr>`;

        const rows = d.rows.filter(r => {
            if (!state.hideZero) return true;
            return Object.values(r.values || {}).some(v => Number(v) !== 0);
        });

        const groups = new Map();
        rows.forEach(r => {
            const key = r.natureLabel;
            if (!groups.has(key)) groups.set(key, []);
            groups.get(key).push(r);
        });

        // 分性质累计：资产 / 负债 / 虚拟资产各自小计。
        // 口径与看板一致：净资产 = 资产 − 负债，虚拟资产单独统计不进净值。
        const makeTotals = () => new Map(months.map(m => [m, 0]));
        const assetT = makeTotals(), liabT = makeTotals(), virtT = makeTotals();
        const bucket = r => r.nature === 'LIABILITY' ? liabT
            : (r.nature === 'VIRTUAL' ? virtT : assetT);

        const html = [];

        Array.from(groups.keys())
            .sort((a, b) => NATURE_ORDER.indexOf(a) - NATURE_ORDER.indexOf(b))
            .forEach(nature => {
                html.push(`<tr><td colspan="${months.length + 4}"
                    style="background:#fafbfe;font-weight:600;font-size:12px;color:var(--text-2)">
                    ${App.esc(nature)}</td></tr>`);
                groups.get(nature).forEach(r => {
                    html.push(`<tr>
                        <td><span title="${App.esc(r.categoryLabel)}">${App.esc(r.name)}</span>
                            <span class="tag grey" style="margin-left:6px">${App.esc(r.categoryLabel)}</span></td>
                        ${months.map(m => {
                        const v = r.values[m];
                        if (v === undefined || v === null) return '<td class="right flat">—</td>';
                        const n = Number(v);
                        bucket(r).set(m, bucket(r).get(m) + n);
                        return `<td class="right" style="${n === 0 ? 'color:var(--muted)' : ''}">${App.fmtNum(n)}</td>`;
                    }).join('')}
                        <td class="right"><b>${r.latest === null ? '—' : App.fmtNum(r.latest)}</b></td>
                        <td class="right ${App.toneClass(r.delta)}">${r.delta === null ? '—' : App.fmtSigned(r.delta)}</td>
                        <td class="right flat">${App.fmtNum(r.max)}</td>
                    </tr>`);
                });
                const t = nature === '负债' ? liabT : (nature === '虚拟资产' ? virtT : assetT);
                html.push(subtotalRow(nature + '小计', t, months, false));
            });

        // 净资产 = 资产小计 − 负债小计（与看板 / 月度列表同口径）
        const netT = makeTotals();
        months.forEach(m => netT.set(m, assetT.get(m) - liabT.get(m)));
        html.push(subtotalRow('净资产（资产 − 负债）', netT, months, true));

        document.getElementById('matrixBody').innerHTML = html.join('');
    }

    /** 小计 / 合计行：label + 各月合计 + 最新 + 较上次 */
    function subtotalRow(label, totals, months, strong) {
        const nets = months.map(m => Number(totals.get(m)) || 0);
        const latest = nets.length ? nets[nets.length - 1] : 0;
        const prev = nets.length > 1 ? nets[nets.length - 2] : null;
        const delta = prev === null ? null : latest - prev;
        const bold = strong ? 'font-weight:700;' : '';
        return `<tr style="background:#f7f9fd">
                <td style="${bold}color:var(--text-2)">${App.esc(label)}</td>
                ${nets.map(n => `<td class="right" style="${bold}">${App.fmtNum(n)}</td>`).join('')}
                <td class="right" style="${bold}">${App.fmtNum(latest)}</td>
                <td class="right ${App.toneClass(delta)}" style="${bold}">${delta === null ? '—' : App.fmtSigned(delta)}</td>
                <td></td>
            </tr>`;
    }

    document.getElementById('chkHideZero').addEventListener('change', e => {
        state.hideZero = e.target.checked;
        render();
    });

    document.getElementById('btnExportMatrix').addEventListener('click', () => {
        window.location.href = '/api/report/export/matrix';
    });

    load();
})();
