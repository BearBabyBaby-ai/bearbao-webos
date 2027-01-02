// 打包前修正 electron-builder 的安裝檔範本（做法同 Surge）：
// 舊版解除失敗時，範本會一直跳「無法關閉」，最後跳「無法解除安裝舊的應用程式檔案」卡住；
// 改成呼叫 build/installer.nsh 的 webosClearOld，把舊檔案移開後直接覆蓋安裝。
'use strict';
const fs = require('fs'), path = require('path');
const g = path.join(__dirname, '../node_modules/app-builder-lib/templates/nsis/include/installUtil.nsh');
const u = fs.readFileSync(g, 'utf8');
if (!u.includes('webosClearOld')) {
  const m = /\$\{if\} \$R5 > 5\r?\n[ \t]*MessageBox [^\n]*appCannotBeClosed[^\n]*\n/;
  if (!m.test(u)) throw new Error('安裝檔範本跟預期不同，請檢查 scripts/fix-nsis.js（installUtil.nsh）');
  fs.writeFileSync(g, u.replace(m, () => '${if} $R5 > 2\n      !insertmacro webosClearOld\n').replace(/\n[ \t]*OneMoreAttempt:/, ''));
  console.log('舊版解除失敗改為覆蓋安裝');
}
