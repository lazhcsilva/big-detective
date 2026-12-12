import { useState } from 'react'
import { useInfiniteQuery, useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link } from 'react-router-dom'
import { listProjects, listVersions, pageSize } from '../../services/projects'
import { saveCase, textFields, type Investigation } from '../../services/investigations'
import { Dialog, Actions, Failure } from '../projects/Forms'

export function SourceSelect({ project, version, choose, required = false }: {
  project: string, version: string, choose: (project: string, version: string) => void, required?: boolean
}) {
  const projects = useInfiniteQuery({
    queryKey: ['projects', 'options'], initialPageParam: 0, retry: false,
    queryFn: ({ pageParam }) => listProjects('', pageParam),
    getNextPageParam: (last, pages) => pages.length * pageSize < last.total ? pages.length : undefined,
  })
  const versions = useInfiniteQuery({
    queryKey: ['versions', project, 'options'], initialPageParam: 0, enabled: !!project, retry: false,
    queryFn: ({ pageParam }) => listVersions(project, pageParam),
    getNextPageParam: (last, pages) => pages.length * pageSize < last.total ? pages.length : undefined,
  })
  return <>
    <label>Projeto
      <select required={required} value={project} onChange={e => choose(e.target.value, '')}>
        <option value="">{required ? 'Selecione um projeto' : 'Todos os projetos'}</option>
        {project && !projects.data?.pages.some(p => p.items.some(x => x.id === project)) &&
          <option value={project}>Projeto selecionado</option>}
        {projects.data?.pages.flatMap(p => p.items.map(x => <option key={x.id} value={x.id}>{x.name}</option>))}
      </select>
      {projects.hasNextPage && <button type="button" disabled={projects.isFetching} onClick={() => projects.fetchNextPage()}>Mais projetos</button>}
    </label>
    <label>Versão
      <select required={required} disabled={!project} value={version} onChange={e => choose(project, e.target.value)}>
        <option value="">{required ? 'Selecione uma versão' : 'Todas as versões'}</option>
        {version && !versions.data?.pages.some(p => p.items.some(x => x.id === version)) &&
          <option value={version}>Versão selecionada</option>}
        {versions.data?.pages.flatMap(p => p.items.map(x =>
          <option key={x.id} value={x.id}>{x.revision}{x.branch && ' · ' + x.branch}</option>))}
      </select>
      {versions.hasNextPage && <button type="button" disabled={versions.isFetching} onClick={() => versions.fetchNextPage()}>Mais versões</button>}
    </label>
    {required && projects.data?.pages[0].total === 0 && <Link className="accent" to="/projetos">Cadastre um projeto primeiro</Link>}
    {required && project && versions.data?.pages[0].total === 0 &&
      <Link className="accent" to={'/projetos/' + project}>Cadastre uma versão neste projeto</Link>}
    <Failure error={projects.error || versions.error}/>
  </>
}

export function CaseForm({ item, close, saved }: {
  item?: Investigation, close: () => void, saved: (value: Investigation) => void
}) {
  const [source, setSource] = useState({ project: '', version: '' })
  const { register, handleSubmit, formState: { errors } } = useForm({
    resolver: zodResolver(textFields),
    defaultValues: { title: item?.title ?? '', description: item?.description ?? '',
      expectedBehavior: item?.expectedBehavior ?? '', observedBehavior: item?.observedBehavior ?? '' },
  })
  const save = useMutation({
    mutationFn: (fields: Parameters<typeof saveCase>[0]) => saveCase(fields, source.version, item?.id),
    onSuccess: saved,
  })
  return <Dialog title={item ? 'Editar investigação' : 'Nova investigação'} busy={save.isPending} close={close}>
    <form className="case-form" onSubmit={handleSubmit(value => save.mutate(value))}>
      {!item && <SourceSelect {...source} required choose={(project, version) => setSource({ project, version })}/>}
      <label>Título<input required maxLength={240} {...register('title')} placeholder="Ex. Falha ao finalizar pedido"/>
        {errors.title && <span role="alert">{errors.title.message}</span>}</label>
      <label>Descrição do problema<textarea required rows={3} {...register('description')}/>
        {errors.description && <span role="alert">{errors.description.message}</span>}</label>
      <label>Comportamento esperado (opcional)<textarea rows={2} {...register('expectedBehavior')}/></label>
      <label>Comportamento observado (opcional)<textarea rows={2} {...register('observedBehavior')}/></label>
      {!item && <p>Depois de criar, você poderá anexar stack traces.</p>}
      <Failure error={save.error}/>
      <Actions close={close} busy={save.isPending} label={item ? 'Salvar alterações' : 'Criar investigação'}/>
    </form>
  </Dialog>
}
