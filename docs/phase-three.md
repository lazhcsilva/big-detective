# Análise estática e grafo de chamadas

**BUG DETECTIVE   /   FASE 3   /   Meta v0.3.0**  
Planejamento de 14 de dezembro de 2026 • Base v0.2.0

## O que queremos responder

Ao abrir uma linha de um stack trace, o investigador poderá identificar a declaração Java, consultar quem chama o método, explorar seus destinos e examinar as condições que cercam cada chamada. Toda ligação deverá indicar sua origem e seus limites.

## Ponto de partida

A Fase 1 entregou projetos, revisões, investigações e anexos. A Fase 2 entregou interpretação Java, classificação por projeto, histórico e consulta a fontes Git pelo Monaco. A versão 0.2.0 passou em 333 testes, além dos roteiros de navegador. O parser de stack traces está na versão 1.4.0.

| Bloco | Etapas | Entrega |
| --- | --- | --- |
| A | 3.1–3.4 | Contratos, descoberta, leitura e domínio |
| B | 3.5–3.9 | Estrutura Java e contexto de execução |
| C | 3.10–3.15 | Resolução, grafo e evidências da pilha |
| D | 3.16–3.19 | Persistência, API e interface |
| E | 3.20 | Validação e preparação da v0.3.0 |

## Como ler este plano

Os estados, fluxos, tabelas e rotas a seguir descrevem o destino das 20 etapas. Os critérios de aceite indicam o que precisa ser demonstrado antes de concluir cada uma. A especificação 3.1 fica em docs/source-index.md no repositório. O funcionamento atual da Fase 2 permanece documentado em docs/phase-two-validation.md.

---

# Do frame ao método

**Caso de referência • Oldtown Pharma API**

No código consultado para este planejamento, OrderServiceImpl.findById começa na linha 51. A linha 52 contém duas chamadas. O método privado getOrder começa na linha 83 e consulta o repositório na linha 84. Os números só valem para a revisão correspondente.

    public OrderResponse findById(Long id) {
        return mapper.toResponse(getOrder(id));
    }

    private Order getOrder(Long id) {
        return orderRepository.findById(id)
            .orElseThrow(() ->
                new NotFoundException("Order not found."));
    }

## Duas possibilidades na mesma linha

O argumento getOrder(id) precisa produzir um resultado antes de toResponse ser invocado. Se getOrder lançar uma exceção, o mapeamento não acontece. A existência das duas chamadas no código não comprova que ambas ocorreram.

| Origem | Destino a examinar | Evidência necessária |
| --- | --- | --- |
| OrderController | OrderService.findById | Tipo declarado e ponto de chamada |
| OrderService | OrderServiceImpl | Implementação candidata ou pilha |
| OrderServiceImpl | getOrder | Assinatura e posição na linha 52 |
| getOrder | findById, orElseThrow | Tipos e dependências disponíveis |
| Lambda | NotFoundException | Corpo executado sob condição |
| OrderServiceImpl | toResponse | Retorno normal de getOrder |

## Aceite do exemplo

Selecionar o frame da linha 52, abrir o método correto, distinguir os dois pontos de chamada e navegar ao método privado. Em ausência de dependências, apresentar o motivo da resolução incompleta. O grafo não deve inventar a implementação do repositório.

---

# Arquitetura e processamento

**Monólito modular • processamento local**

    React 19 + TypeScript
       Monaco Editor                React Flow
                 HTTP + sessão + CSRF
       project / investigation / stacktrace
                 sourceindex / callgraph
       sourcecode + JGit            PostgreSQL

## Responsabilidades

- **sourcecode** revalida o diretório autorizado e lê objetos da revisão selecionada. O leitor atual procura arquivos por pacote e nome.
- **sourceindex** deverá descobrir módulos, ler fontes em lotes, gerar árvores sintáticas e registrar símbolos e intervalos por revisão.
- **callgraph** deverá registrar pontos de chamada, candidatos, motivos e consultas nas duas direções.
- **stacktrace** continuará preservando a pilha original tratada. A associação ao índice deverá manter a identidade de cada análise e frame.

## Tecnologia disponível

Java 21, Spring Boot 3.5.12, JGit 7.2.0, JavaParser Symbol Solver 3.27.1, PostgreSQL 17, Flyway e MapStruct. No cliente, React, TypeScript, TanStack Query, Zod, Monaco e @xyflow/react. JavaParser e React Flow já estão declarados. O pacote callgraph ainda é uma reserva de arquitetura na base 0.2.0.

