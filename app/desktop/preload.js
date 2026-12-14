const { contextBridge, ipcRenderer } = require('electron');
const call = (ch, ...a) => ipcRenderer.invoke(ch, ...a);
contextBridge.exposeInMainWorld('bosfs', {
  places: () => call('fs:places'),
  list: (dir) => call('fs:list', dir),
  search: (q, root) => call('fs:search', q, root),
  copy: (srcs, dest) => call('fs:copy', srcs, dest, false),
  move: (srcs, dest) => call('fs:copy', srcs, dest, true),
  read: (p) => call('fs:read', p),
  write: (p, text, isNew) => call('fs:write', p, text, !!isNew),
  open: (p) => call('fs:open', p),
  reveal: (p) => call('fs:reveal', p),
  thumb: (p, s) => call('fs:thumb', p, s),
  img: (p) => call('fs:img', p),
  trash: (p) => call('fs:trash', p),
  web: (u) => call('fs:web', u),
  copyImage: (b64) => call('clip:image', b64),
  show: () => call('win:show')
});
