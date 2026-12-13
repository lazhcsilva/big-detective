import { useEffect, useRef } from 'react'
import { editor, Range } from 'monaco-editor/editor/editor.api'
import 'monaco-editor/languages/definitions/java/register'
import 'monaco-editor/editor/contrib/find/browser/findController'
import EditorWorker from 'monaco-editor/editor/editor.worker.js?worker'
import type { Source } from '../../services/analyses'

globalThis.MonacoEnvironment = { getWorker: () => new EditorWorker() }

export default function SourceEditor({ file }: { file: Source }) {
  const host = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const instance = editor.create(host.current!, {
      value: file.content, language: 'java', theme: 'vs-dark', readOnly: true, domReadOnly: true,
      ariaLabel: 'Código Java somente leitura', automaticLayout: true, minimap: { enabled: false },
      fontFamily: '"JetBrains Mono", monospace', fontSize: 13, lineHeight: 22,
      scrollBeyondLastLine: false, links: false, contextmenu: false, renderLineHighlight: 'none',
      tabFocusMode: true,
    })
    const line = file.lineNumber
    instance.createDecorationsCollection([{
      range: new Range(line, 1, line, 1),
      options: { isWholeLine: true, className: 'verified-line', linesDecorationsClassName: 'verified-gutter' },
    }])
    instance.revealLineInCenter(line)
    return () => instance.dispose()
  }, [file])
  return <div className="source-editor" ref={host}/>
}
