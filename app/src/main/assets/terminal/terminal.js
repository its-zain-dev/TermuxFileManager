'use strict';
const screenElement = document.getElementById('screen');
const term = new Terminal({
  fontFamily: 'monospace', fontSize: 12, cursorBlink: true, scrollback: 3000,
  theme: { background: '#101215', foreground: '#e5e7eb' }
});
term.open(screenElement);
term.textarea.setAttribute('autocorrect', 'off');
term.textarea.setAttribute('autocapitalize', 'none');
term.textarea.setAttribute('spellcheck', 'false');
term.onData(data => Host.input(data));
term.onBinary(bytes => Host.binary(btoa(bytes)));
term.onResize(({cols, rows}) => Host.resize(cols, rows));
function resize() {
  const { clientWidth, clientHeight } = screenElement;
  const grid = screenElement.querySelector('.xterm-screen').getBoundingClientRect();
  if (!clientWidth || !clientHeight || !grid.width || !grid.height) return;
  const cols = Math.max(2, Math.floor((clientWidth - 14) * term.cols / grid.width));
  const rows = Math.max(1, Math.floor(clientHeight * term.rows / grid.height));
  if (cols !== term.cols || rows !== term.rows) term.resize(cols, rows);
}
new ResizeObserver(resize).observe(screenElement);
resize();
Host.resize(term.cols, term.rows);
Host.ready();

function render(data) {
  term.write(Uint8Array.from(atob(data), c => c.charCodeAt(0)), () => Host.written());
}

// Use xterm's key encoder so arrows follow the application's cursor mode.
function key(name) {
  const codes = {ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40,
    Escape: 27, Tab: 9, Enter: 13, Backspace: 8};
  term.textarea.dispatchEvent(new KeyboardEvent('keydown',
    {key: name, code: name, keyCode: codes[name], bubbles: true, cancelable: true}));
}
function visibleText() {
  const buffer = term.buffer.active;
  const lines = [];
  for (let i = buffer.viewportY; i < buffer.viewportY + term.rows; ++i) {
    lines.push(buffer.getLine(i)?.translateToString(true) || '');
  }
  return lines.join('\n').trimEnd().slice(-2500);
}

// Join soft wraps before matching URLs or copying a selection.
function terminalLines(start, end) {
  const buffer = term.buffer.active;
  const lines = [];
  for (let i = start; i < end; ++i) {
    const row = buffer.getLine(i);
    if (!row) continue;
    const value = row.translateToString(true);
    if (row.isWrapped && lines.length) lines[lines.length - 1] += value;
    else lines.push(value);
  }
  return lines.join('\n').trimEnd();
}

function showCopyMode() {
  const buffer = term.buffer.active;
  const start = Math.max(0, buffer.viewportY - 500);
  const before = terminalLines(start, buffer.viewportY);
  const text = terminalLines(start, Math.min(buffer.length, buffer.viewportY + term.rows + 500));
  term.blur();
  const panel = document.getElementById('copy');
  panel.replaceChildren();
  let offset = 0;
  for (const match of text.matchAll(/https?:\/\/[^\s<>"']+/gi)) {
    const url = match[0].replace(/[.,;!،。]+$/, '');
    panel.append(text.slice(offset, match.index));
    const link = document.createElement('a');
    link.textContent = url;
    link.href = '#';
    link.onclick = event => {
      event.preventDefault();
      if (event.isTrusted) Host.openLink(url);
    };
    panel.append(link);
    offset = match.index + url.length;
  }
  panel.append(text.slice(offset));
  panel.hidden = false;
  const range = document.createRange();
  range.selectNodeContents(panel);
  const walker = document.createTreeWalker(panel, NodeFilter.SHOW_TEXT);
  let remaining = before.length + (before ? 1 : 0);
  while (walker.nextNode()) {
    const node = walker.currentNode;
    if (remaining <= node.length) {
      range.setStart(node, remaining);
      range.collapse(true);
      panel.scrollTop = range.getBoundingClientRect().top - panel.getBoundingClientRect().top + panel.scrollTop;
      break;
    }
    remaining -= node.length;
  }
}

function hideCopyMode() {
  const panel = document.getElementById('copy');
  panel.hidden = true;
  panel.replaceChildren();
}
