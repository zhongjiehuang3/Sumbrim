const CACHE = 'sumbrim-shell-assets-d03775a5f73fcf0e';
let cachingEnabled = true;
self.addEventListener('message', event => {
    if (event.data === 'disable-offline-cache') {
        cachingEnabled = false;
        event.ports[0]?.postMessage('disabled');
    }
});
const SHELL = ['./','./index.html','./assets/css/app.css?v=d03775a5f73fcf0e','./assets/js/app.js?v=d59b751ac089ba7c','./assets/js/snapshots.js?v=3c6e2337f91e05ff','./assets/js/connection-status.js?v=36b35e2b51ef6c8b','./assets/js/operations.js?v=0ea96c0bbc5ff688','./assets/js/login-operations.js?v=c9999540853f36c5','./brand/favicon.svg','./brand/identity.css','./favicon.ico','./brand/apple-touch-icon.png','./brand/pwa-192.png','./brand/pwa-512.png','./brand/maskable-512.png','./manifest.webmanifest','./privacy-policy.html','./exchange-rates.html','./assets/js/exchange-rates.js?v=4f1f688a66d84ec7'];
const SHELL_URLS = new Set(SHELL.map(path => new URL(path, self.registration.scope).href));
self.addEventListener('install', event => event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(SHELL)).then(() => self.skipWaiting())));
self.addEventListener('activate', event => event.waitUntil(caches.keys().then(keys => Promise.all(keys.filter(key => key.startsWith('sumbrim-shell-') && key !== CACHE).map(key => caches.delete(key)))).then(() => self.clients.claim())));
// Keep the existing cache opt-in. The optional routing worker never caches APIs.
self.zhShellRequest = request => cachingEnabled && SHELL_URLS.has(request.url);
if (self.location.hostname === 'sumbrim.zhongjiehuang.com') {
    try { importScripts('/_zh-node/public-worker.js'); } catch { /* ordinary fetch stays available */ }
}
self.addEventListener('fetch', event => {
    const url = new URL(event.request.url);
    // Cache only the public shell. Financial/API responses must never enter CacheStorage.
    if (!cachingEnabled || event.request.method !== 'GET' || !SHELL_URLS.has(url.href)) return;
    // Prefer the deployed shell so a previous worker cannot pin an old login client.
    const network = () => fetch(event.request, {cache: 'no-cache'});
    const request = self.zhPublicRead ? self.zhPublicRead(event, network) : network();
    event.respondWith(request.then(response => {
        if (cachingEnabled && response.ok && response.type === 'basic') {
            const copy = response.clone();
            event.waitUntil(caches.open(CACHE).then(cache => cache.put(event.request, copy)));
        }
        return response;
    }).catch(() => caches.match(event.request)));
});
