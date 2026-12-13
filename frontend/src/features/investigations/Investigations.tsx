import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { CaseList } from '../../pages/Directory'
import { labels } from '../../services/dashboard'
import { changeCase, loadCase, transitions, type Status } from '../../services/investigations'
import { Actions, Dialog, Failure } from '../projects/Forms'
import { Retry } from '../projects/Projects'
import { CaseForm } from './CaseForm'
import { TraceHistory } from './TraceHistory'
import './investigations.css'

const root = '/investigacoes'
const verbs = { CREATED: 'Criar', IN_PROGRESS: 'Iniciar', COMPLETED: 'Concluir', CANCELLED: 'Cancelar investigação', archive: 'Arquivar' }

function CaseDetails({ id, notify }: { id: string, notify: (message: string, archived?: boolean) => void }) {
  const [action, setAction] = useState<Status | 'archive' | 'edit' | null>(null)
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const query = useQuery({ queryKey: ['investigation', id], queryFn: () => loadCase(id), retry: false, gcTime: 0 })
  const mutation = useMutation({
    mutationFn: (next: Status | 'archive') => changeCase(id, next),
    onSuccess: (_, next) => {
      setAction(null)
      if (next === 'archive') navigate(root, { replace: true })
      notify(next === 'archive' ? 'Investigação arquivada.' : 'Status atualizado.', next === 'archive')
    },
  })
  const close = () => { setAction(null); mutation.reset() }
  const back = <Link className="back-projects" to={{ pathname: root, search: params.toString() }}><ArrowLeft size={16}/>Investigações</Link>
  if (query.isPending) return <>{back}<p role="status">Carregando investigação…</p></>
  if (query.isError) return <>{back}<Retry error={query.error} retry={query.refetch}/></>
  const { record, project } = query.data
  const open = !project.archived && transitions[record.status].length > 0
  return <>
    {back}
    <div className="project-bar"><h1>{record.title}</h1><span className={'tag ' + record.status}>{labels[record.status]}</span></div>
    <div className="project-info">
      <dl>
        <div><dt>Projeto</dt><dd>{project.archived ? project.projectName + ' (arquivado)' :
          <Link className="accent" to={'/projetos/' + project.projectId}>{project.projectName}</Link>}</dd></div>
        <div><dt>Revisão</dt><dd><code>{project.revision}</code>{project.branch && ' · ' + project.branch}</dd></div>
        <div><dt>Atualizada em</dt><dd>{new Date(record.updatedAt).toLocaleString('pt-BR')}</dd></div>
      </dl>
      <h3>Descrição do problema</h3><p>{record.description}</p>
      <div className="case-behavior">
        <div><h3>Comportamento esperado</h3><p>{record.expectedBehavior || 'Não informado'}</p></div>
        <div><h3>Comportamento observado</h3><p>{record.observedBehavior || 'Não informado'}</p></div>
      </div>
      {project.archived ? <p>Projeto arquivado. Histórico disponível apenas para leitura.</p> :
        <div className="project-buttons">
          {open && <button className="outline" onClick={() => setAction('edit')}>Editar</button>}
          {transitions[record.status].map(next => <button className={next === 'CANCELLED' ? 'outline' : 'primary'}
            key={next} onClick={() => setAction(next)}>{verbs[next]}</button>)}
          <button className="outline archive" onClick={() => setAction('archive')}>Arquivar</button>
        </div>}
    </div>
    <TraceHistory id={id} open={open}/>
    {action === 'edit' && open && <CaseForm item={record} close={close} saved={() => { close(); notify('Investigação atualizada.') }}/>}
    {action && action !== 'edit' && <Dialog title={verbs[action] + '?'} busy={mutation.isPending} close={close}>
      <form onSubmit={e => { e.preventDefault(); mutation.mutate(action) }}>
        <p>{action === 'archive' ? 'O caso e os anexos serão preservados no banco e deixarão de aparecer nas consultas.'
          : action === 'IN_PROGRESS' ? 'O caso passará para Em andamento. Você pode interpretar os anexos na seção Stack traces.'
          : 'Este caso ficará encerrado, sem reabertura, edição ou novos anexos.'}</p>
        <Failure error={mutation.error}/>
        <Actions close={close} busy={mutation.isPending} danger={action === 'archive' || action === 'CANCELLED'} label="Confirmar"/>
      </form>
    </Dialog>}
  </>
}

export function Investigations() {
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
  function notify(text: string, archived = false) {
    setMessage(text)
    void cache.invalidateQueries({ queryKey: ['investigations'] })
    void cache.invalidateQueries({ queryKey: ['dashboard'] })
    if (id && !archived) void cache.invalidateQueries({ queryKey: ['investigation', id] })
  }
  return <section className="projects cases">
    {message && <div role="status" className="project-notice">{message}<button onClick={() => setMessage('')} aria-label="Fechar aviso">×</button></div>}
    {id ? <CaseDetails id={id} key={id} notify={notify}/> : <CaseList create={() => setAdding(true)}/>}
    {adding && !id && <CaseForm close={() => setAdding(false)} saved={item => {
      setAdding(false)
      navigate(root + '/' + item.id)
      notify('Investigação criada. Você já pode anexar um stack trace.')
    }}/>}
  </section>
}
