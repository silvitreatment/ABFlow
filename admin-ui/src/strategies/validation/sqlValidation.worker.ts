import { PGlite } from '@electric-sql/pglite';
import context from '../../../../db/migrations/009_request_context.sql?raw';
import offers from '../../../../db/migrations/010_request_offers.sql?raw';
import isolation from '../../../../db/migrations/012_request_isolation.sql?raw';
import views from '../../../../db/migrations/013_request_views.sql?raw';
import access from '../../../../db/migrations/016_request_access.sql?raw';
import requestIdIsolation from '../../../../db/migrations/018_request_id_isolation.sql?raw';
import type { SqlCheck, SqlValidationResponse } from './sqlValidation';
import type { JobUpdate } from './jobs';

const declaration = 'DECLARE validation_cursor NO SCROLL CURSOR FOR\n';

function sqlError(error: unknown, source: string): string {
  if (!(error instanceof Error)) return 'Ошибка проверки SQL.';
  const position = 'position' in error ? Number(error.position) - declaration.length - 1 : Number.NaN;
  if (position < 0 || position > Array.from(source).length || !Number.isInteger(position)) return error.message;
  const line = Array.from(source).slice(0, position).join('').split('\n').length;
  return `Строка ${line}. ${error.message}`;
}

function send(message: SqlValidationResponse) {
  self.postMessage(message);
}

function progress(update: JobUpdate) {
  send({ type: 'progress', update });
}

async function checkScripts(scripts: SqlCheck[]) {
  const db = new PGlite();
  try {
    await db.exec(`
      CREATE ROLE abflow_runtime;
      CREATE ROLE abflow_registry;
      CREATE SCHEMA strategy_runtime;
      ${context}
      ${offers}
      ${isolation}
      ${views}
      ${access}
      ${requestIdIsolation}
    `);

    progress({ key: 'engine', status: 'passed', message: 'Рабочие представления загружены.' });

    for (const script of scripts) {
      progress({ key: script.key, status: 'running' });
      try {
        await db.transaction(async (tx) => {
          await tx.exec(`
            SET TRANSACTION READ ONLY;
            SET LOCAL ROLE abflow_runtime;
            SET LOCAL abflow.request_id = '00000000-0000-0000-0000-000000000001';
            SET LOCAL search_path = pg_catalog, strategy_runtime, pg_temp;
          `);
          await tx.query(declaration + script.source);
          const { fields } = await tx.query('FETCH FORWARD 0 FROM validation_cursor');
          const output = fields.find(({ name }) => name === script.column);
          if (!output) throw new Error(`Добавьте столбец ${script.column} в результат запроса.`);
          if (script.key === 'IS_APPLICABLE' && output.dataTypeID !== 16) {
            throw new Error(`Столбец ${script.column} должен иметь тип BOOLEAN.`);
          }
        });
        progress({ key: script.key, status: 'passed', message: 'SQL и столбцы результата проверены.' });
      } catch (error) {
        progress({ key: script.key, status: 'failed', message: sqlError(error, script.source) });
      }
    }
  } finally {
    await db.close().catch(() => {});
  }
}

self.onmessage = async (event: MessageEvent<SqlCheck[]>) => {
  try {
    await checkScripts(event.data);
    send({ type: 'complete' });
  } catch (error) {
    send({ type: 'error', message: error instanceof Error ? error.message : 'Не удалось подготовить PostgreSQL.' });
  }
};
