/* 登录页：账号密码登录（服务端 Session） */
(function () {
    const form = document.getElementById('loginForm');
    const usernameInput = document.getElementById('username');
    const passwordInput = document.getElementById('password');
    const errorBox = document.getElementById('loginError');
    const submitBtn = document.getElementById('loginBtn');

    function readCookie(name) {
        const match = document.cookie.match(new RegExp('(?:^|;\\s*)' + name + '=([^;]*)'));
        return match ? decodeURIComponent(match[1]) : '';
    }

    /** 登录后要回到的页面，只接受站内路径，避免被构造成跳转到外部站点 */
    function redirectTarget() {
        const raw = new URLSearchParams(location.search).get('redirect');
        if (raw && raw.startsWith('/') && !raw.startsWith('//') && !raw.startsWith('/login.html')) {
            return raw;
        }
        return '/index.html';
    }

    function showError(message) {
        errorBox.textContent = message;
        errorBox.hidden = false;
    }

    function clearError() {
        errorBox.hidden = true;
        errorBox.textContent = '';
    }

    /** CSRF 令牌放在 Cookie 里，首次访问可能还没下发，先探一次登录态拿到它 */
    async function ensureToken() {
        let token = readCookie('XSRF-TOKEN');
        if (!token) {
            await fetch('/api/auth/session', {credentials: 'same-origin'});
            token = readCookie('XSRF-TOKEN');
        }
        return token;
    }

    async function alreadySignedIn() {
        try {
            const res = await fetch('/api/auth/session', {credentials: 'same-origin'});
            if (!res.ok) return false;
            const json = await res.json();
            return Boolean(json && json.code === 0 && json.data);
        } catch (e) {
            return false;
        }
    }

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
        clearError();

        const username = usernameInput.value.trim();
        const password = passwordInput.value;
        if (!username || !password) {
            showError('请输入账号和密码');
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = '登录中…';
        try {
            const token = await ensureToken();
            const res = await fetch('/api/auth/login', {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
                    'X-XSRF-TOKEN': token
                },
                body: new URLSearchParams({username: username, password: password}).toString()
            });

            let json = null;
            try {
                json = await res.json();
            } catch (e) {
                json = null;
            }

            if (res.ok && json && json.code === 0) {
                location.replace(redirectTarget());
                return;
            }
            if (res.status === 403) {
                showError('页面已过期，请刷新后重新登录');
            } else {
                showError((json && json.message) || '账号或密码不正确');
            }
        } catch (e) {
            showError('无法连接服务器，请检查网络');
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = '登录';
        }
    });

    usernameInput.addEventListener('input', clearError);
    passwordInput.addEventListener('input', clearError);

    alreadySignedIn().then(function (signedIn) {
        if (signedIn) {
            location.replace(redirectTarget());
        }
    });
})();
