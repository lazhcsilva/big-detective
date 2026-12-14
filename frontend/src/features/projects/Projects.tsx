import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Archive, ArrowLeft, ChevronLeft, ChevronRight, FolderGit2, GitBranch, GitCommitHorizontal, Pencil, Plus, Search } from 'lucide-react'
import { z } from 'zod'
import { getProject, listProjects, listVersions, pageSize, type Project } from '../../services/projects'
import { ArchiveForm, Failure, ProjectForm, VersionForm } from './Forms'
import './projects.css'

const date = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short' })
const pageNumber = z.coerce.number().int().min(0).max(21474836).catch(0)

export function Pager({ page, total, change }: { page: number, total: number, change: (next: number) => void }) {
  if (!page && total <= pageSize) return null
  return <div className="pager">
    <button aria-label="Página anterior" disabled={!page} onClick={() => change(page - 1)}><ChevronLeft/></button>
    Página {page + 1}
    <button aria-label="Próxima página" disabled={(page + 1) * pageSize >= total} onClick={() => change(page + 1)}><ChevronRight/></button>
  </div>
}

export function Retry({ error, retry }: { error: unknown, retry: () => void }) {
  return <div className="panel"><Failure error={error}/><button className="primary" onClick={retry}>Tentar novamente</button></div>
}

function ProjectsList({ create }: { create: () => void }) {
  const [params, setParams] = useSearchParams()
  const name = params.get('name') ?? ''
  const page = pageNumber.parse(params.get('page'))
  const query = useQuery({ queryKey: ['projects', name, page], queryFn: () => listProjects(name, page), retry: false })
  return <>
    <div className="project-bar">
      <div><h1>Projetos</h1><p>Gerencie o código-fonte e as versões de cada projeto.</p></div>
      <button className="primary" onClick={create}><Plus size={18}/> Novo projeto</button>
    </div>
    <form className="project-search" key={name} role="search" onSubmit={event => {
      event.preventDefault()
      const term = String(new FormData(event.currentTarget).get('name')).trim()
      setParams(term ? { name: term } : {})
    }}>
      <Search size={18}/>
      <input type="search" name="name" aria-label="Nome do projeto" placeholder="Buscar por nome" maxLength={160} defaultValue={name}/>
      {name && <button type="button" onClick={() => setParams({})}>Limpar</button>}
      <button className="outline" type="submit">Buscar</button>
    </form>
    {query.isPending ? <p role="status">Carregando projetos…</p>
      : query.isError ? <Retry error={query.error} retry={query.refetch}/>
      : <>
        {query.data.items.length ? <ul className="project-list">
          {query.data.items.map(row => <li key={row.id}>
            <Link to={'/projetos/' + row.id + (params.size ? '?' + params : '')}>
              <FolderGit2/><div><strong>{row.name}</strong><p>{row.description || row.sourcePath || 'Sem descrição'}</p></div>
              <time dateTime={row.createdAt}>{date.format(new Date(row.createdAt))}</time><ChevronRight size={18}/>
            </Link>
          </li>)}
        </ul> : <div className="panel"><FolderGit2/>
          <h3>{page ? 'Nenhum projeto nesta página' : name ? 'Nenhum resultado para esta busca' : 'Nenhum projeto cadastrado'}</h3>
          <p>{page ? 'Volte à página anterior.' : name ? 'Tente outro nome ou limpe a busca.' : 'Use Novo projeto para registrar um diretório local.'}</p>
        </div>}
        <Pager page={page} total={query.data.total} change={next => setParams({ name, page: String(next) })}/>
      </>}
  </>
}

