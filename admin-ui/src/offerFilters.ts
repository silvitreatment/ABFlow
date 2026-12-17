type Field = {
  label: string;
  expression: string;
  reason: string;
  kind: 'cutoff' | 'number' | 'term' | 'text' | 'choice';
  choices?: readonly string[];
};

export const offerFilterFields = {
  cutoff: { label: 'NPV относительно Cutoff', expression: 'npv', reason: 'NPV_CUTOFF', kind: 'cutoff' },
  npv: { label: 'NPV', expression: 'npv', reason: 'NPV_FILTER', kind: 'number' },
  commission: { label: 'Комиссия клиента, %', expression: 'client_commission_percent', reason: 'CLIENT_COMMISSION_FILTER', kind: 'number' },
  term: { label: 'Максимальный срок', expression: 'max_term', reason: 'TERM_FILTER', kind: 'term' },
  firstPayment: { label: 'Первоначальный взнос, %', expression: 'first_payment_percent', reason: 'FIRST_PAYMENT_FILTER', kind: 'number' },
  product: {
    label: 'Тип продукта', expression: 'product_type', reason: 'PRODUCT_FILTER', kind: 'choice',
    choices: ['BNPL', 'POS', 'RPK', 'BNPL_BROKER', 'POS_BROKER', 'CREDIT_CARD'],
  },
  institute: { label: 'Финансовая организация', expression: 'fin_institute', reason: 'FIN_INSTITUTE_FILTER', kind: 'text' },
  baseRate: { label: 'Базовая ставка', expression: "(tariff_settings->>'baseRate')::numeric", reason: 'BASE_RATE_FILTER', kind: 'number' },
  reverseCommission: {
    label: 'Обратная комиссия', expression: "(tariff_settings->>'reverseCommission')::numeric",
    reason: 'REVERSE_COMMISSION_FILTER', kind: 'number',
  },
  partnerCommissionType: {
    label: 'Тип комиссии партнёра', expression: "tariff_settings->>'partnerCommissionType'",
    reason: 'PARTNER_COMMISSION_TYPE_FILTER', kind: 'text',
  },
} satisfies Record<string, Field>;

type FilterField = keyof typeof offerFilterFields;

const comparisonOperators = ['>=', '>', '<=', '<', '=', '<>'] as const;
const equalityOperators = ['=', '<>'] as const;
type Operator = (typeof comparisonOperators)[number];

export const termTypes = [
  ['DAY', 'Дни'], ['WEEK', 'Недели'], ['MONTH', 'Месяцы'], ['YEAR', 'Годы'],
] as const;

export type OfferFilter = {
  field: FilterField;
  operator: Operator;
  value: string;
  termType?: (typeof termTypes)[number][0];
};

export function operatorsFor(field: Field) {
  return field.kind === 'text' || field.kind === 'choice' ? equalityOperators : comparisonOperators;
}

export function newOfferFilter(field: FilterField = 'cutoff'): OfferFilter {
  const definition: Field = offerFilterFields[field];
  return {
    field,
    operator: operatorsFor(definition)[0],
    value: definition.choices?.[0] ?? '',
    ...(definition.kind === 'term' ? { termType: 'MONTH' } : {}),
  };
}

function quote(value: string): string {
  return "E'" + value.replaceAll('\\', '\\\\').replaceAll("'", "''") + "'";
}

function comparisonValue(filter: OfferFilter, field: Field): string | undefined {
  if (field.kind === 'cutoff') return 'cutoff_npv';
  if (typeof filter.value !== 'string') return;
  const value = filter.value.trim();
  if (!value || value.length > 200 || value.includes('\0')) return;
  if (field.kind === 'number') {
    const decimal = value.replace(',', '.');
    return /^-?(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)$/.test(decimal) ? decimal : undefined;
  }
  if (field.kind === 'term') return /^[0-9]+$/.test(value) ? value : undefined;
  if (field.kind === 'text' || field.choices?.includes(value)) return quote(value);
}

export function offerFilterSql(filters: readonly OfferFilter[]): string {
  if (filters.length === 0) return '';
  const clauses = filters.map((filter, index) => {
    const field: Field | undefined = filter && Object.hasOwn(offerFilterFields, filter.field)
      ? offerFilterFields[filter.field] : undefined;
    if (!field || !operatorsFor(field).some((operator) => operator === filter.operator)) {
      throw new Error(`Условие ${index + 1}: проверьте параметр и знак сравнения.`);
    }
    const value = comparisonValue(filter, field);
    if (value === undefined) throw new Error(`Условие ${index + 1}: введите допустимое значение.`);
    let condition = `${field.expression} ${filter.operator} ${value}`;
    if (field.kind === 'term') {
      const termType = termTypes.find(([unit]) => unit === filter.termType)?.[0];
      if (!termType) throw new Error(`Условие ${index + 1}: выберите единицу срока.`);
      condition = `CASE WHEN max_term_type IS NOT NULL AND max_term IS NOT NULL THEN max_term_type = ${quote(termType)} AND ${condition} END`;
    }
    return `               WHEN (${condition}) IS FALSE THEN '${field.reason}'`;
  });

  return `WITH filtered AS (
    SELECT offer_id,
           CASE
${clauses.join('\n')}
           END AS reject_reason
    FROM offers
    WHERE status IS DISTINCT FROM 'REJ'
)
SELECT offer_id, 'REJ'::text AS status, reject_reason
FROM filtered
WHERE reject_reason IS NOT NULL;
`;
}
