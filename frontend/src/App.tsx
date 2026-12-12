import { useQuery } from '@tanstack/react-query'
import { Activity, Bug, RefreshCw } from 'lucide-react'
import { checkHealth } from '@/services/health'

export function App() {
  const api = useQuery({ queryKey: ['health'], queryFn: checkHealth, retry: false })
  return (
    <main className="mx-auto max-w-3xl px-6 py-14">
      <header className="flex items-center gap-3 font-semibold">
        <Bug className="text-sky-400" /> Bug Detective
        <span className="ml-auto font-mono text-xs text-slate-400">LOCAL / 0.1</span>
      </header>
      <h1 className="mt-20 text-3xl font-semibold">Ambiente de desenvolvimento</h1>
      <p className="mt-3 text-slate-400">Verifique a conexão com a API local e o PostgreSQL.</p>
      <section className="mt-8 flex flex-wrap items-center gap-5 rounded-xl border border-slate-700 bg-[#161b22] p-6">
        <Activity className={api.isSuccess ? 'text-emerald-400' : 'text-slate-400'} />
        <div role="status" className="grow">
          {api.isFetching ? 'Verificando serviços…' : api.isSuccess ? 'Serviços disponíveis' : 'Falha na conexão. Confira o backend.'}
        </div>
        <button disabled={api.isFetching} onClick={() => api.refetch()}
          className="flex cursor-pointer items-center gap-2 rounded-md bg-sky-300 px-4 py-2 text-sm font-semibold text-slate-950 hover:bg-sky-200 disabled:opacity-60">
          <RefreshCw size={16} /> Verificar
        </button>
      </section>
    </main>
  )
}
