import assert from 'node:assert/strict';
import { after, test } from 'node:test';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { createServer } from 'vite';

const vite = await createServer({ server: { middlewareMode: true, hmr: false }, optimizeDeps: { noDiscovery: true } });
after(() => vite.close());
const { ValidationRun } = await vite.ssrLoadModule('/src/strategies/validation/ValidationRun.tsx');

function render(props) {
  return renderToStaticMarkup(createElement(ValidationRun, {
    strategyName: 'NPV', version: 1, jobs: [], ...props,
  }));
}

test('failed checks block login and show the failing job', () => {
  const html = render({ jobs: [{ key: 'metadata', title: 'Манифест', status: 'failed', message: 'Неверный ID' }] });
  assert.match(html, /Неверный ID/);
  assert.doesNotMatch(html, /type="password"/);
  assert.match(html, /disabled="">Сохранить в БД/);
});

test('passing checks still requires publisher credentials', () => {
  const html = render({ passed: true });
  assert.match(html, /type="password"/);
  assert.match(html, /disabled="">Войти/);
  assert.match(html, /disabled="">Сохранить в БД/);
});

test('published version cannot be saved twice', () => {
  const html = render({ passed: true, published: true });
  assert.doesNotMatch(html, /type="password"/);
  assert.match(html, /disabled="">Сохранено в БД/);
});
