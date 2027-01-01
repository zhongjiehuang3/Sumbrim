const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const snapshots = require('../../main/JavaWeb/WebAPP/assets/js/snapshots.js');
const source = fs.readFileSync(
    path.join(__dirname, '../../main/JavaWeb/WebAPP/assets/js/app.js'),
    'utf8'
);
const segment = (a, b) => source.slice(source.indexOf(a), source.indexOf(b, source.indexOf(a)));
const loaders =
    segment('    async function bootstrapData(', '    async function renderPage(') +
    segment('    function samePageSnapshot(', '    async function loadReport(');
const epoch = '11111111-1111-4111-8111-111111111111';

function setup() {
    const state = {
        user: { generation: '22222222-2222-4222-8222-222222222222' },
        assetTab: 'investment',
        assetPage: 1,
        assetSearch: '',
        riskFilter: 'all',
        txPage: 1,
        txSort: { by: 'date', direction: 'desc' },
        txType: 'all',
        txPlatform: 'all',
        txSearch: '',
        txSection: 'cashflow',
    };
    const calls = [];
    let revision = 0;
    let malformed = false;
    const context = {
        state,
        snapshots,
        PAGE_SIZE: 100,
        DEFAULTS: { assetTypes: [], riskTypes: [], currencies: ['GBP'] },
        t: () => 'Unavailable',
        readData: async (endpoint, options) => {
            calls.push({ endpoint, input: JSON.parse(JSON.stringify(options.json)) });
            const bundle = {
                dataRevision: epoch + ':' + revision,
                userGeneration: state.user.generation,
                report: { netWorth: '1.00' },
                recent: { items: [{ id: 1 }] },
                assets: { items: [{ id: 2 }] },
                transactions: { items: [{ id: 3 }] },
                cashflow: { income: '2.00' },
                platforms: { items: [] },
            };
            if (malformed) bundle.platforms.items = 'wrong';
            return snapshots.stamp(bundle);
        },
    };
    vm.runInNewContext(
        loaders + '\nthis.api={bootstrapData,loadAssetsPage,loadTransactionsPage};',
        context
    );
    return {
        state,
        calls,
        api: context.api,
        next: () => revision++,
        malformed: () => (malformed = true),
    };
}

test('overview performs one read, caches one revision and never retokens an existing form', async () => {
    const f = setup();
    await f.api.bootstrapData();
    assert.equal(f.calls.length, 1);
    assert.equal(f.calls[0].endpoint, '/pageData');
    assert.equal(f.calls[0].input.view, 'overview');
    const row = f.state.recentTransactions[0],
        form = {};
    snapshots.bind(form, row);
    assert.equal(snapshots.get(row), snapshots.get(f.state.report));
    await f.api.bootstrapData();
    assert.equal(f.calls.length, 1);
    f.next();
    await f.api.bootstrapData(true);
    assert.equal(f.calls.length, 2);
    assert.equal(snapshots.get(f.state.report), epoch + ':1');
    assert.equal(snapshots.attach({}, form).expectedDataRevision, epoch + ':0');
});

test('assets use one transaction bundle for filtered rows and report with inherited snapshot', async () => {
    const f = setup();
    f.state.assetSearch = 'cash';
    await f.api.loadAssetsPage();
    assert.equal(f.calls.length, 1);
    assert.equal(f.calls[0].input.assets.q, 'cash');
    assert.equal(f.calls[0].input.assets.pageSize, 100);
    assert.equal(snapshots.get(f.state.assets), snapshots.get(f.state.report));
    assert.equal(snapshots.get(f.state.assets.items[0]), snapshots.get(f.state.assets));
    await f.api.loadAssetsPage();
    assert.equal(f.calls.length, 1);
    f.state.assetPage = 2;
    await f.api.loadAssetsPage();
    assert.equal(f.calls.length, 2);
    assert.equal(f.calls[1].input.assets.page, 2);
});

test('transactions request all three components once and reject mixed cached revisions', async () => {
    const f = setup();
    f.state.txPage = 3;
    f.state.txSection = 'transfers';
    await f.api.loadTransactionsPage();
    assert.equal(f.calls.length, 1);
    assert.equal(f.calls[0].input.transactions.page, 3);
    assert.equal(f.calls[0].input.cashflow.section, 'transfers');
    assert.equal(snapshots.get(f.state.transactions), snapshots.get(f.state.cashflowSummary));
    assert.equal(snapshots.get(f.state.platforms), snapshots.get(f.state.transactions));
    await f.api.loadTransactionsPage();
    assert.equal(f.calls.length, 1);
    f.state.platforms = snapshots.stamp({ dataRevision: epoch + ':1', items: [] });
    await f.api.loadTransactionsPage();
    assert.equal(f.calls.length, 2);
});