## Ciclo de uma versão

Selecionar o commit → descobrir módulos → enumerar fontes → construir ASTs → extrair símbolos → resolver chamadas → publicar um índice consistente. Cada nova execução preserva o último índice utilizável até a publicação. O processamento assíncrono inicial usará recursos do Spring e estado durável no PostgreSQL. Filas externas serão avaliadas apenas se houver necessidade medida.

---

# A • Fundação da análise estática

## 3.1   Especificação e contratos   /   Média

Definir entrada, saída, assinaturas, escopo, limites, estados, avisos e proteção dos dados. Criar fontes sintéticas e resultados esperados para chamadas diretas, sobrecargas, interfaces, lacunas e dependências ausentes.

**Aceite** • Exemplos reproduzíveis, coordenadas verificáveis, decisões sobre ambiguidades e matriz de segurança. A implementação do motor começa nas etapas posteriores.

## 3.2   Descoberta de projetos e módulos   /   Alta

Identificar Maven, Gradle, Ant, estruturas Eclipse e diretórios convencionais. Ler declarações estáticas de versão Java e dependências. Registrar fontes de cada inferência e permitir configuração manual diante de layouts inconclusivos.

**Aceite** • Distinguir módulos e raízes de produção e teste. Conteúdo dinâmico gera aviso. Nenhum script do projeto é executado.

## 3.3   Leitura segura por revisão   /   Alta

Enumerar objetos Git autorizados, validar caminhos e hashes, tratar múltiplas raízes, UTF-8 e codificações legadas explicitamente escolhidas. Controlar tamanho, quantidade e memória por lote. A consulta existente limita arquivos a 512 KiB e conteúdo agregado a 16 MiB.

**Aceite** • Ignorar alterações locais, impedir acesso externo e atravessamento de links, sinalizar arquivos inacessíveis ou inválidos sem trocar de revisão.

## 3.4   Domínio da indexação   /   Alta

Representar módulo, arquivo, classe, método, assinatura, intervalos e estado de resolução. Distinguir identidade interna do índice e localização física da declaração.

**Aceite** • Duas classes homônimas em módulos distintos e duas sobrecargas na mesma classe permanecem individualmente identificáveis.

---

# B • Interpretação do código Java

## 3.5   Integração JavaParser   /   Alta

Gerar AST por arquivo, aplicar o nível de linguagem escolhido e separar erros sintáticos de falhas de execução.

**Aceite** • Uma unidade inválida não impede extrair as unidades válidas. Os avisos identificam arquivo e posição sem expor código.

## 3.6   Tipos e interfaces   /   Alta

Extrair package, imports, classes, interfaces, enums, records, tipos aninhados, herança e implementações.

**Aceite** • Distinguir nomes qualificados e binários e preservar o vínculo entre tipo, módulo e arquivo.

## 3.7   Métodos e construtores   /   Alta

Registrar nome, visibilidade, modificadores, retorno, parâmetros, varargs, generics, sobrecargas e linhas de declaração e corpo.

**Aceite** • Diferenciar buscar(Long), buscar(String) e buscar(String, Boolean). Mapear uma linha ao menor intervalo compatível.

## 3.8   Atributos e anotações   /   Alta

Catalogar campos, pontos de injeção e anotações como @Autowired, @Inject, @EJB, @Transactional, @Stateless, @ManagedBean, @Repository, @Service e @Entity.

**Aceite** • Permitir consultar o tipo declarado e o local de injeção mesmo quando faltar a biblioteca externa.

## 3.9   Condições e exceções   /   Muito alta

Registrar if, else, switch, for, while, try, catch, finally, throw e return. Uma condição poderá envolver várias chamadas. Preservar o contexto de lambdas e expressões aninhadas.

**Aceite** • Mostrar quais condições cercam uma chamada sem afirmar que foram satisfeitas. Guardar os intervalos necessários à consulta posterior.

---

# C • Resolução de chamadas

## 3.10   Pontos de chamada   /   Alta

Extrair chamadas internas, externas, estáticas e encadeadas, construtores e referências a métodos. Preservar posição de origem, receptor e aridade.

**Aceite** • Duas chamadas na mesma linha conservam posições diferentes. Referências e lambdas mantêm a indicação de execução diferida.

## 3.11   Símbolos e sobrecargas   /   Muito alta

Usar Symbol Solver com escopo por revisão e módulo. Distinguir tipos resolvidos, assinaturas declaradas e dependências ausentes. Considerar conversões, tipos genéricos e argumentos nulos.

