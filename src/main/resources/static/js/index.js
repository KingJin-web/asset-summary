/* 总览看板 */
(function () {
    App.mountNav('dashboard');

    const state = {data: null, trendChart: null, compoChart: null};

    const PALETTE = ['#2b5cff', '#4f9df7', '#17a673', '#f0b072', '#7a6cf0',
        '#e05c8a', '#38b2ac', '#c47d00', '#8a94a6', '#5b6675'];

    async function load() {
        try {
            const data = await App.api('/api/dashboard');
            state.data = data;
            renderHead(data);
            renderKpi(data);
            renderTrend(data);
            renderComposition(data);
            renderMovers(data);
            renderLiabilities(data);
        } catch (e) {
            App.toast(e.message, true);
            document.getElementById('headSub').textContent = '数据加载失败：' + e.message;
        }
    }

    function renderHead(d) {
        const sub = document.getElementById('headSub');
        if (!d.latest) {
            sub.textContent = '还没有任何盘点记录，先录入一次盘点开始吧。';
            return;
        }
        let text = '最新盘点 ' + d.latest.monthKey + '（' + d.latest.snapshotDate +
            '）· 共 ' + d.months.length + ' 期记录';
        if (d.missingMonths && d.missingMonths.length) {
            text += ' · 缺 ' + d.missingMonths.join('、');
        }
        sub.textContent = text;
    }

    function renderKpi(d) {
        const host = document.getElementById('kpis');
        if (!d.latest) {
            host.innerHTML = '<div class="card" style="grid-column:1/-1"><div class="empty">暂无数据</div></div>';
            return;
        }
        const momTone = App.toneClass(d.momDelta);
        const momHtml = d.previous
            ? `<span class="${momTone}">${App.fmtSigned(d.momDelta)}（${App.fmtPct(d.momRate)}）</span>
               <span>对比 ${d.previous.monthKey}</span>`
            : '<span class="flat">首期记录，无环比</span>';

        host.innerHTML = `
            <div class="kpi net">
                <div class="kpi-label">净资产</div>
                <div class="kpi-value">${App.fmtMoney(d.netAsset)}</div>
                <div class="kpi-sub">${momHtml}</div>
            </div>
            <div class="kpi">
                <div class="kpi-label">实际财产合计</div>
                <div class="kpi-value">${App.fmtMoney(d.totalAsset)}</div>
                <div class="kpi-sub"><span>${d.latest.recordCount} 个科目余额</span></div>
            </div>
            <div class="kpi liability">
                <div class="kpi-label">负债合计</div>
                <div class="kpi-value">${App.fmtMoney(d.totalLiability)}</div>
                <div class="kpi-sub"><span>${Number(d.totalAsset) > 0
            ? '占实际财产 ' + (d.totalLiability / d.totalAsset * 100).toFixed(1) + '%'
            : '无资产基数'}</span></div>
            </div>
            <div class="kpi virtual">
                <div class="kpi-label">虚拟资产（话费 / 卡券）</div>
                <div class="kpi-value">${App.fmtMoney(d.totalVirtual)}</div>
                <div class="kpi-sub"><span>含虚拟资产口径 ${App.fmtMoney(d.netWithVirtual)}</span></div>
            </div>`;
    }

    function renderTrend(d) {
        const chart = state.trendChart || echarts.init(document.getElementById('trendChart'));
        state.trendChart = chart;
        const months = d.trend.map(t => t.month);
        const hint = document.getElementById('trendHint');
        if (hint) {
            const first = d.trend[0], last = d.trend[d.trend.length - 1];
            const diff = Number(last.netAsset) - Number(first.netAsset);
            hint.innerHTML = d.trend.length > 1
                ? `区间累计 <span class="${App.toneClass(diff)}">${App.fmtSigned(diff)}</span>`
                : '';
        }
        const start = d.trend.length ? Number(d.trend[0].netAsset) : 0;

        chart.setOption({
            grid: {left: 8, right: 16, top: 34, bottom: 6, containLabel: true},
            tooltip: {
                trigger: 'axis',
                backgroundColor: 'rgba(27,36,52,.94)',
                borderWidth: 0,
                textStyle: {color: '#fff', fontSize: 12},
                axisPointer: {type: 'line', lineStyle: {color: '#c9d3e4'}},
                valueFormatter: v => App.fmtMoney(v)
            },
            legend: {
                right: 0, top: 0, icon: 'roundRect', itemWidth: 8, itemHeight: 8,
                textStyle: {color: '#5b6675', fontSize: 11.5}
            },
            xAxis: {
                type: 'category',
                data: months,
                boundaryGap: false,
                axisLine: {lineStyle: {color: '#e8ecf3'}},
                axisTick: {show: false},
                axisLabel: {color: '#8a94a6', fontSize: 11, formatter: v => v.slice(2)}
            },
            yAxis: {
                type: 'value',
                scale: true,
                axisLabel: {
                    color: '#8a94a6', fontSize: 11,
                    formatter: v => v >= 10000 ? (v / 10000).toFixed(1) + '万' : v
                },
                splitLine: {lineStyle: {color: '#f1f4f9'}}
            },
            series: [
                {
                    name: '净资产', type: 'line', smooth: true, symbol: 'circle', symbolSize: 6,
                    data: d.trend.map(t => Number(t.netAsset)),
                    lineStyle: {width: 2.6, color: '#2b5cff'},
                    itemStyle: {color: '#2b5cff', borderColor: '#fff', borderWidth: 1.5},
                    areaStyle: {
                        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                            {offset: 0, color: 'rgba(43,92,255,.20)'},
                            {offset: 1, color: 'rgba(43,92,255,0)'}
                        ])
                    },
                    markLine: start ? {
                        silent: true,
                        symbol: 'none',
                        label: {show: false},
                        lineStyle: {type: 'dashed', color: '#c9d3e4'},
                        data: [{yAxis: start}]
                    } : undefined
                },
                {
                    name: '实际财产', type: 'line', smooth: true, symbol: 'none',
                    data: d.trend.map(t => Number(t.totalAsset)),
                    lineStyle: {width: 1.6, color: '#17a673'}
                },
                {
                    name: '负债', type: 'line', smooth: true, symbol: 'none',
                    data: d.trend.map(t => Number(t.totalLiability)),
                    lineStyle: {width: 1.6, color: '#e08a3c', type: 'dashed'}
                }
            ]
        }, true);
    }

    function renderComposition(d) {
        const chart = state.compoChart || echarts.init(document.getElementById('compoChart'));
        state.compoChart = chart;
        const items = d.composition || [];
        document.getElementById('compoHint').textContent =
            items.length ? items.length + ' 个分类' : '';
        if (!items.length) {
            chart.clear();
            return;
        }
        chart.setOption({
            color: PALETTE,
            tooltip: {
                trigger: 'item',
                backgroundColor: 'rgba(27,36,52,.94)',
                borderWidth: 0,
                textStyle: {color: '#fff', fontSize: 12},
                formatter: p => `${p.name}<br/>${App.fmtMoney(p.value)} · ${p.percent.toFixed(1)}%`
            },
            legend: {
                bottom: 0, icon: 'circle', itemWidth: 8, itemHeight: 8,
                textStyle: {color: '#5b6675', fontSize: 11.5}
            },
            series: [{
                type: 'pie',
                radius: ['52%', '74%'],
                center: ['50%', '44%'],
                avoidLabelOverlap: true,
                itemStyle: {borderColor: '#fff', borderWidth: 2.5},
                label: {
                    show: true, position: 'center', formatter: () => '实际财产\n' + App.fmtMoney(d.totalAsset),
                    fontSize: 13, lineHeight: 20, color: '#1b2434', fontWeight: 600
                },
                emphasis: {label: {show: true}, scaleSize: 4},
                labelLine: {show: false},
                data: items.map(i => ({name: i.label, value: Number(i.amount)}))
            }]
        }, true);
    }

    function renderMovers(d) {
        const host = document.getElementById('moverList');
        const movers = (d.movers || []).filter(m => Number(m.delta) !== 0);
        document.getElementById('moverHint').textContent = d.previous
            ? d.previous.monthKey + ' → ' + d.latest.monthKey : '无对比期';
        if (!movers.length) {
            host.innerHTML = '<div class="empty">与上次盘点相比没有变化</div>';
            return;
        }
        host.innerHTML = movers.map((m, i) => `
            <div class="rank-item">
                <div class="rank-idx">${i + 1}</div>
                <div class="rank-main">
                    <div class="rank-name">${App.esc(m.name)}
                        <span class="tag">${App.esc(m.categoryLabel)}</span></div>
                    <div class="rank-sub">${App.fmtMoney(m.previous)} → ${App.fmtMoney(m.current)}</div>
                </div>
                <div class="rank-delta ${App.toneClass(m.delta)}">${App.fmtSigned(m.delta)}</div>
            </div>`).join('');
    }

    function renderLiabilities(d) {
        const host = document.getElementById('liabList');
        const items = d.liabilityComposition || [];
        document.getElementById('liabHint').textContent = App.fmtMoney(d.totalLiability);
        if (!items.length) {
            host.innerHTML = '<div class="empty">本月没有负债记录</div>';
            return;
        }
        const max = Math.max.apply(null, items.map(i => Number(i.amount))) || 1;
        host.innerHTML = items.map(i => `
            <div class="bar-row">
                <div>${App.esc(i.label)}</div>
                <div class="bar-track"><div class="bar-fill" style="width:${Math.max(3, Number(i.amount) / max * 100)}%"></div></div>
                <div class="bar-val">${App.fmtMoney(i.amount)}</div>
            </div>`).join('');
    }

    document.getElementById('btnExportSummary').addEventListener('click', () => {
        window.location.href = '/api/report/export/summary';
    });

    document.getElementById('btnNewMonth').addEventListener('click', () => {
        window.location.href = 'months.html?new=1';
    });

    window.addEventListener('resize', () => {
        if (state.trendChart) state.trendChart.resize();
        if (state.compoChart) state.compoChart.resize();
    });

    load();
})();
