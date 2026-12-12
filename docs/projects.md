# Projetos locais

A API é de uso local e não exige login. Qualquer processo local com acesso HTTP pode consultar os registros e obter uma sessão. Mantenha a API e o Vite em loopback. O CSRF protege as operações de escrita no navegador.

Antes de iniciar o backend, escolha uma raiz absoluta que contenha apenas projetos autorizados. Exemplo a partir da raiz do Bug Detective para autorizar somente este projeto e seus subdiretórios:

```bash
export BUG_DETECTIVE_SOURCE_ROOT="$(pwd -P)"
./dev-backend.sh
```

Sem a variável, criação e edição retornam 422 para entradas válidas. O caminho enviado deve apontar para a raiz ou um subdiretório existente, legível e acessível. O cadastro armazena o caminho real, sem indexar arquivos. A autorização deverá ser verificada novamente antes de ler arquivos em etapas futuras.

| Método | Rota | Resultado |
| --- | --- | --- |
| GET | /api/v1/csrf | Token e nome do cabeçalho da sessão |
| POST | /api/v1/projects | 201, projeto e cabeçalho Location |
| GET | /api/v1/projects?name=erp&page=0&size=20 | 200, items, total, page e size |
| GET | /api/v1/projects/{id} | 200 ou 404 |
| PUT | /api/v1/projects/{id} | 200, substitui os dados editáveis |
| DELETE | /api/v1/projects/{id} | 204, arquiva e preserva as versões |

A busca usa parte do nome sem distinguir maiúsculas de minúsculas. A página começa em zero, com 20 itens por padrão e até 100. Os resultados são ordenados por nome e UUID. Projetos arquivados ficam fora da listagem e retornam 404 nas operações por ID.

## Exemplo no console do navegador

Abra a interface local do Vite. Ajuste sourcePath ao diretório autorizado. Este exemplo cria um registro no banco local.

```js
const csrf = await (await fetch('/api/v1/csrf')).json()
const response = await fetch('/api/v1/projects', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
  body: JSON.stringify({
    name: 'Bug Detective',
    description: 'Projeto de desenvolvimento',
    sourcePath: '/caminho/absoluto/bug-detective'
  })
})
console.log(response.status, await response.json())
```

Use o mesmo cookie de sessão e cabeçalho CSRF em POST, PUT e DELETE. Solicite um novo token se a sessão expirar. POST e PUT exigem name com até 160 caracteres e sourcePath. A descrição é opcional e sua omissão no PUT limpa o valor anterior.