function Details({ id, notify }: { id: string, notify: (text: string) => void }) {
  const [action, setAction] = useState<'edit' | 'archive' | 'manual' | 'git' | null>(null)
  const [page, setPage] = useState(0)
  const cache = useQueryClient()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const close = () => setAction(null)
  const project = useQuery({ queryKey: ['project', id], queryFn: () => getProject(id), retry: false })
  const versions = useQuery({
    queryKey: ['versions', id, page], queryFn: () => listVersions(id, page), enabled: project.isSuccess, retry: false,
  })
  function registered() {
    close()
    setPage(0)
    void cache.invalidateQueries({ queryKey: ['versions', id] })
    notify('Versão cadastrada.')
  }
  const row = project.data
  return <>
    <Link className="back-projects" to={'/projetos' + (params.size ? '?' + params : '')}><ArrowLeft size={16}/> Projetos</Link>
    {project.isPending ? <p role="status">Carregando projeto…</p>
      : project.isError || !row ? <Retry error={project.error} retry={project.refetch}/>
      : <>
        <div className="project-bar">
          <h1>{row.name}</h1>
          <div className="project-buttons">
            <button className="outline" onClick={() => setAction('edit')}><Pencil size={15}/>Editar</button>
            <button className="outline archive" onClick={() => setAction('archive')}><Archive size={15}/>Arquivar</button>
          </div>
        </div>
        <div className="project-info">
          {row.description && <p>{row.description}</p>}
          <div className="project-packages">
            <strong>Pacotes da aplicação</strong> · {row.inheritPackages ? 'Padrão do servidor' : 'Configuração do projeto'}
            <div>{row.applicationPackages.length ? row.applicationPackages.map(pkg => <code key={pkg}>{pkg}</code>)
              : 'Nenhum pacote configurado'}</div>
            <small>Reprocesse os anexos anteriores para aplicar mudanças na classificação.</small>
          </div>
          <dl><div><dt>Diretório local</dt><dd><code>{row.sourcePath || 'Não informado'}</code></dd></div>
            <div><dt>Criado em</dt><dd>{date.format(new Date(row.createdAt))}</dd></div>
            <div><dt>Atualizado em</dt><dd>{date.format(new Date(row.updatedAt))}</dd></div>
          </dl>
        </div>
        <div className="project-bar">
          <h2>Histórico de versões</h2>
          <div className="project-buttons">
            <button className="outline" disabled={!row.sourcePath} onClick={() => setAction('git')}><GitBranch size={16}/>Usar Git</button>
            <button className="primary" onClick={() => setAction('manual')}><Plus size={16}/>Nova versão</button>
          </div>
        </div>
        {versions.isPending ? <p role="status">Carregando versões…</p>
          : versions.isError ? <Retry error={versions.error} retry={versions.refetch}/>
          : <>
            {versions.data.items.length ? <ul className="project-list">
              {versions.data.items.map(version => <li key={version.id} className="revision">
                <GitCommitHorizontal/><div><code>{version.revision}</code>
                  <p>{version.branch || 'Sem branch informada'}</p></div>
                <time dateTime={version.createdAt}>{date.format(new Date(version.createdAt))}</time>
              </li>)}
            </ul> : <div className="panel"><GitBranch/><h3>Nenhuma versão cadastrada</h3>
              <p>Informe uma revisão manualmente ou use a referência HEAD do Git local.</p></div>}
            <Pager page={page} total={versions.data.total} change={setPage}/>
          </>}
        {action === 'edit' && <ProjectForm project={row} close={close} saved={updated => {
          close()
          cache.setQueryData(['project', id], updated)
          notify('Projeto atualizado.')
        }}/>}
        {action === 'archive' && <ArchiveForm project={row} close={close} saved={() => {
          close()
          navigate('/projetos', { replace: true })
          cache.removeQueries({ queryKey: ['project', id] })
          cache.removeQueries({ queryKey: ['versions', id] })
          notify('Projeto arquivado.')
        }}/>}
        {(action === 'manual' || action === 'git') &&
          <VersionForm git={action === 'git'} project={row} close={close} saved={registered}/>}
      </>}
  </>
}

export function Projects() {
  const { id } = useParams()
  const [adding, setAdding] = useState(false)
  const [message, setMessage] = useState('')
  const cache = useQueryClient()
  const navigate = useNavigate()
  useEffect(() => {
    if (!message) return
    const timer = window.setTimeout(() => setMessage(''), 4500)
    return () => window.clearTimeout(timer)
  }, [message])
  function notify(text: string) {
    setMessage(text)
    void cache.invalidateQueries({ queryKey: ['projects'] })
    void cache.invalidateQueries({ queryKey: ['dashboard'] })
  }
  function created(project: Project) {
    setAdding(false)
    cache.setQueryData(['project', project.id], project)
    navigate('/projetos/' + project.id)
    notify('Projeto cadastrado.')
  }
  return <section className="projects">
    {message && <div className="project-notice" role="status">{message}</div>}
    {id ? <Details key={id} id={id} notify={notify}/> : <ProjectsList create={() => setAdding(true)}/>}
    {adding && !id && <ProjectForm close={() => setAdding(false)} saved={created}/>}
  </section>
}
