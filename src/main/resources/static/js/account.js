/* 账号安全页：展示登录信息、修改密码 */
(function () {
    App.mountNav('account');

    const form = document.getElementById('pwdForm');
    const curPwd = document.getElementById('curPwd');
    const newPwd = document.getElementById('newPwd');
    const newPwd2 = document.getElementById('newPwd2');
    const submitBtn = document.getElementById('pwdSubmit');
    const rules = document.getElementById('pwRules');

    function classesOf(value) {
        let count = 0;
        if (/[a-z]/.test(value)) count++;
        if (/[A-Z]/.test(value)) count++;
        if (/[0-9]/.test(value)) count++;
        if (/[^a-zA-Z0-9]/.test(value)) count++;
        return count;
    }

    function evaluate() {
        const next = newPwd.value;
        const current = curPwd.value;
        return {
            length: next.length >= 10 && next.length <= 64,
            classes: classesOf(next) >= 2,
            diff: next.length > 0 && next !== current,
            match: next.length > 0 && next === newPwd2.value
        };
    }

    function paintRules() {
        const state = evaluate();
        rules.querySelectorAll('li').forEach(function (li) {
            li.classList.toggle('ok', Boolean(state[li.dataset.rule]));
        });
        return state;
    }

    [curPwd, newPwd, newPwd2].forEach(function (input) {
        input.addEventListener('input', paintRules);
    });

    App.session().then(function (user) {
        if (!user) return;
        document.getElementById('accUsername').textContent = user.username;
        document.getElementById('accLastLogin').textContent = user.lastLoginAt || '本次为首次登录';
        document.getElementById('headSub').textContent = user.mustChangePassword
            ? '当前仍在使用初始密码，建议立即修改'
            : '修改登录密码';
    }).catch(function () {
        // 未登录由 App.session 统一跳转
    });

    form.addEventListener('submit', async function (event) {
        event.preventDefault();
        const state = paintRules();
        if (!state.diff) {
            App.toast('新密码不能与当前密码相同', true);
            return;
        }
        if (!state.length) {
            App.toast('新密码至少 10 位', true);
            return;
        }
        if (!state.classes) {
            App.toast('新密码需包含字母、数字、符号中的至少两类', true);
            return;
        }
        if (!state.match) {
            App.toast('两次输入的新密码不一致', true);
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = '保存中…';
        try {
            await App.api('/api/auth/password', {
                method: 'PUT',
                body: {currentPassword: curPwd.value, newPassword: newPwd.value}
            });
            form.reset();
            paintRules();
            App.toast('密码已更新');
            App.refreshUser();
        } catch (e) {
            App.toast(e.message, true);
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = '保存新密码';
        }
    });
})();
