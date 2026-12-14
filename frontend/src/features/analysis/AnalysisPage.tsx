import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { ArrowLeft, ChevronRight, CodeXml, FileText, GitFork, Layers, ListTree, TriangleAlert } from 'lucide-react'
import { z } from 'zod'
import { analysisApi, defaults, type Analysis, type Frame } from '../../services/analyses'
import { loadCase, readTrace, transitions } from '../../services/investigations'
import { Retry } from '../projects/Projects'
import { HistoryButton, RunAnalysis, statuses, frameCount, type Selection } from './History'
import { Frames } from './Frames'

const SourceEditor = lazy(() => import('./SourceEditor'))
const warningLabels: Record<string, string> = {
  NO_EXCEPTION: 'Nenhuma exceção identificada', LIMIT_REACHED: 'Limite de processamento atingido',
  MISSING_HEADER: 'Pilha sem cabeçalho de exceção', HIDDEN_FRAMES: 'Frames ocultos pela IDE',
  MASKED_LINE: 'Linha mascarada', CIRCULAR_REFERENCE: 'Referência circular', MULTIPLE_ROOTS: 'Outra exceção principal',
  NEXT_LOG_EVENT: 'Outro evento de log encontrado. Anexe o próximo evento separadamente.',
  MULTIPLE_THREADS: 'Outra thread encontrada. Anexe cada pilha separadamente.',
  INVALID_RELATION: 'Relação incompleta ou inválida', MALFORMED_FRAME: 'Frame incompleto ou inválido',
  INVALID_OMISSION: 'Abreviação não resolvida', UNRECOGNIZED_LINE: 'Linha não reconhecida',
}

function Original({ id, trace, line }: Selection & { line?: number }) {
  const target = useRef<HTMLElement>(null)
  const query = useQuery({ queryKey: ['trace', id, trace], queryFn: () => readTrace(id, trace), retry: false, gcTime: 0 })
  useEffect(() => {
    if (line) target.current?.scrollIntoView({ block: 'center' })
  }, [query.data, line])
  if (query.isPending) return <p role="status">Carregando anexo…</p>
  if (query.isError) return <Retry error={query.error} retry={query.refetch}/>
  const lines = query.data.content.split(/\r\n|\r|\n/)
  return <section className="analysis-panel">
    <h2>Texto do anexo {line && '· linha ' + line}</h2>
    {query.data.redacted && <p>O servidor substituiu linhas sensíveis por ***.</p>}
    <pre className="analysis-original" tabIndex={0}>{line ? <>
      {line > 1 ? lines.slice(0, line - 1).join('\n') + '\n' : ''}<mark ref={target}>{lines[line - 1]}</mark>
      {line < lines.length ? '\n' + lines.slice(line).join('\n') : ''}
    </> : query.data.content}</pre>
  </section>
}

function SourcePanel({ id, trace, analysis, frame, revision }: Selection & { frame: Frame, revision: string }) {
  const query = useQuery({
    queryKey: ['verifiedSource', id, trace, analysis, frame.id],
    queryFn: ({ signal }) => analysisApi(id, trace).source(analysis, frame, revision, signal),
    retry: false, gcTime: 0, refetchOnWindowFocus: 'always',
  })
  if (query.isPending || query.isFetching) return <p role="status">Verificando acesso ao código…</p>
  if (query.isError) return <Retry error={query.error} retry={query.refetch}/>
  return <section className="analysis-panel">
    <h2>{query.data.relativePath}</h2>
    <p>Revisão <code>{revision}</code> · Linha {query.data.lineNumber} · Somente leitura · Ctrl + F para buscar</p>
    <Suspense fallback={<p role="status">Carregando editor…</p>}><SourceEditor file={query.data}/></Suspense>
  </section>
}

type Node = Analysis['exceptions'][number]
const relationLabels = { ROOT: 'Principal', CAUSE: 'Causa', SUPPRESSED: 'Suprimida' }