**Aceite** • Selecionar o destino quando for único, manter candidatos justificáveis e recusar escolhas arbitrárias.

## 3.12   Herança e polimorfismo   /   Muito alta

Relacionar interfaces, classes abstratas, métodos herdados e sobrescritos. Preservar a diferença entre a declaração chamada e as implementações possíveis.

**Aceite** • Uma interface PagamentoService com implementações Pix e Cartão expõe duas alternativas quando não houver evidência que escolha uma.

## 3.13   Injeção e frameworks   /   Muito alta

Examinar Spring, CDI e EJB utilizando tipo declarado, construtor, campo, anotações e qualificadores disponíveis. Considerar proxies e configurações ausentes.

**Aceite** • Explicar cada candidato. Reflection, geração de código e configuração externa deixam lacunas explícitas. Evitar inferir que uma classe foi instanciada apenas porque existe.

---

# C • Grafo e evidências

## 3.14   Navegação do grafo   /   Muito alta

Consultar nos sentidos de saída e entrada. Um método de serviço pode chamar validação, estoque e persistência. A consulta inversa do DAO pode revelar serviço, importação e integração como chamadores. Expandir por demanda, limitar profundidade e preservar ciclos sem recursão infinita.

**Aceite** • Navegar A → B → A, manter os dois vínculos e encerrar a expansão. Informar truncamento e permitir continuação limitada.

## 3.15   Integração com a pilha   /   Muito alta

Vincular um frame à declaração na mesma revisão. Comparar o que consta no código com o que aparece no anexo. Registrar análise, posição e origem de cada vínculo.

| Evidência | Leitura do investigador |
| --- | --- |
| OBSERVED | Adjacência sustentada por frames de execução compatíveis |
| RESOLVED | Referência estática com declaração determinada |
| POSSIBLE | Candidato com justificativa, sem confirmação de execução |
| UNRESOLVED | Destino indeterminado e limitação registrada |

**Aceite** • Uma lacuna de frames ocultos, troca de thread ou de ramo não gera uma chamada direta observada. Um mesmo vínculo pode combinar origem estática e evidência de execução sem perder a proveniência.

## Exemplo corporativo

    PedidoBean.confirmar → PedidoService.finalizar
       ├─ ClienteService.validar → ClienteDAO.buscar
       ├─ EstoqueService.validar → EstoqueDAO.consultar
       ├─ FinanceiroService.gerar → FinanceiroDAO.inserir
       └─ PedidoDAO.salvar → EntityManager.persist

O desenho é ilustrativo. O índice poderá atravessar módulos quando as dependências forem demonstráveis. A visualização deve comunicar incerteza por texto e símbolos além da cor.

---

# D • Persistência e API

## 3.16   Processamento assíncrono   /   Muito alta

Planejar migrações a partir da V7, gravação em lotes, concorrência, cancelamento, recuperação e publicação consistente. Manter progresso e versão do indexador. Reservar PENDING, RUNNING, COMPLETED, PARTIAL, FAILED e CANCELLED.

**Aceite** • Uma falha ou cancelamento não substitui um índice publicado. Duas solicitações equivalentes não disparam trabalho duplicado.

| Tabelas candidatas | Finalidade |
| --- | --- |
| source_index, source_module, source_file | Execução, revisão, raízes, arquivos e hashes |
| java_type, java_method, java_field | Declarações e assinaturas |
| java_annotation | Anotações e locais relevantes |
| method_call, method_call_candidate | Origem, destino e alternativas |
| index_warning | Códigos de limitação e localização |

A modelagem deverá validar chaves compostas, vínculos de versão, índices e retenção. Evitar guardar a fonte integral.

## 3.17   API REST   /   Alta

Rotas candidatas sob /api/v1. O contrato final deve preservar sessão, CSRF, autorização, escopo, ordenação e paginação.

    POST /project-versions/{id}/indexes
    GET  /indexes/{id}
    GET  /indexes/{id}/modules
    GET  /indexes/{id}/types
    GET  /indexes/{id}/methods
    GET  /methods/{id}/callers
    GET  /methods/{id}/callees
    GET  /methods/{id}/graph
    POST /indexes/{id}/cancel

**Aceite** • Testar acesso cruzado, IDs inválidos, cancelamento, respostas parciais, revisão divergente e contrato OpenAPI.

---

# D • Experiência de investigação

## 3.18   Painel e explorador Java   /   Alta

