import { useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router-dom'
import { History, RefreshCw, ScanSearch } from 'lucide-react'
import { analysisApi, analysisPath } from '../../services/analyses'
import { Dialog, Failure } from '../projects/Forms'
import { Pager, Retry } from '../projects/Projects'
import './analysis.css'

export const statuses = { COMPLETE: 'Completa', PARTIAL: 'Parcial', UNRECOGNIZED: 'Não reconhecida' }
export const frameCount = (count: number) => count + (count === 1 ? ' frame' : ' frames')
export type Attachment = { id: string, trace: string }
export type Selection = Attachment & { analysis: string }

export function RunAnalysis({ id, trace, repeat = false }: Attachment & { repeat?: boolean }) {
  const cache = useQueryClient()
  const navigate = useNavigate()
  const key = useRef<string | undefined>(undefined)
  const run = useMutation({
    mutationFn: () => {
      if (repeat) key.current ??= crypto.randomUUID()
      return analysisApi(id, trace).submit(key.current)
    },
    retry: false, gcTime: 0,
    onSuccess: result => {
      key.current = undefined
      void cache.invalidateQueries({ queryKey: ['analyses', id, trace] })
      navigate(analysisPath(id, trace, result.id))
    },
  })
  return <div className="run-analysis">
    <button className={repeat ? 'analysis-btn' : 'primary'} disabled={run.isPending} onClick={() => run.mutate()}>
      {repeat ? <RefreshCw size={15}/> : <ScanSearch size={16}/>}
      {run.isPending ? 'Interpretando…' : run.isError ? 'Tentar novamente' : repeat ? 'Reprocessar' : 'Interpretar stack trace'}
    </button>
    <Failure error={run.error}/>
  </div>
}

function useHistory(id: string, trace: string, page: number) {
  return useQuery({ queryKey: ['analyses', id, trace, page], queryFn: () => analysisApi(id, trace).history(page),
    retry: false, gcTime: 0 })
}

export function TraceActions({ id, trace, open }: Attachment & { open: boolean }) {
  const history = useHistory(id, trace, 0)
  if (history.isPending) return <p role="status">Consultando histórico…</p>
  if (history.isError) return <button className="analysis-btn" onClick={() => history.refetch()}>Recarregar histórico</button>
  const latest = history.data.items[0]
  if (!latest) return open ? <RunAnalysis id={id} trace={trace}/> : <p>Sem análise</p>
  return <div className="trace-result"><span className={'analysis-badge ' + latest.status}>{statuses[latest.status]}</span>
    <span>{frameCount(latest.frameCount)}</span>
    <Link to={analysisPath(id, trace, latest.id)} className="analysis-btn">Ver análise</Link>
  </div>
}

export function HistoryButton({ id, trace, analysis }: Selection) {
  const [page, setPage] = useState<number | null>(null)
  return <>
    <button className="analysis-btn" onClick={() => setPage(0)}><History size={16}/>Histórico</button>
    {page !== null && <HistoryList id={id} trace={trace} analysis={analysis} page={page} change={setPage}/>}
  </>
}

function HistoryList({ id, trace, analysis, page, change }: Selection & { page: number, change: (p: number | null) => void }) {
  const history = useHistory(id, trace, page)
  return <Dialog title="Histórico de análises" busy={false} close={() => change(null)}>
    {history.isPending ? <p role="status">Carregando…</p> : history.isError
      ? <Retry error={history.error} retry={history.refetch}/> : <>
        <ul className="analysis-history">{history.data.items.map(item => <li key={item.id}>
          <Link aria-current={analysis === item.id ? 'page' : undefined} to={analysisPath(id, trace, item.id)}
            onClick={() => change(null)}>
            <strong>{new Date(item.createdAt).toLocaleString('pt-BR')} {analysis === item.id && ' · Em exibição'}</strong>
            <p>{statuses[item.status]} · {frameCount(item.frameCount)} · Parser {item.parserVersion} · {item.id.slice(0, 8)}</p>
          </Link></li>)}</ul>
        <Pager page={page} total={history.data.total} change={change}/>
      </>}
  </Dialog>
}