function Chain({ data, selected, select, original }: {
  data: Analysis, selected?: number, select: (node: Node) => void, original: (line: number) => void,
}) {
  const [folded, setFolded] = useState<number[]>([])
  const children = new Map<number | null, Node[]>()
  for (const item of data.exceptions) {
    const list = children.get(item.parentLine) ?? []
    list.push(item)
    children.set(item.parentLine, list)
  }
  function branch(node: Node): React.ReactNode {
    const line = node.headerLine
    const nested = children.get(line) ?? []
    const collapsed = folded.includes(line)
    const deepest = data.deepestCauseLine === line
    return <li key={line} className="exception-node">
      <div className={selected === line ? 'node selected' : 'node'} style={{ marginLeft: Math.min(node.depth, 4) * 10 }}>
        <div className="node-top">
          {nested.length > 0 && <button aria-label={(collapsed ? 'Expandir ' : 'Recolher ') + node.simpleName}
            aria-expanded={!collapsed} onClick={() => setFolded(collapsed ? folded.filter(n => n !== line) : [...folded, line])}>
            <ChevronRight size={16}/></button>}
          <span>{relationLabels[node.relation]} · L{line}</span>
          {deepest && node.depth > 0 && <span className="accent">Mais profunda</span>}
        </div>
        <button className="node-name" aria-pressed={selected === line} onClick={() => select(node)}>
          <strong>{node.simpleName}</strong><span>{node.qualifiedName}</span>
          {node.message && <span className="node-message">{node.message}</span>}
          <span className="accent">{frameCount(node.frameCount)}</span>
        </button>
        <button className="node-ref" onClick={() => original(line)}>Ver linha {line}</button>
      </div>
      {!collapsed && nested.length > 0 && <ul>{nested.map(branch)}</ul>}
    </li>
  }
  return <section className="analysis-panel exception-panel">
    <h2>Cadeia de exceções</h2>
    <p>Selecione uma exceção para filtrar os frames.</p>
    <ul>{children.get(null)?.map(branch)}</ul>
  </section>
}

