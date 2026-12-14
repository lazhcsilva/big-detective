import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { ChevronDown, CodeXml, Search } from 'lucide-react'
import { analysisApi, defaults, type Filters, type Frame } from '../../services/analyses'
import { Pager, Retry } from '../projects/Projects'
import type { Selection } from './History'

const categories = { APPLICATION: 'Aplicação', JDK: 'JDK', FRAMEWORK: 'Framework', LIBRARY: 'Biblioteca',
  GENERATED: 'Gerado', UNKNOWN: 'Desconhecida' }
const priority = { HIGH: 'Alta', MEDIUM: 'Média', LOW: 'Baixa', CONTEXTUAL: 'Contextual' }
const reasons: Record<string, string> = {
  APPLICATION: 'Pacote da aplicação', DEEPEST_RECORDED: 'Causa mais profunda', FIRST_FRAME: 'Primeiro frame',
  VERIFIED_LINE: 'Linha verificada', RECONSTRUCTED: 'Frame reconstruído', UNKNOWN_ORIGIN: 'Origem desconhecida',
  INFRASTRUCTURE: 'Infraestrutura',
}
const generatedRules: Record<string, string> = {
  WELD_PROXY: 'Proxy ou subclasse do Weld (CDI)', EJB_VIEW: 'Interface gerada pelo contêiner EJB',
  HIBERNATE_PROXY: 'Proxy do Hibernate', CGLIB_PROXY: 'Proxy CGLIB', JDK_PROXY: 'Proxy dinâmico do JDK',
  LAMBDA_CLASS: 'Classe gerada para uma expressão lambda',
}
const unavailable: Record<string, string> = {
  NOT_FOUND: 'Arquivo não localizado.', AMBIGUOUS: 'Há mais de um arquivo compatível.',
  INVALID_LINE: 'Linha ausente ou inválida.', VERSION_MISMATCH: 'Revisão não localizada no repositório.',
  UNVERIFIED: 'A revisão não pôde ser confirmada.', UNAVAILABLE: 'Código indisponível para esta referência.',
}

type Props = Selection & {
  headerLine?: number, clear: () => void, original: (line: number) => void, source: (item: Frame) => void,
  archived: boolean,
}

function FrameRow({ item, original, source, archived }: Pick<Props, 'original' | 'source' | 'archived'> & { item: Frame }) {
  const canRead = !archived && item.sourceStatus === 'RESOLVED'
  return <details className="frame-card">
    <summary>
      <span className="frame-index">#{item.id}</span>
      <span className="frame-call"><strong>{item.simpleClassName}.{item.methodName}</strong>
        <span>{item.fileName ?? (item.location === 'NATIVE' ? 'Método nativo' : 'Origem desconhecida')}
          {item.lineNumber && ':' + item.lineNumber}{item.markerLine && ' · Reconstruído'}</span>
      </span>
      <span className={'analysis-badge ' + item.category}>{categories[item.category]}</span>
      <span className={'frame-priority ' + item.relevance}>{priority[item.relevance]}</span>
      <ChevronDown size={15}/>
    </summary>
    <div className="frame-detail">
      <code>{item.className}.{item.methodName}</code>
      {item.moduleName && <p>{item.moduleName.startsWith('deployment.') ? 'Deployment' : 'Módulo'} · <code>{item.moduleName}</code></p>}
      <p>Chamada na linha {item.traceLine} · Posição {item.position} · {item.reasons.map(r => reasons[r] ?? r).join(' · ')}</p>
      {item.matchedPrefix && <p>Prefixo correspondente: <code>{item.matchedPrefix}</code></p>}
      {item.category === 'GENERATED' && generatedRules[item.rule] && <p>{generatedRules[item.rule]}</p>}
      {item.relativePath && <p>{item.relativePath}</p>}
      {!canRead && <p>{archived ? 'Projeto arquivado.' : !item.className.includes('.')
        ? 'Classe sem pacote. Para localizar o código, copie a pilha com os nomes completos das classes.'
        : unavailable[item.sourceStatus] ?? 'Código indisponível.'}</p>}
      <div className="analysis-tools">
        <button className="analysis-btn" onClick={() => original(item.traceLine)}>Original · linha {item.traceLine}</button>
        {item.markerLine && <button className="analysis-btn" onClick={() => original(item.markerLine!)}>Abreviação · linha {item.markerLine}</button>}
        {canRead && <button className="analysis-btn accent" onClick={() => source(item)}><CodeXml size={16}/>Ver código</button>}
      </div>
    </div>
  </details>
}

export function Frames(props: Props) {
  const { id, trace, analysis, headerLine } = props
  const [filters, setFilters] = useState(defaults)
  const [text, setText] = useState('')
  const [page, setPage] = useState(0)
  function apply(patch: Partial<Filters>) {
    setFilters(old => ({ ...old, ...patch }))
    setPage(0)
  }
  useEffect(() => {
    const timer = setTimeout(() => { if (text !== filters.q) apply({ q: text }) }, 300)
    return () => clearTimeout(timer)
  }, [text, filters.q])
  const query = useQuery({
    queryKey: ['analysisFrames', id, trace, analysis, headerLine, filters, page],
    queryFn: ({ signal }) => analysisApi(id, trace).frames(analysis, { ...filters, headerLine }, page, signal),
    retry: false, gcTime: 0,
  })
  return <section className="analysis-panel frame-panel" aria-label="Frames">
    <div className="analysis-bar"><h2>Frames {query.data && <span>({query.data.total})</span>}</h2>
      {headerLine && <button className="accent" onClick={props.clear}>Linha {headerLine} · Ver todos</button>}
    </div>
    <div className="frame-filters">
      <label><Search size={16}/><input aria-label="Buscar classe ou método" type="search" placeholder="Classe ou método"
        maxLength={160} value={text} onChange={e => setText(e.target.value)}/></label>
      <select aria-label="Categoria" value={filters.category} onChange={e => apply({ category: e.target.value, hideFrameworks: false })}>
        <option value="">Categorias</option>
        {Object.entries(categories).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
      <select aria-label="Relevância" value={filters.relevance} onChange={e => apply({ relevance: e.target.value })}>
        <option value="">Relevância</option>
        {Object.entries(priority).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
    </div>
    <div className="frame-shortcuts">
      <button aria-pressed={filters.category === 'APPLICATION'} onClick={() => apply({
        category: filters.category === 'APPLICATION' ? '' : 'APPLICATION',
      })}>Só aplicação</button>
      <button aria-pressed={filters.hideFrameworks} onClick={() => apply({
        hideFrameworks: !filters.hideFrameworks, category: filters.category === 'FRAMEWORK' ? '' : filters.category,
      })}>Ocultar frameworks</button>
      <button onClick={() => { setText(''); apply(defaults); props.clear() }}>Limpar filtros</button>
    </div>
    {query.isPending ? <p role="status">Carregando frames…</p> : query.isError
      ? <Retry error={query.error} retry={query.refetch}/> : <>
        {!query.data.total && <p role="status">Nenhum frame para esta seleção.</p>}
        {query.data.items.map(item => <FrameRow key={item.id} item={item} original={props.original}
          source={props.source} archived={props.archived}/>)}
        <Pager page={page} total={query.data.total} change={setPage}/>
      </>}
  </section>
}
