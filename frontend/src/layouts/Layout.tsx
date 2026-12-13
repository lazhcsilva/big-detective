import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { NavLink, Outlet, useLocation } from 'react-router-dom'
import { Activity, ArrowUpRight, Bug, ChevronRight, FileCode2, FolderGit2, House, LayoutDashboard, Menu,
  Monitor, PanelLeftClose, PanelLeftOpen, RefreshCw, ScanSearch, X } from 'lucide-react'
import { checkHealth } from '../services/health'

export const sections = [
  { to: '/', label: 'Início', icon: House },
  { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard },
  { to: '/projetos', label: 'Projetos', icon: FolderGit2 },
  { to: '/investigacoes', label: 'Investigações', icon: ScanSearch },
]
export const swagger = 'http://127.0.0.1:8080/swagger-ui/index.html'

function Navigation({ close }: { close?: () => void }) {
  return <>
    <div className="brand"><span className="mark"><Bug size={22} /></span><strong>Bug Detective</strong>
      {close && <button onClick={close} aria-label="Fechar menu"><X /></button>}
    </div>
    <nav aria-label="Principal">
      <small>Navegação</small>
      {sections.map(({ to, label, icon: Icon }) =>
        <NavLink key={to} to={to} onClick={close} aria-label={label} title={label}>
          <Icon size={19} /><span>{label}</span>
        </NavLink>)}
    </nav>
    <div className="tools">
      <a href={swagger} target="_blank" rel="noreferrer" aria-label="Swagger UI" title="Swagger UI">
        <FileCode2 size={19} /><span>Swagger UI</span><ArrowUpRight size={15} />
      </a>
      <div className="local"><Monitor size={18} /><span>Ambiente local</span></div>
    </div>
  </>
}

function Health() {
  const api = useQuery({ queryKey: ['health'], queryFn: checkHealth, retry: false, refetchInterval: 30000 })
  const label = api.isPending ? 'Verificando' : api.isError ? 'API indisponível' : 'API online'
  return <div className="health">
    <span role="status" className={api.status}><Activity size={15} />{label}</span>
    <button aria-label="Verificar conexão" title="Verificar conexão" disabled={api.isFetching} onClick={() => api.refetch()}>
      <RefreshCw size={16} className={api.isFetching ? 'animate-spin' : ''} />
    </button>
  </div>
}

export function Layout() {
  const [compact, setCompact] = useState(() => localStorage.getItem('bd.compact') === 'true')
  const dialog = useRef<HTMLDialogElement>(null)
  const main = useRef<HTMLElement>(null)
  const { pathname } = useLocation()
  const title = sections.find(item => item.to === pathname.replace(/\/$/, ''))?.label
    ?? (pathname.includes('/analises/') ? 'Análise de stack trace' : pathname.startsWith('/investigacoes/') ? 'Investigação' : pathname.startsWith('/projetos/') ? 'Detalhes do projeto' : pathname === '/' ? 'Início' : 'Página não encontrada')
  useEffect(() => {
    document.title = title + ' · Bug Detective'
    dialog.current?.close()
    main.current?.focus()
    window.scrollTo(0, 0)
  }, [pathname, title])
  return <div className={compact ? 'shell compact' : 'shell'}>
    <aside><Navigation /></aside>
    <dialog ref={dialog} aria-label="Menu de navegação" onClick={event => {
      if (event.target === dialog.current) dialog.current.close()
    }}>
      <div className="drawer"><Navigation close={() => dialog.current?.close()} /></div>
    </dialog>
    <div className="workspace">
      <header>
        <button className="desktop" aria-label={compact ? 'Expandir menu' : 'Recolher menu'} aria-expanded={!compact}
          onClick={() => { localStorage.setItem('bd.compact', String(!compact)); setCompact(!compact) }}>
          {compact ? <PanelLeftOpen size={19} /> : <PanelLeftClose size={19} />}
        </button>
        <button className="mobile" aria-label="Abrir menu" onClick={() => dialog.current?.showModal()}><Menu size={21} /></button>
        <span className="crumb">Área de trabalho <ChevronRight size={14} /></span>
        <span>{title}</span><Health />
      </header>
      <main ref={main} tabIndex={-1}><Outlet /></main>
    </div>
  </div>
}
