import assert from 'node:assert/strict';
import test from 'node:test';
import SwaggerParser from '@apidevtools/swagger-parser';

test('OpenAPI resolves locally and protects both publisher routes', async () => {
  const api = await SwaggerParser.validate('../openapi-spec.yaml', { resolve: { external: false } });
  for (const [path, method] of Object.entries({
    '/v2/product_selection': 'post',
    '/v2/offer_processing': 'post',
    '/health/ready': 'get',
    '/admin/demo/traffic': 'get',
    '/admin/session': 'get',
    '/admin/strategies/versions': 'post',
  })) {
    const operation = api.paths[path][method];
    assert.ok(operation.responses['200'], path);
    if (path === '/admin/session' || path === '/admin/strategies/versions') {
      assert.deepEqual(operation.security, [{ PublisherKey: [] }]);
      assert.ok(operation.responses['401']);
    }
  }
});