No detalhe da versão, iniciar a indexação, acompanhar progresso, interromper, reindexar, consultar métricas e revisar avisos. No explorador, buscar tipos e métodos e abrir a declaração no Monaco.

    Projeto / versão Git                 [Indexar]
    Progresso • Arquivos • Tipos • Métodos • Avisos

    Módulos e busca        Código da revisão
    web                    PedidoBean.confirmar()
    negocio                PedidoService.finalizar()
    dados                  PedidoDAO.salvar()
                           [Chamadores] [Chamadas]

**Aceite** • Tratar estados de espera, falha, resultado parcial e vazio. Preservar seleção, acessibilidade por teclado e leitura em telas menores.

## 3.19   Grafo interativo   /   Muito alta

Integrar React Flow, Monaco e a página de análise existente. Oferecer zoom, expansão e recolhimento, filtro por módulo e evidência, busca de classes e métodos, profundidade limitada, ciclos e destaque da pilha.

**Aceite** • Partir de um frame, abrir o método, expandir os dois sentidos, consultar uma justificativa e retornar à mesma investigação. Oferecer lista textual equivalente ao grafo.

## Fluxo de ponta a ponta

1. Cadastrar projeto e revisão. Iniciar, acompanhar e conferir a indexação.
2. Pesquisar classes e métodos. Registrar a investigação e interpretar o stack trace.
3. Selecionar o frame, identificar a declaração e consultar chamadores e destinos.
4. Expandir o grafo, abrir a fonte da revisão e conferir evidências, candidatos e limitações.

---

# E • Validação e lançamento

## 3.20   Validação integrada   /   Alta

Executar testes de domínio, persistência e navegador. Repetir as regressões das Fases 1 e 2. Validar níveis Java 8, 11, 17 e 21, recursão, proxies, dependências ausentes, generics, classes duplicadas, projetos incompletos e alterações locais fora do commit.

| Projeto | Cobertura planejada |
| --- | --- |
| Bug Detective | Java 21, Spring Boot, records, construtores, JPA |
| Oldtown Pharma API | Java 17, Spring Boot 4, camadas, MapStruct e código incompleto |
| legacy-order-system sintético | Java 8, Maven, EAR, web, EJB, DAO, model e util, JSF, CDI e JPA |

**Aceite** • Medir arquivos analisados, cobertura de resolução, erros por tipo, tempo e memória, informando tamanho das amostras e ambiente. Definir metas após medir a primeira linha de base. Revisar limitações e instruções de reprodução.

## Proteção dos projetos

Analisar somente revisões e diretórios autorizados. Não executar código, scripts Maven, Gradle ou Ant, plugins ou processadores de anotações dos projetos. Não baixar dependências nem enviar fontes a serviços externos. Limitar arquivos, memória, duração e concorrência. Proteger também identificadores, assinaturas e avisos de projetos privados.

## Entrega

Uma branch por etapa, commits e PRs em inglês. Antes da tag, atualizar documentação e PDF, alinhar Gradle, package.json e lockfile em 0.3.0 e conferir o artefato. O responsável fará o merge, a tag e a publicação após revisão.

---

# Decisões e limites

## Riscos que guiam o projeto

| Situação | Tratamento planejado |
| --- | --- |
| Projeto sem compilação completa | Indexar unidades válidas e explicar as perdas |
| Classes duplicadas | Usar módulo, pacote, assinatura e revisão |
| Dependência ausente | Preservar a chamada sem destino inventado |
| Reflection e proxies | Indicar candidatos demonstráveis e incerteza |
| Arquivos grandes | Lotes e limites de leitura e memória |
| Recursividade | Registrar ciclos e limitar expansão |
| Codificação legada | Configuração explícita e aviso se a leitura falhar |
| Alteração local | Ler exclusivamente o commit autorizado |

## Depois da Fase 3

**Fase 4 • v0.4.0** — Evidências e hipóteses. Examinar condições, regras de negócio, rastreamento de variáveis, consultas SQL e transações. Avaliar procedures, funções e ligações XHTML conforme o escopo autorizado.

**Fase 5 • v0.5.0** — Assistência por IA. Planejar Ollama local, provedores externos opcionais com autorização e assistente conversacional.

**Fase 6 • v0.6.0** — Relatórios e distribuição. Exportação Markdown e PDF, empacotamento, retenção, auditoria, busca avançada e eventual indexação incremental.

## Critério de confiança

Uma linha identifica onde o problema foi observado. Ela pode estar distante da origem do defeito. O investigador precisa conseguir refazer o percurso até os arquivos e as linhas que fundamentam cada conclusão.
