import { useEffect, useRef, useState, type FormEvent } from 'react';
import { type Strategy, validId } from './strategies';

export function StrategyDialog(props: {
  strategy?: Strategy;
  ids: ReadonlySet<string>;
  onClose: () => void;
  onSave: (id: string, name: string, description: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [id, setId] = useState(props.strategy?.id ?? '');
  const [name, setName] = useState(props.strategy?.content.name ?? '');
  const [description, setDescription] = useState(props.strategy?.content.description ?? '');
  const [error, setError] = useState('');
  useEffect(() => { dialog.current?.showModal(); }, []);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedId = id.trim();
    if (!validId(trimmedId)) return setError('ID должен содержать от 1 до 100 букв латиницы, цифр, точек, дефисов или подчёркиваний. ID fallback зарезервирован.');
    if (!props.strategy && props.ids.has(trimmedId)) return setError('Стратегия с таким ID уже есть.');
    if (!name.trim()) return setError('Введите название стратегии.');
    props.onSave(trimmedId, name.trim(), description.trim());
  }

  return (
    <dialog className="dialog" ref={dialog} onCancel={props.onClose} aria-labelledby="strategy-dialog-heading">
      <div className="dialog-heading">
        <h2 id="strategy-dialog-heading">{props.strategy ? 'Свойства стратегии' : 'Новая стратегия'}</h2>
      </div>
      <form className="dialog-form" onSubmit={submit}>
        <label>ID стратегии
          <input value={id} onChange={(event) => setId(event.target.value)} readOnly={Boolean(props.strategy)}
            maxLength={100} required autoFocus={!props.strategy} />
        </label>
        <label>Название
          <input value={name} onChange={(event) => setName(event.target.value)} maxLength={200} required autoFocus={Boolean(props.strategy)} />
        </label>
        <label>Описание
          <textarea value={description} onChange={(event) => setDescription(event.target.value)} rows={3} />
        </label>
        {error && <p className="form-error" role="alert">{error}</p>}
        <div className="dialog-actions">
          <button type="button" onClick={props.onClose}>Отмена</button>
          <button type="submit" className="primary">{props.strategy ? 'Применить' : 'Создать'}</button>
        </div>
      </form>
    </dialog>
  );
}
