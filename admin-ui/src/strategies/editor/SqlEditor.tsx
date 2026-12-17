import { json } from '@codemirror/lang-json';
import { PostgreSQL, sql } from '@codemirror/lang-sql';
import { HighlightStyle, syntaxHighlighting } from '@codemirror/language';
import { tags } from '@lezer/highlight';
import CodeMirror, { EditorView } from '@uiw/react-codemirror';
import { files, type FileKey } from '../model';
import './editor.css';

const editorHighlighting = syntaxHighlighting(HighlightStyle.define([
  { tag: [tags.keyword, tags.operatorKeyword, tags.typeName], fontWeight: 'bold' },
  { tag: tags.comment, color: '#595959', fontStyle: 'italic' },
  { tag: tags.invalid, textDecoration: 'underline wavy' },
]));

const sqlExtensions = [
  sql({ dialect: PostgreSQL }), editorHighlighting, EditorView.lineWrapping,
  EditorView.contentAttributes.of({ 'aria-label': 'Редактор SQL' }),
];
const jsonExtensions = [
  json(), editorHighlighting, EditorView.lineWrapping,
  EditorView.contentAttributes.of({ 'aria-label': 'Редактор сценариев JSON' }),
];

export function SqlEditor(props: {
  strategyId: string;
  activeFile: FileKey;
  value: string;
  onChange: (value: string) => void;
  onSelect: (key: FileKey) => void;
  notify: (message: string) => void;
}) {
  const isJson = props.activeFile === 'FIXTURES';

  async function copy() {
    try {
      await navigator.clipboard.writeText(props.value);
      props.notify('Скопировано');
    } catch {
      props.notify('Не удалось скопировать файл');
    }
  }

  return (
    <div className="editor">
      <nav className="tabs file-tabs" aria-label="Файлы стратегии">
        {files.map(({ key, file }) => (
          <button key={key} type="button" aria-pressed={props.activeFile === key} onClick={() => props.onSelect(key)}>
            {file}
          </button>
        ))}
      </nav>
      <CodeMirror
        key={`${props.strategyId}:${props.activeFile}`}
        value={props.value}
        className="code-surface"
        height="100%"
        extensions={isJson ? jsonExtensions : sqlExtensions}
        basicSetup={{ foldGutter: false, autocompletion: !isJson, syntaxHighlighting: false }}
        onChange={props.onChange}
      />
      <div className="editor-tools">
        <button type="button" onClick={copy}>Копировать файл</button>
      </div>
    </div>
  );
}
