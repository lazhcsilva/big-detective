import { Link, useSearchParams } from 'react-router-dom'
import { labels, statusSchema } from '../services/dashboard'
import { useQuery } from '@tanstack/react-query'
import { AlertCircle, ChevronLeft, ChevronRight, FolderGit2, ScanSearch } from 'lucide-react'
import { z } from 'zod'
import { ApiError, request } from '../services/http'

const common = z.object({ id: z.string(), createdAt: z.iso.datetime({ offset: true }) })
const project = common.extend({ name: z.string(), description: z.string().nullable() })
const investigation = common.extend({ title: z.string(), status: statusSchema })
const pageSize = 10
const dates = new Intl.DateTimeFormat('pt-BR')

export function Directory({ resource }: { resource: 'projects' | 'investigations' }) {
  const [params, setParams] = useSearchParams()
  const status = resource === 'investigations' ? statusSchema.safeParse(params.get('status')).data : undefined
  const page = z.coerce.number().int().min(0).max(21474836).catch(0).parse(params.get('page'))
  function setPage(next: number) {
    setParams({ ...(status ? { status } : {}), page: String(next) })
  }
  const projects = resource === 'projects'
  const title = projects ? 'Projetos' : 'Investigações'
  const Icon = projects ? FolderGit2 : ScanSearch
  const query = useQuery({
    queryKey: [resource, page, status],
    queryFn: async () => {
      const data = await request('/api/v1/' + resource + '?page=' + page + '&size=' + pageSize + (status ? '&status=' + status : ''))
      return z.object({ total: z.number(), items: z.array(projects ? project : investigation) }).parse(data)
    },
    retry: false,
  })
  return <>
    <h1>{title}</h1>
    <p>{projects ? 'Projetos cadastrados neste ambiente.' : 'Histórico de investigações por ordem de criação.'}</p>
    {status && <p>Estado: {labels[status]} · <Link className="accent" to="/investigacoes">Limpar filtro</Link></p>}
    {query.isPending ? <div className="panel" role="status">Carregando…</div>
      : query.isError ? <div role="alert" className="panel">
        <AlertCircle /><h3>Falha ao carregar {title.toLowerCase()}</h3>
        <p>{query.error instanceof ApiError ? query.error.message : 'Verifique a conexão com o backend local.'}</p>
        <button className="primary" onClick={() => query.refetch()}>Tentar novamente</button>
      </div>
      : <>
        {query.data.items.length === 0 ? <div className="panel">
          <Icon /><h3>{page ? 'Nenhum registro nesta página' : status ? 'Nenhuma investigação neste estado' : projects ? 'Nenhum projeto cadastrado' : 'Nenhuma investigação criada'}</h3>
          <p>{page ? 'Volte à página anterior.' : status ? 'Limpe o filtro para ver todo o histórico.' : projects ? 'Os projetos cadastrados pela API aparecerão aqui.' : 'As investigações criadas pela API aparecerão aqui.'}</p>
        </div> : <ul className="results">{query.data.items.map(row =>
          <li key={row.id}><Icon size={19}/><div>
            <strong>{'name' in row ? row.name : row.title}</strong>
            {'description' in row && row.description && <p>{row.description}</p>}
          </div>
          {'status' in row && <span className={'tag ' + row.status}>{labels[row.status]}</span>}
          <time dateTime={row.createdAt}>{dates.format(new Date(row.createdAt))}</time></li>
        )}</ul>}
        {(page > 0 || query.data.total > pageSize) && <div className="pager">
          <button aria-label="Página anterior" disabled={!page} onClick={() => setPage(page - 1)}><ChevronLeft /></button>
          Página {page + 1}
          <button aria-label="Próxima página" disabled={(page + 1) * pageSize >= query.data.total} onClick={() => setPage(page + 1)}><ChevronRight /></button>
        </div>}
      </>}
  </>
}
