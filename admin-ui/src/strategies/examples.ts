import npvManifest from '../../../strategy-ci/example/strategy.json';
import npvApplicable from '../../../strategy-ci/example/is_applicable.sql?raw';
import npvSelection from '../../../strategy-ci/example/product_selection.sql?raw';
import npvProcessing from '../../../strategy-ci/example/offer_processing.sql?raw';
import npvFixtures from '../../../strategy-ci/example/fixtures.json?raw';

import { newStrategy, type Content, type Mode, type Strategy } from './model';

function example(id: string, name: string, mode: Mode, version: number, description: string): Strategy {
  const strategy = newStrategy(id, name, description);
  return {
    ...strategy, mode,
    versions: version ? [{ number: version, savedAt: '2026-12-05T13:30:00Z', content: strategy.content }] : [],
  };
}

const npv = example(npvManifest.id, npvManifest.name, 'enabled', npvManifest.version, npvManifest.description);
const npvContent: Content = {
  ...npv.content,
  files: {
    IS_APPLICABLE: npvApplicable,
    PRODUCT_SELECTION: npvSelection,
    OFFER_PROCESSING: npvProcessing,
    FIXTURES: npvFixtures,
  },
};

export const examples: Strategy[] = [
  { ...npv, content: npvContent, versions: [{ ...npv.versions[0], content: npvContent }] },
  example('shopping-pos', 'Shopping POS', 'shadow', 1, 'Обработка POS-офферов для Shopping.'),
  example('bnpl-installments', 'Рассрочка BNPL', 'draft', 0, 'Черновик стратегии отбора офферов BNPL.'),
  example('pos-default', 'Базовая POS-стратегия', 'disabled', 1, 'Резервная стратегия для POS.'),
];
