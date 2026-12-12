// 連到手機 APP 裡的網頁，執行一段程式並印出結果（測試用）
const expr = process.argv[2];
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const pg = list.find(x => x.type === 'page' && x.webSocketDebuggerUrl);
if (!pg) { console.log('NOPAGE ' + JSON.stringify(list)); process.exit(1); }
const ws = new WebSocket(pg.webSocketDebuggerUrl);
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 15000);
ws.onopen = () => ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: expr, returnByValue: true, awaitPromise: true } }));
ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id === 1) { console.log(JSON.stringify(m.result && m.result.result ? m.result.result.value : m)); process.exit(0); } };
