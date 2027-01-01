const $ = selector => document.querySelector(selector);
const types = {LEAVE:'İzin', SALARY_ADVANCE:'Maaş avansı', SOFTWARE_LICENSE:'Yazılım lisansı', TECHNICAL_SUPPORT:'Teknik destek'};
const priorities = {MEDIUM:'Orta', LOW:'Düşük', HIGH:'Yüksek', URGENT:'Acil'};
const states = {DRAFT:'Taslak', IN_APPROVAL:'Onayda', APPROVED:'Onaylandı', REJECTED:'Reddedildi', CANCELLED:'İptal edildi'};
const labels = {...states, PENDING:'Bekliyor', CREATED:'Oluşturuldu', DELEGATED:'Devredildi',
    totalDays:'Gün sayısı', amount:'Tutar (TL)', softwareName:'Yazılım adı', description:'Açıklama'};
const escapeHtml = value => String(value ?? '').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
const options = map => Object.entries(map).map(([key,value]) => `<option value="${key}">${value}</option>`).join('');
const date = value => value ? new Date(value).toLocaleDateString('tr-TR',{day:'numeric',month:'short',year:'numeric'}) : '';
const dialog = $('#panel');
const drawer = $('#drawer');
const sidebar = $('#sidebar');
const compact = matchMedia('(max-width: 960px)');
const themeButton = $('#theme');
function updateTheme() {
    applyTheme();
    const dark = document.documentElement.dataset.theme === 'dark';
    themeButton.setAttribute('aria-pressed', dark);
    themeButton.title = dark ? 'Açık temaya geç' : 'Koyu temaya geç';
}
themeButton.onclick = () => {
    const dark = document.documentElement.dataset.theme === 'dark';
    localStorage.setItem('flowpilot.theme', dark ? 'light' : 'dark');
    updateTheme();
};
systemTheme.addEventListener('change', updateTheme);
window.addEventListener('storage', event => {
    if (event.key === 'flowpilot.theme') updateTheme();
});
updateTheme();
let token = sessionStorage.getItem('token'), queue = false, rows = [], revision = 0;
document.querySelectorAll('.logo').forEach(el => el.append($('#brand').content.cloneNode(true)));
$('#filter').innerHTML = '<option value="">Tüm durumlar</option>' + options(states);
$('#eye').onclick = () => {
    const visible = $('#password').type === 'password';
    $('#password').type = visible ? 'text' : 'password';
    $('#eye').setAttribute('aria-pressed',visible);
};

function layoutMenu() {
    drawer.close();
    if (compact.matches) $('header').append($('#bell'));
    else $('#sidebar nav').prepend($('#bell'));
    if (compact.matches) drawer.append(sidebar);
    else $('#workspace main').before(sidebar);
    if (!token) $('.welcome').prepend(themeButton);
    else if (compact.matches) $('header').append(themeButton);
    else $('#account').before(themeButton);
}
compact.addEventListener('change', layoutMenu);
$('#menu').onclick = () => drawer.showModal();
$('#hideMenu').onclick = () => drawer.close();
drawer.onclick = event => {
    if (event.target === drawer) drawer.close();
};
$('#collapse').onclick = () => {
    const folded = $('#workspace').classList.toggle('folded');
    $('#collapse').setAttribute('aria-expanded', !folded);
    $('#collapse').setAttribute('aria-label', folded ? 'Menüyü genişlet' : 'Menüyü daralt');
};

function session(message = '') {
    layoutMenu();
    inbox.session(token);
    $('#gate').hidden = !!token;
    $('#workspace').hidden = !token;
    $('#login [role=alert]').textContent = message;
    $('#account').textContent = sessionStorage.getItem('email');
    if (token) switchView(false);
}

function logout(message) {
    revision++;
    setPendingCount(null);
    token = null;
    rows = [];
    for (const key of ['email','token']) sessionStorage.removeItem(key);
    dialog.close();
    $('#list').replaceChildren();
    $('#content').replaceChildren();
    session(message);
}
$('#logout').onclick = () => {
    drawer.close();
    openPanel('Çıkış yapmak istediğinize emin misiniz?', `
        <div class="line">
            <button id="cancelLogout" autofocus>İptal</button>
            <button id="confirmLogout" class="primary">Çıkış yap</button>
        </div>`);
    $('#cancelLogout').onclick = () => dialog.close();
    $('#confirmLogout').onclick = () => logout('');
};

async function api(path, data) {
    const headers = {};
    if (token) headers.Authorization = 'Bearer ' + token;
    if (data) headers['Content-Type'] = 'application/json';
    const response = await fetch('/api/' + path, {
        method:data ? 'POST':'GET', headers, body:JSON.stringify(data)
    });
    if (response.status === 401 && token && headers.Authorization === 'Bearer ' + token) logout('Oturumunuz sona erdi. Lütfen yeniden giriş yapın.');
    const json = response.headers.get('content-type')?.includes('json');
    const result = json ? await response.json() : await response.text();
    if (!response.ok) throw Error(result?.message || 'İşlem tamamlanamadı. Tekrar deneyin.');
    return result;
}
const errorText = error => error instanceof TypeError ? 'Sunucuya ulaşılamadı. Tekrar deneyin.' : error.message;

