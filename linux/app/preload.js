'use strict';
/*
 * EN: The only functions the page may call in the window program (window.Desktop).
 * DE: Die einzigen Funktionen, die die Seite im Fensterprogramm aufrufen darf (window.Desktop).
 * FR: Les seules fonctions que la page peut appeler dans le programme de fenêtre (window.Desktop).
 */
const { contextBridge, ipcRenderer: i } = require('electron');
contextBridge.exposeInMainWorld('Desktop', { folder: d => i.invoke('folder', d), print: q => i.invoke('print', q), pdf: (n, q) => i.invoke('pdf', n, q), autostart: on => i.invoke('autostart', on), tray: on => i.invoke('tray', on), taskbar: on => i.invoke('taskbar', on), lang: () => i.invoke('lang'), onopen: f => { i.on('open', (e, id) => f(String(id))); }, quit: () => i.invoke('quit') });
