import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { ChevronRight, Plus, ScanSearch } from 'lucide-react'
import { z } from 'zod'
import { labels, statusSchema } from '../services/dashboard'
import { searchCases } from '../services/investigations'
import { Pager, Retry } from '../features/projects/Projects'
import { SourceSelect } from '../features/investigations/CaseForm'

const root = '/investigacoes'

export function CaseList({ create }: { create: () => void }) {
  const [params, setParams] = useSearchParams()
  const page = z.coerce.number().int().min(0).max(21474836).catch(0).parse(params.get('page'))
  const status = statusSchema.safeParse(params.get('status')).data ?? ''
  const project = z.uuid().safeParse(params.get('projectId')).data ?? ''
  const version = z.uuid().safeParse(params.get('projectVersionId')).data ?? ''
  const title = params.get('title') ?? ''
  const filters = new URLSearchParams()
  if (status) filters.set('status', status)
  if (title) filters.set('title', title)
  if (project) filters.set('projectId', project)
  if (version) filters.set('projectVersionId', version)
  function filter(changes: Record<string, string>) {
    const next = new URLSearchParams(filters)
    Object.entries(changes).forEach(([key, value]) => value ? next.set(key, value) : next.delete(key))
    setParams(next)
  }
  const api = new URLSearchParams(filters)
  api.set('page', String(page))
  api.set('size', '10')
  const list = useQuery({ queryKey: ['investigations', api.toString()], queryFn: () => searchCases(api), retry: false })
  return <>
    <div className="project-bar"><div><h1>Investigações</h1><p>Histórico de falhas e acompanhamento dos casos.</p></div>
      <button className="primary" onClick={create}><Plus size={17}/>Nova investigação</button></div>
    <form className="project-search" key={title} role="search" onSubmit={e => {
      e.preventDefault()
      filter({ title: String(new FormData(e.currentTarget).get('title')).trim() })
    }}>
      <ScanSearch size={18}/><input type="search" name="title" maxLength={240} defaultValue={title}
        aria-label="Buscar por título" placeholder="Buscar por título"/>
      <button className="outline">Buscar</button>
    </form>
    <div className="case-filters">
      <SourceSelect project={project} version={version} choose={(projectId, projectVersionId) => filter({ projectId, projectVersionId })}/>
      <label>Status<select value={status} onChange={e => filter({ status: e.target.value })}>
        <option value="">Todos os estados</option>
        {Object.entries(labels).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
      </select></label>
      {filters.size > 0 && <Link to={root} className="accent">Limpar filtros</Link>}
    </div>
    {list.isPending ? <p role="status">Carregando investigações…</p> : list.isError
      ? <Retry error={list.error} retry={list.refetch}/> : <>
        {!list.data.items.length ? <div className="panel"><ScanSearch/><h3>
          {page || filters.size ? 'Nenhum resultado nesta página' : 'Nenhuma investigação criada'}</h3>
          <p>{page || filters.size ? 'Altere os filtros ou volte à primeira página.' : 'Escolha Nova investigação para registrar o primeiro caso.'}</p>
        </div> : <ul className="project-list">{list.data.items.map(item => <li key={item.id}>
          <Link to={{ pathname: root + '/' + item.id, search: params.toString() }}>
            <ScanSearch size={18}/><div><strong>{item.title}</strong><p>{new Date(item.createdAt).toLocaleDateString('pt-BR')}</p></div>
            <span className={'tag ' + item.status}>{labels[item.status]}</span><ChevronRight size={16}/>
          </Link>
        </li>)}</ul>}
        <Pager page={page} total={list.data.total} change={next => filter({ page: String(next) })}/>
      </>}
  </>
}
