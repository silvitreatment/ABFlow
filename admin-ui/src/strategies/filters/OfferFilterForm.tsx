import { newOfferFilter, offerFilterFields, operatorsFor, termTypes, type OfferFilter } from './offerFilters';
import './filters.css';

const operatorLabels = { '>=': '≥', '>': '>', '<=': '≤', '<': '<', '=': '=', '<>': '≠' };

export function OfferFilterForm(props: { filters: OfferFilter[]; onChange: (filters: OfferFilter[]) => void }) {
  function update(index: number, filter: OfferFilter) {
    props.onChange(props.filters.map((current, position) => position === index ? filter : current));
  }

  return (
    <details className="offer-filters">
      <summary>Фильтры офферов{props.filters.length > 0 && ` (${props.filters.length})`}</summary>
      <div className="offer-filter-form">
        <p>Оффер отклоняется, если хотя бы одно условие не выполнено. Если у оффера нет нужного поля, условие пропускается.</p>
        {props.filters.map((filter, index) => {
          const field = offerFilterFields[filter.field] ?? offerFilterFields.cutoff;
          const label = (name: string) => `${name}, условие ${index + 1}`;
          return (
            <div className="offer-filter-row" key={index}>
              <select aria-label={label('Параметр')} value={filter.field}
                onChange={(event) => update(index, newOfferFilter(event.target.value as OfferFilter['field']))}>
                {Object.entries(offerFilterFields).map(([key, definition]) => (
                  <option key={key} value={key}>{definition.label}</option>
                ))}
              </select>
              <select aria-label={label('Сравнение')} value={filter.operator}
                onChange={(event) => update(index, { ...filter, operator: event.target.value as OfferFilter['operator'] })}>
                {operatorsFor(field).map((operator) => <option key={operator} value={operator}>{operatorLabels[operator]}</option>)}
              </select>
              {field.kind === 'cutoff' && <span>Cutoff</span>}
              {field.kind === 'choice' && 'choices' in field && (
                <select aria-label={label('Значение')} value={filter.value}
                  onChange={(event) => update(index, { ...filter, value: event.target.value })}>
                  {field.choices.map((value) => <option key={value}>{value}</option>)}
                </select>
              )}
              {(field.kind === 'number' || field.kind === 'term' || field.kind === 'text') && (
                <input aria-label={label('Значение')} value={filter.value} placeholder="Значение" maxLength={200}
                  inputMode={field.kind === 'term' ? 'numeric' : field.kind === 'number' ? 'decimal' : 'text'}
                  onChange={(event) => update(index, { ...filter, value: event.target.value })} />
              )}
              {field.kind === 'term' && (
                <select aria-label={label('Единица срока')} value={filter.termType}
                  onChange={(event) => update(index, { ...filter, termType: event.target.value as OfferFilter['termType'] })}>
                  {termTypes.map(([value, title]) => <option key={value} value={value}>{title}</option>)}
                </select>
              )}
              <button type="button" aria-label={label('Удалить')} onClick={() => props.onChange(
                props.filters.filter((_, position) => position !== index)
              )}>Удалить</button>
            </div>
          );
        })}
        <button type="button" onClick={() => props.onChange([...props.filters, newOfferFilter()])}>Добавить условие</button>
      </div>
    </details>
  );
}
