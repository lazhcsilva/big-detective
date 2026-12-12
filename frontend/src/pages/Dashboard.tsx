import { useQuery } from '@tanstack/react-query'
import { AlertCircle, ArrowRight, ArrowUpRight, CircleCheck, FolderGit2, Loader, RefreshCw, ScanSearch } from 'lucide-react'
import { Link } from 'react-router-dom'
import { distribution, labels, loadDashboard } from '../services/dashboard'

const number = new Intl.NumberFormat('pt-BR')
const date = new Intl.DateTimeFormat('pt-BR', { day: '2-digit', month: 'short' })
const time = new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit' })

export function Dashboard() {
  const query = useQuery({ queryKey: ['dashboard'], queryFn: loadDashboard, retry: false, refetchInterval: 60000 })
  const { data } = query
  const heading = <div className="dash-heading">
    <div><h1>Dashboard</h1>
      <p>{data ? 'Atualizado às ' + time.format(query.dataUpdatedAt) : 'Visão geral do ambiente local'}</p>
    </div>
    <button disabled={query.isFetching} onClick={() => query.refetch()}>
      <RefreshCw size={15} className={query.isFetching ? 'animate-spin' : ''}/> Atualizar
    </button>
  </div>
  if (!data) return <>{heading}
    {query.isPending ? <div role="status" className="panel">Carregando indicadores…</div>
      : <div role="alert" className="panel"><AlertCircle/><h3>Não foi possível carregar o dashboard</h3>
        <p>Verifique se o backend está atualizado e clique em Atualizar.</p></div>}
  </>

  const { groups, total, background } = distribution(data.investigations)
  const cards = [
    { label: 'Projetos ativos', count: data.activeProjects, icon: FolderGit2, to: '/projetos', color: '#beacff' },
    { label: 'Investigações', count: total, icon: ScanSearch, to: '/investigacoes', color: '#e1e9f4' },
    { label: 'Em andamento', count: data.investigations.inProgress, icon: Loader, to: '/investigacoes?status=IN_PROGRESS', color: '#77b6ff' },
    { label: 'Concluídas', count: data.investigations.completed, icon: CircleCheck, to: '/investigacoes?status=COMPLETED', color: '#66e6c4' },
  ]
  return <>
    {heading}
    {query.isError && <p role="alert">A atualização falhou. Exibindo os últimos dados disponíveis.</p>}
    <section aria-label="Indicadores" className="metrics">
      {cards.map(({ label, count, icon: Icon, to, color }) =>
        <Link key={label} to={to}><Icon size={19} color={color}/><ArrowUpRight size={15}/>
          <strong>{number.format(count)}</strong>{label}</Link>)}
    </section>
    <div className="dash-grid">
      <section className="dash-box">
        <h2>Investigações por status</h2>
        <div className="ring" style={{ background }} aria-hidden="true">
          <div><strong>{number.format(total)}</strong>Total</div>
        </div>
        {groups.map(group => <Link className="legend" key={group.status} to={'/investigacoes?status=' + group.status}>
          <i style={{ background: group.color }} />{group.label}
          <strong>{number.format(group.value)}</strong>
          <span>{total ? Math.round(group.value / total * 100) + '%' : '—'}</span>
        </Link>)}
      </section>
      <section className="dash-box latest">
        <div><h2>Investigações recentes</h2><Link to="/investigacoes">Ver todas <ArrowRight size={15}/></Link></div>
        {data.recent.length ? <ol>{data.recent.map(item =>
          <li key={item.id}>
            <div><strong title={item.title}><Link to={"/investigacoes/" + item.id}>{item.title}</Link></strong>
              <p>{item.projectName} · <time dateTime={item.createdAt}>{date.format(new Date(item.createdAt))}</time></p>
            </div>
            <span className={'tag ' + item.status}>{labels[item.status]}</span>
          </li>)}</ol> :
          <div className="dash-empty"><ScanSearch size={34}/><h3>Nenhuma investigação criada</h3>
            <p>{data.activeProjects ? 'Crie uma investigação usando uma versão cadastrada.' : 'Comece cadastrando um projeto e uma versão.'}</p>
            <Link to="/projetos">Ver projetos <ArrowRight size={15}/></Link></div>}
      </section>
    </div>
  </>
}