test('malformed component responses do not partially replace page caches', async () => {
    const f = setup();
    f.malformed();
    await assert.rejects(f.api.loadTransactionsPage());
    assert.equal(f.state.transactions, undefined);
    assert.equal(f.state.cashflowSummary, undefined);
    assert.equal(f.state.platforms, undefined);
});

function pageHistory() {
    const state = { sessionVersion: 1, dataVersion: 1 };
    let calls = 0,
        now = 1000,
        revision = 0;
    const context = {
        state,
        snapshots,
        renderVersion: 1,
        pendingRequests: new Map(),
        recentPages: new Map(),
        Date: { now: () => now },
        t: () => 'Updated',
        api: async () => {
            calls++;
            return {
                dataRevision: epoch + ':' + revision,
                assets: { items: [{ id: 1 }] },
                report: {},
            };
        },
    };
    vm.runInNewContext(
        segment('    async function readData(', '    async function bootstrapData(') +
            segment('    function invalidateFinancialData(', '    function buildInsights('),
        context
    );
    return {
        context,
        calls: () => calls,
        advance: () => (now += 16000),
        revision: () => revision++,
        load: (page, force = false) =>
            context.readData(
                '/pageData',
                { json: { view: 'assets', assets: { page, compact: true } } },
                force
            ),
    };
}

test('recent filters retain their snapshot and expire on refresh, revision, mutation, timeout and session change', async () => {
    const f = pageHistory();
    const a = await f.load(1);
    await f.load(2);
    assert.equal(await f.load(1), a);
    assert.equal(f.calls(), 2);
    await f.load(1, true);
    assert.equal(f.calls(), 3);
    f.revision();
    await f.load(2);
    await f.load(1);
    assert.equal(f.calls(), 5);
    assert.equal(snapshots.get(a.assets.items[0]), epoch + ':0');
    f.context.invalidateFinancialData();
    await f.load(1);
    assert.equal(f.calls(), 6);
    f.advance();
    await f.load(1);
    assert.equal(f.calls(), 7);
    f.context.state.sessionVersion++;
    await f.load(1);
    assert.equal(f.calls(), 8);
    for (let page = 2; page <= 15; page++) await f.load(page);
    assert.equal(f.context.recentPages.size, 8);
});

test('rapid navigation shares a request but discards the obsolete render and invalidated results', async () => {
    const f = pageHistory(),
        old = f.load(1);
    f.context.renderVersion++;
    const current = f.load(1);
    await assert.rejects(old, { staleRequest: true });
    assert.ok((await current).assets);
    assert.equal(f.calls(), 1);
    const pending = f.load(2);
    f.context.invalidateFinancialData();
    await assert.rejects(pending, { staleRequest: true });
    assert.equal(f.context.recentPages.size, 0);
});

test('inflation source status distinguishes delayed, paused, historical and current checks in both languages', () => {
    const render = segment('    function sourceLink(', '    function showInflationSources(');
    const state = { lang: 'en' };
    const context = { state, esc: String, attr: String };
    vm.runInNewContext(render, context);
    const update = {
        id: 'singstat',
        currency: 'SGD',
        state: 'checked',
        from: '1962-01',
        through: '2026-10',
        checked: '2026-12-19T00:00:00Z',
        url: 'https://tablebuilder.singstat.gov.sg/api/table/tabledata/M213781',
    };
    const info = {
        series: {
            SGD: update,
            BIS_CN: { currency: 'CNY', id: 'bis-cpi', state: 'unavailable' },
        },
    };

    const english = context.inflationVerification('SGD', info);
    assert.match(english, /Accessed 2026-12-19/);
    assert.match(english, /data.gov.sg\/open-data-licence/);
    assert.doesNotMatch(english, /paused/);
    assert.match(context.inflationVerification('CHF', info), /paused/);

    state.lang = 'zh';
    assert.match(context.inflationVerification('CNY', info), /暂停自动更新.*未能核查/);
    update.state = 'lagging';
    assert.match(context.inflationVerification('SGD', info), /暂时滞后/);
    assert.equal(context.inflationVerification('JPY', undefined), '');
});
