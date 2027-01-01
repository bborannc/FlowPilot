function createInbox() {
    const panel = $('#inbox');
    const bell = $('#bell');
    const toast = $('#toast');
    const list = $('#messages');
    let connection, toastTimer, retryTimer, generation = 0;
    let items = [], newest = null;

    function badge(count) {
        $('#unread').hidden = count === 0;
        $('#unread').textContent = count;
        bell.title = count ? `Bildirimler · ${count} okunmamış` : 'Bildirimler';
        bell.setAttribute('aria-label', bell.title);
        $('#inboxSummary').textContent = count ? `${count} okunmamış` : 'Okunmamış bildirim yok';
        $('#readAll').disabled = !count;
    }

    function timeLabel(value) {
        const minutes = Math.floor((Date.now() - Date.parse(value)) / 60000);
        if (minutes < 1) return 'Az önce';
        if (minutes < 60) return minutes + ' dk önce';
        if (minutes < 1440) return Math.floor(minutes / 60) + ' saat önce';
        return date(value);
    }

    function renderInbox() {
        list.replaceChildren();
        if (!items.length) list.innerHTML = '<p>Henüz bildiriminiz yok.</p>';
        for (const item of items) {
            const card = document.createElement(item.read ? 'div' : 'button');
            card.className = item.read ? 'message' : 'message new';
            card.dataset.kind = item.kind;
            if (!item.read) {
                card.type = 'button';
                card.title = 'Okundu işaretle';
                card.onclick = () => markRead(card, item.id);
            }
            const message = document.createElement('span');
            message.textContent = item.message;
            const info = document.createElement('small');
            info.textContent = `#${item.requestId} · ${timeLabel(item.createdAt)}${item.read ? '' : ' · Okunmadı'}`;
            info.title = new Date(item.createdAt).toLocaleString('tr-TR');
            card.append(message, info);
            list.append(card);
        }
    }

    async function markRead(card, id) {
        const current = connection;
        card.disabled = true;
        try {
            await api('notifications/' + id + '/read', {});
            if (current === connection) await load();
        } catch (error) {
            if (current !== connection) return;
            card.disabled = false;
            $('#inboxError').textContent = errorText(error);
        }
    }

    function announce(item) {
        clearTimeout(toastTimer);
        toast.textContent = `#${item.requestId} · ${item.message}`;
        toast.hidden = false;
        toastTimer = setTimeout(() => toast.hidden = true, 5500);
    }

    async function load(older = false) {
        const request = ++generation;
        const before = older && items.at(-1)?.id;
        $('#older').disabled = true;
        try {
            const data = await api('notifications' + (before ? '?before=' + before : ''));
            if (request !== generation) return;
            $('#inboxError').textContent = '';
            badge(data.unread);
            if (!before) {
                const first = data.items[0];
                if (newest !== null && first?.id > newest && !first.read && !panel.open) announce(first);
                newest = first?.id ?? 0;
            }
            items = before ? items.concat(data.items) : data.items;
            $('#older').hidden = data.items.length < 30;
            renderInbox();
        } catch (error) {
            if (request === generation) $('#inboxError').textContent = errorText(error);
        } finally {
            if (request === generation) $('#older').disabled = false;
        }
    }

    const wide = matchMedia('(min-width: 1100px)');
    function showInbox() {
        if (wide.matches) panel.show();
        else panel.showModal();
        bell.setAttribute('aria-expanded', 'true');
    }
    wide.addEventListener('change', () => {
        if (!panel.open) return;
        const position = panel.scrollTop;
        panel.close();
        showInbox();
        panel.scrollTop = position;
    });
    panel.onclose = () => bell.setAttribute('aria-expanded', panel.open);
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && panel.open && !document.querySelector('dialog:modal')) {
            panel.close();
        }
    });
    bell.onclick = () => {
        if (panel.open) return panel.close();
        drawer.close();
        toast.hidden = true;
        showInbox();
        load();
    };
    $('#closeInbox').onclick = () => panel.close();
    $('#older').onclick = () => load(true);
    $('#readAll').onclick = async () => {
        const current = connection;
        $('#readAll').disabled = true;
        try {
            await api('notifications/read-all',{});
            if (current === connection) await load();
        } catch (error) {
            if (current !== connection) return;
            $('#inboxError').textContent = errorText(error);
            $('#readAll').disabled = false;
        }
    };

    // Fetch allows bearer authentication without putting the JWT in the stream URL.
    async function listen(accessToken, signal) {
        try {
            const response = await fetch('/api/notifications/stream', {
                headers:{Authorization:'Bearer ' + accessToken, Accept:'text/event-stream'}, signal
            });
            if (signal.aborted) return;
            if (response.status === 401) return logout('Oturumunuz sona erdi. Lütfen yeniden giriş yapın.');
            if (!response.ok) throw Error('Bildirim bağlantısı kurulamadı.');
            const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
            let buffer = '';
            while (!signal.aborted) {
                const {value,done} = await reader.read();
                if (done || signal.aborted) break;
                const lines = (buffer + value).split('\n');
                buffer = lines.pop();
                for (const line of lines) {
                    if (!line.startsWith('data:')) continue;
                    const event = line.slice(5).trim();
                    if (event === 'ping') continue;
                    load();
                    if (event === 'workflow') refresh('', true);
                }
            }
        } catch (error) {
            if (signal.aborted) return;
        } finally {
            if (!signal.aborted) retryTimer = setTimeout(() => listen(accessToken, signal), 5000);
        }
    }

    function session(accessToken) {
        connection?.abort();
        connection = null;
        clearTimeout(retryTimer);
        clearTimeout(toastTimer);
        generation++;
        newest = null;
        items = [];
        badge(0);
        list.replaceChildren();
        panel.close();
        toast.hidden = true;
        toast.textContent = '';
        $('#inboxError').textContent = '';
        if (accessToken) {
            connection = new AbortController();
            load();
            listen(accessToken, connection.signal);
        }
    }
    return {session};
}