async function run(container, action) {
    const alert = container.querySelector('[role=alert]');
    alert.textContent = '';
    const buttons = container.querySelectorAll('button');
    buttons.forEach(button => button.disabled = true);
    try { await action(); }
    catch (error) { alert.textContent = errorText(error); }
    finally { buttons.forEach(button => button.disabled = false); }
}

$('#login').onsubmit = event => {
    event.preventDefault();
    const form = event.target;
    run(form, async () => {
        const credentials = Object.fromEntries(new FormData(form));
        token = (await api('auth/login', credentials)).accessToken;
        sessionStorage.setItem('token',token);
        sessionStorage.setItem('email',credentials.email);
        form.reset();
        if ($('#password').type === 'text') {
            $('#password').type = 'password';
            $('#eye').setAttribute('aria-pressed',false);
        }
        session();
    });
};

function switchView(showQueue) {
    drawer.close();
    $('#viewTitle').textContent = showQueue ? 'Onayımı bekleyenler' : 'Taleplerim';
    window.scrollTo(0, 0);
    queue = showQueue;
    $('#mine').setAttribute('aria-pressed',!queue);
    $('#pending').setAttribute('aria-pressed',queue);
    $('#filter').hidden = queue;
    $('#search').value = $('#filter').value = '';
    refresh();
}

function setPendingCount(steps) {
    const count = steps ? new Set(steps.map(step => step.requestId)).size : null;
    const badge = $('#pendingCount');
    badge.hidden = count === null;
    badge.textContent = count ?? '';
    badge.classList.toggle('empty', count === 0);
    const label = count === null ? 'Onayımı bekleyenler' : `Onayımı bekleyenler: ${count} talep`;
    $('#pending').title = label;
    $('#pending').setAttribute('aria-label', label);
}

async function refresh(message = '', background = false) {
    const current = ++revision;
    if (!background) {
        rows = null;
        $('#notice').textContent = message;
        $('#list').innerHTML = '<p>Yükleniyor…</p>';
    }
    try {
        const pending = api('approvals/pending');
        pending.then(steps => {
            if (current === revision) setPendingCount(steps);
        }, () => {
            if (current === revision) setPendingCount(null);
        });
        const data = await (queue ? pending : api('requests/my-requests'));
        if (current !== revision) return;
        rows = data;
        render();
    } catch (error) {
        if (current === revision) $('#list').innerHTML = `<p>${escapeHtml(errorText(error))} Yenile düğmesini kullanın.</p>`;
    }
}

function render() {
    if (!rows) return;
    const term = $('#search').value.trim().toLocaleLowerCase('tr');
    const status = $('#filter').value;
    const list = $('#list');
    list.replaceChildren();
    for (const row of rows) {
        const id = row.requestId ?? row.id;
        const info = queue ? row.requesterName : priorities[row.priority] + ' öncelik';
        const title = types[row.requestType];
        if (status && row.status !== status) continue;
        if (!`#${id} ${title} ${info}`.toLocaleLowerCase('tr').includes(term)) continue;
        const button = document.createElement('button');
        button.className = 'row';
        button.innerHTML = `<span>${title}<small>#${id} · ${escapeHtml(info)}</small></span>
            <small>${date(row.requestCreatedAt ?? row.createdAt)}</small>
            <span class="badge ${row.status}">${labels[row.status]}</span><b>›</b>`;
        button.onclick = () => showDetails(id,row.stepId);
        list.append(button);
    }
    if (!list.childElementCount) {
        const empty = queue ? 'Onayınızı bekleyen talep yok.' : 'Henüz talebiniz yok. Yeni talep ile başlayın.';
        list.innerHTML = '<p>' + (term || status ? 'Eşleşen talep bulunamadı.' : empty) + '</p>';
    }
}
$('#mine').onclick = () => switchView(false);
$('#pending').onclick = () => switchView(true);
$('#search').oninput = $('#filter').onchange = render;
$('#refresh').onclick = () => refresh();

function openPanel(title, html) {
    $('dialog h2').textContent = title;
    $('dialog [role=alert]').textContent = '';
    $('#content').innerHTML = html;
    dialog.showModal();
}
$('#close').onclick = () => dialog.close();
dialog.oncancel = event => { if ($('#close').disabled) event.preventDefault(); };
function finish(message) {
    dialog.close();
    $('#filter').value = $('#search').value = '';
    refresh(message);
}