function Workspace({ selection, data, archived }: { selection: Selection, data: Analysis, archived: boolean }) {
  const [tab, setTab] = useState<'analysis' | 'original' | 'source'>('analysis')
  const [line, setLine] = useState<number>()
  const [item, setItem] = useState<Frame>()
  const [selected, setSelected] = useState<number>()
  const panel = useRef<HTMLDivElement>(null)
  const frames = useRef<HTMLDivElement>(null)
  const { summary } = data
  const headerless = summary.frameCount > 0 && !data.exceptions.length
  const hidden = data.warnings.reduce((sum, warning) => sum + (warning.hiddenCount ?? 0), 0)
  const deepest = data.exceptions.find(e => e.headerLine === data.deepestCauseLine)
  const app = useQuery({
    queryKey: ['applicationCount', selection.id, selection.trace, selection.analysis],
    queryFn: async ({ signal }) => (await analysisApi(selection.id, selection.trace)
      .frames(selection.analysis, { ...defaults, category: 'APPLICATION' }, 0, signal)).total,
    retry: false, gcTime: 0,
  })
  function showOriginal(n?: number) {
    setLine(n)
    setTab('original')
    panel.current?.scrollIntoView({ block: 'start' })
  }
  function select(node: Node) {
    setSelected(node.headerLine === selected ? undefined : node.headerLine)
    if (window.matchMedia('(max-width: 840px)').matches) frames.current?.scrollIntoView({ block: 'start' })
  }
  return <>
    <div className="analysis-intro">
      <div className="analysis-bar"><small><GitFork size={15}/> {headerless ? 'Pilha de chamadas' : deepest?.depth ? 'Causa mais profunda registrada' : 'Exceção principal'}</small>
        <span className={'analysis-badge ' + summary.status}>{statuses[summary.status]}</span></div>
      <h1>{headerless ? 'Pilha sem cabeçalho de exceção' : deepest?.simpleName ?? 'Formato não reconhecido'}</h1>
      {headerless && <p>Você pode explorar as chamadas abaixo. Para identificar a exceção, anexe também a linha com o tipo e a mensagem.</p>}
      {hidden > 0 && <p>{hidden} {hidden === 1 ? 'frame oculto' : 'frames ocultos'} pela IDE. A lista inclui apenas as chamadas disponíveis.</p>}
      {deepest?.message && <p>{deepest.message}</p>}
      <p className="analysis-revision">Revisão <code>{summary.revision}</code> · Parser {summary.parserVersion} · {new Date(summary.createdAt).toLocaleString('pt-BR')}</p>
    </div>
    <div className="analysis-stats">
      <div><GitFork/><strong>{summary.exceptionCount}</strong>Exceções</div>
      <div><Layers/><strong>{summary.frameCount}</strong>Frames</div>
      <div><CodeXml/><strong>{app.data ?? '—'}</strong>Da aplicação</div>
      <div><TriangleAlert/><strong>{summary.warningCount}</strong>Avisos</div>
    </div>
    {data.warnings.length > 0 && <details className="analysis-warnings" open={summary.status === 'UNRECOGNIZED'}>
      <summary>{summary.warningCount} {summary.warningCount === 1 ? 'aviso' : 'avisos'} de interpretação</summary>
      {data.warnings.map((w, i) => <button key={i} onClick={() => showOriginal(w.traceLine)}>
        Linha {w.traceLine} · {warningLabels[w.code] ?? w.code}{w.hiddenCount && ' · ' + w.hiddenCount}
      </button>)}
    </details>}
    <div className="analysis-tabs" ref={panel}>
      <button aria-pressed={tab === 'analysis'} onClick={() => setTab('analysis')}><ListTree size={17}/>Análise</button>
      <button aria-pressed={tab === 'original'} onClick={() => showOriginal()}><FileText size={16}/>Original</button>
      {item && !archived && <button aria-pressed={tab === 'source'} onClick={() => setTab('source')}><CodeXml size={17}/>Código</button>}
    </div>
    <div hidden={tab !== 'analysis'}>
      {data.exceptions.length || headerless ? <div className={headerless ? undefined : "analysis-grid"}>
        {!headerless && <Chain data={data} selected={selected} select={select} original={showOriginal}/>}
        <div ref={frames}><Frames key={selected ?? 'all'} {...selection} headerLine={selected} archived={archived}
          clear={() => setSelected(undefined)} original={showOriginal}
          source={frame => { setItem(frame); setTab('source'); panel.current?.scrollIntoView({ block: 'start' }) }}/></div>
      </div> : <p>Não encontramos um cabeçalho de exceção Java. Confira o texto original e os avisos acima.</p>}
    </div>
    {tab === 'original' && <Original {...selection} line={line}/>}
    {tab === 'source' && item && !archived && <SourcePanel {...selection} revision={summary.revision} frame={item}/>}
  </>
}

function Inspection(selection: Selection) {
  const { id, trace, analysis } = selection
  const query = useQuery({ queryKey: ['investigation', id], queryFn: () => loadCase(id), gcTime: 0, retry: false })
  const detail = useQuery({ queryKey: ['analysis', id, trace, analysis], queryFn: () => analysisApi(id, trace).detail(analysis),
    gcTime: 0, retry: false })
  if (query.isError) return <Retry error={query.error} retry={query.refetch}/>
  if (detail.isError) return <Retry error={detail.error} retry={detail.refetch}/>
  if (query.isPending || detail.isPending) return <p role="status">Carregando análise…</p>
  const { record, project } = query.data
  return <>
    <div className="analysis-bar">
      <h2>{record.title}</h2>
      <div className="analysis-tools"><HistoryButton {...selection}/>
        {!project.archived && transitions[record.status].length > 0 && <RunAnalysis id={id} trace={trace} repeat/>}
      </div>
    </div>
    <Workspace selection={selection} data={detail.data} archived={project.archived}/>
  </>
}

export function AnalysisPage() {
  const { id, trace, analysis } = useParams()
  if (![id, trace, analysis].every(value => z.uuid().safeParse(value).success)) {
    return <Link className="accent" to="/investigacoes">Endereço inválido. Voltar às investigações</Link>
  }
  return <div className="analysis-page">
    <Link className="back-projects" to={'/investigacoes/' + id}><ArrowLeft size={16}/>Voltar à investigação</Link>
    <Inspection key={id! + trace! + analysis!} id={id!} trace={trace!} analysis={analysis!}/>
  </div>
}
