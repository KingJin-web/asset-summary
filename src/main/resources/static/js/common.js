/* 公共工具：登录态、接口请求、格式化、侧边栏 */
(function () {
    const NAV = [
        {key: 'dashboard', href: 'index.html', icon: '◎', label: '总览看板'},
        {key: 'months', href: 'months.html', icon: '▤', label: '月度盘点'},
        {key: 'report', href: 'report.html', icon: '▦', label: '明细报表'},
        {key: 'accounts', href: 'accounts.html', icon: '⚙', label: '科目管理'},
        {key: 'data', href: 'data.html', icon: '⇅', label: '数据导入导出'}
    ];

    /* ---------- 登录态与 CSRF ---------- */

    let sessionCache = null;

    function readCookie(name) {
        const match = document.cookie.match(new RegExp('(?:^|;\\s*)' + name + '=([^;]*)'));
        return match ? decodeURIComponent(match[1]) : '';
    }

    function csrfToken() {
        return readCookie('XSRF-TOKEN');
    }

    function goLogin() {
        if (location.pathname.endsWith('login.html')) return;
        const here = location.pathname + location.search;
        location.replace('/login.html?redirect=' + encodeURIComponent(here));
    }

    async function session(force) {
        if (sessionCache && !force) return sessionCache;
        const res = await fetch('/api/auth/session', {credentials: 'same-origin'});
        if (!res.ok) {
            goLogin();
            return null;
        }
        const json = await res.json();
        sessionCache = json && json.data ? json.data : null;
        if (!sessionCache) {
            goLogin();
            return null;
        }
        return sessionCache;
    }

    async function logout() {
        try {
            await fetch('/api/auth/logout', {
                method: 'POST',
                credentials: 'same-origin',
                headers: {'X-XSRF-TOKEN': csrfToken()}
            });
        } catch (e) {
            // 网络异常时也继续跳转，服务端会话仍会在超时后失效
        }
        sessionCache = null;
        location.replace('/login.html');
    }

    function bindLogout() {
        document.querySelectorAll('[data-logout]').forEach(function (btn) {
            btn.onclick = function () {
                btn.disabled = true;
                logout();
            };
        });
    }

    /* ---------- 接口请求 ---------- */

    async function api(path, options) {
        const opt = Object.assign({credentials: 'same-origin'}, options || {});
        opt.headers = Object.assign({}, opt.headers || {});

        const method = (opt.method || 'GET').toUpperCase();
        if (method !== 'GET') {
            const token = csrfToken();
            if (token) {
                opt.headers['X-XSRF-TOKEN'] = token;
            }
        }
        if (opt.body && typeof opt.body !== 'string') {
            // FormData 交给浏览器自己生成带 boundary 的 Content-Type，不能手动设
            if (typeof FormData !== 'undefined' && opt.body instanceof FormData) {
                delete opt.headers['Content-Type'];
            } else {
                opt.headers['Content-Type'] = 'application/json';
                opt.body = JSON.stringify(opt.body);
            }
        }

        const res = await fetch(path, opt);
        if (res.status === 401) {
            goLogin();
            throw new Error('登录状态已失效，正在跳转登录页');
        }

        let json = null;
        try {
            json = await res.json();
        } catch (e) {
            throw new Error('服务返回异常（HTTP ' + res.status + '）');
        }
        if (!res.ok || (json && json.code !== 0)) {
            if (res.status === 403) {
                throw new Error('页面已过期，请刷新后重试');
            }
            throw new Error((json && json.message) || ('请求失败 HTTP ' + res.status));
        }
        return json.data;
    }

    /* ---------- 侧边栏 ---------- */

    function mountNav(active) {
        const host = document.getElementById('sidebar');
        if (!host) return;
        host.innerHTML = `
            <div class="brand">
                <div class="brand-mark">资</div>
                <div class="brand-text">
                    <b>月度资产汇总</b>
                    <span>Asset Summary</span>
                </div>
            </div>
            ${NAV.map(n => `<a class="nav-item ${n.key === active ? 'active' : ''}" href="${n.href}">
                <span class="ico">${n.icon}</span>${n.label}</a>`).join('')}
            <div class="side-foot">
                数据口径与原表格一致<br>净资产 = 实际财产 − 负债
            </div>
            <div class="side-user" id="sideUser"></div>`;
        session().then(renderUser).catch(function () {
            // 未登录时 session() 内部已触发跳转，这里无需处理
        });
    }

    function renderUser(user) {
        if (!user) return;
        const name = user.displayName || user.username || '账号';
        const initial = String(name).trim().slice(0, 1).toUpperCase() || '账';
        const last = user.lastLoginAt ? '上次登录 ' + user.lastLoginAt.slice(5, 16) : '首次登录';

        const host = document.getElementById('sideUser');
        if (host) {
            host.innerHTML = `
                ${user.mustChangePassword
                ? '<div class="pwd-alert">仍在使用初始密码 <a href="account.html">去修改</a></div>'
                : ''}
                <div class="su-head">
                    <div class="avatar">${esc(initial)}</div>
                    <div class="who">
                        <b>${esc(name)}</b>
                        <span>${esc(last)}</span>
                    </div>
                </div>
                <div class="su-acts">
                    <a class="btn sm" href="account.html">修改密码</a>
                    <button class="btn sm" type="button" data-logout>退出</button>
                </div>`;
        }
        mountMobileUser(name);
        bindLogout();
    }

    /** 手机上侧边栏整体隐藏，单独挂一个悬浮胶囊保留改密 / 退出入口 */
    function mountMobileUser(name) {
        if (document.getElementById('mobileUser')) return;
        const el = document.createElement('div');
        el.id = 'mobileUser';
        el.className = 'mobile-user';
        el.innerHTML = `<b>${esc(name)}</b><a href="account.html">改密</a>
            <button type="button" data-logout>退出</button>`;
        document.body.appendChild(el);
    }

    /* ---------- 格式化 ---------- */

    const moneyFmt = new Intl.NumberFormat('zh-CN', {minimumFractionDigits: 2, maximumFractionDigits: 2});

    function fmtMoney(v, withSymbol) {
        if (v === null || v === undefined || v === '') return '—';
        const n = Number(v);
        if (isNaN(n)) return '—';
        return (withSymbol === false ? '' : '¥') + moneyFmt.format(n);
    }

    function fmtNum(v, digits) {
        if (v === null || v === undefined || v === '') return '—';
        const n = Number(v);
        if (isNaN(n)) return '—';
        return n.toLocaleString('zh-CN', {
            minimumFractionDigits: digits === undefined ? 2 : digits,
            maximumFractionDigits: digits === undefined ? 2 : digits
        });
    }

    function fmtSigned(v) {
        if (v === null || v === undefined || v === '') return '—';
        const n = Number(v);
        if (isNaN(n)) return '—';
        const sign = n > 0 ? '+' : (n < 0 ? '−' : '');
        return sign + '¥' + moneyFmt.format(Math.abs(n));
    }

    function fmtPct(v, withSign) {
        if (v === null || v === undefined || v === '') return '—';
        const n = Number(v);
        if (isNaN(n)) return '—';
        const sign = withSign === false ? '' : (n > 0 ? '+' : (n < 0 ? '−' : ''));
        return sign + Math.abs(n).toFixed(2) + '%';
    }

    /** 涨红跌绿（国内习惯），0 为灰 */
    function toneClass(v) {
        const n = Number(v);
        if (!n) return 'flat';
        return n > 0 ? 'up' : 'down';
    }

    function esc(s) {
        return String(s === null || s === undefined ? '' : s)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    let toastTimer = null;

    function toast(message, isError) {
        let el = document.getElementById('toast');
        if (!el) {
            el = document.createElement('div');
            el.id = 'toast';
            el.className = 'toast';
            document.body.appendChild(el);
        }
        el.textContent = message;
        el.className = 'toast show' + (isError ? ' err' : '');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(() => {
            el.className = 'toast' + (isError ? ' err' : '');
        }, 2600);
    }

    function currentMonth() {
        const d = new Date();
        return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
    }

    function shiftMonth(monthKey, delta) {
        const [y, m] = monthKey.split('-').map(Number);
        const d = new Date(y, m - 1 + delta, 1);
        return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
    }

    /** 重新拉取登录态并刷新侧边栏（改密后用于消除"初始密码"提示） */
    function refreshUser() {
        return session(true).then(renderUser).catch(function () {
            return null;
        });
    }

    window.App = {
        api, mountNav, session, logout, csrfToken, goLogin, refreshUser,
        fmtMoney, fmtNum, fmtSigned, fmtPct, toneClass, esc, toast,
        currentMonth, shiftMonth
    };
})();