$('#create').onclick = () => {
    openPanel('Yeni talep', `<form>
        <label>Talep türü<select name="requestType">${options(types)}</select></label>
        <div id="extra"></div>
        <label>Öncelik<select name="priority">${options(priorities)}</select></label>
        <label>Açıklama<textarea rows="3" name="description"></textarea></label>
        <button class="primary">Taslak kaydet</button></form>`);
    const form = $('dialog form');
    const fields = {
        LEAVE:['totalDays','type="number" min="1" max="2147483647"'],
        SALARY_ADVANCE:['amount','type="number" min="0.01" step="0.01"'],
        SOFTWARE_LICENSE:['softwareName','type="text" pattern=".*\\S.*"']
    };
    function update() {
        const field = fields[form.requestType.value];
        form.description.required = !field;
        $('#extra').innerHTML = field ? `<label>${labels[field[0]]}<input required name="${field[0]}" ${field[1]}></label>` : '';
    }
    form.requestType.onchange = update;
    update();
    form.onsubmit = event => {
        event.preventDefault();
        const {requestType,priority,...details} = Object.fromEntries(new FormData(form));
        if (!details.description.trim()) {
            if (form.description.required) {
                form.description.value = '';
                return form.reportValidity();
            }
            delete details.description;
        }
        run(dialog,async () => {
            const draft = await api('requests',{requestType,priority,details});
            if (queue) switchView(false);
            else refresh();
            display(draft,[],null,'Taslak kaydedildi');
        });
    };
};

function showDetails(id, stepId) {
    openPanel('Talep #' + id,'<p>Yükleniyor…</p>');
    run(dialog,async () => {
        const request = await api('requests/' + id);
        display(request,await api('approvals/requests/' + id + '/history'),stepId);
    });
}

function display(request, history, stepId, title) {
    const {id, requestType, employeeName, priority, status, details, steps} = request;
    const canCancel = !stepId && ['DRAFT','IN_APPROVAL'].includes(status);
    const canDecide = stepId && status === 'IN_APPROVAL';
    const fields = {
        'Talep türü':types[requestType], 'Talep sahibi':employeeName,
        'Durum':states[status], 'Öncelik':priorities[priority], ...details
    };
    const stepList = (steps || []).sort((a,b) => a.stepOrder-b.stepOrder).map(step =>
        `<article>${step.stepOrder}. ${escapeHtml(step.assignedEmployeeName || step.assignedRoleName)} · ${labels[step.status]}</article>`).join('');
    const log = history.map(item => `<article>${escapeHtml(item.employeeName)} · ${labels[item.action]}
        <small>${date(item.actionDate)} ${escapeHtml(item.description)}</small></article>`).join('');
    openPanel(title || 'Talep #' + id,`
        <dl>${Object.entries(fields).map(([key,value]) =>
            `<dt>${escapeHtml(labels[key] ?? key)}</dt><dd>${escapeHtml(value)}</dd>`).join('')}</dl>
        ${stepList ? '<h3>Onay adımları</h3>' + stepList : ''}
        ${log ? '<h3>İşlem geçmişi</h3>' + log : ''}
        ${canCancel ? `<div class="line request-actions">
            <button class="danger" id="cancelRequest">Talebi iptal et</button>
            ${status === 'DRAFT' ? '<button class="primary" id="submit">Onaya gönder</button>' : ''}
        </div>` : ''}
        ${canDecide ? `<form id="decision">
            <label>Karar notu<textarea name="description" placeholder="Ret için zorunlu"></textarea></label>
            <div class="line"><button class="danger" value="reject">Reddet</button>
            <button class="primary" value="approve">Onayla</button></div></form>` : ''}`);
    if ($('#submit')) $('#submit').onclick = () => run(dialog,async () => {
        await api('requests/' + id + '/submit',{});
        finish('Talep onaya gönderildi.');
    });
    if (canCancel) $('#cancelRequest').onclick = () => {
        openPanel('Talep #' + id + ' iptal edilsin mi?', `
            <p>${status === 'IN_APPROVAL' ? 'Bekleyen onay adımları kapatılacak. ' : ''}Bu işlem geri alınamaz.</p>
            <div class="line request-actions">
                <button id="keepRequest" autofocus>Vazgeç</button>
                <button class="danger" id="confirmCancel">Talebi iptal et</button>
            </div>`);
        $('#keepRequest').onclick = () => display(request, history, stepId, title);
        $('#confirmCancel').onclick = () => run(dialog, async () => {
            await api('requests/' + id + '/cancel',{});
            finish('Talep #' + id + ' iptal edildi.');
        });
    };
    if (canDecide) $('#decision').onsubmit = event => {
        event.preventDefault();
        const action = event.submitter.value;
        const description = event.target.description.value.trim();
        run(dialog,async () => {
            if (action === 'reject' && !description) throw Error('Lütfen ret gerekçesini yazın.');
            await api(`approvals/${stepId}/${action}`,{description});
            finish(action === 'approve' ? 'Talep adımı onaylandı.' : 'Talep reddedildi.');
        });
    };
}
const inbox = createInbox();
session();
